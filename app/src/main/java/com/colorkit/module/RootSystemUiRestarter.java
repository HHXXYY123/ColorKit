package com.colorkit.module;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

/** 每次操作从本应用 UID 请求 su；不缓存 Root，不使用 LSPosed 代为提权。 */
final class RootSystemUiRestarter {
    enum Status { SUCCESS, ROOT_REQUIRED, AUTH_TIMEOUT, RESTART_FAILED, RESTART_TIMEOUT }
    record Result(Status status, String detail) {}
    interface ShellStarter { Process start(String script) throws IOException; }
    private static final String ROOT_MARK = "__RADIUS_ROOT_UID_0__";
    private static final String DONE_MARK = "__RADIUS_SYSTEMUI_RESTARTED__";
    // 在同一个 su 会话内确认 UID，再等应用发令牌；授权超时后即使 su 迟到也只能读到 EOF。
    static final String SCRIPT = """
        [ "$(id -u)" = 0 ] || exit 77
        printf '%s\n' '__RADIUS_ROOT_UID_0__'
        IFS= read -r action || exit 78
        [ "$action" = 'restart-systemui' ] || exit 78
        before=$(pidof com.android.systemui) || exit 79
        [ -n "$before" ] || exit 79
        for pid in $before; do
            case "$pid" in ''|*[!0-9]*) exit 79;; esac
        done
        if dumpsys window | grep -q 'mCurrentFocus=.*ColorOSEdgePanel'; then
            input keyevent 4
            sleep 0.3
        fi
        kill -9 $before || exit 80
        attempt=0
        while [ "$attempt" -lt 24 ]; do
            after=$(pidof com.android.systemui)
            if [ -n "$after" ]; then
                fresh=1
                for old in $before; do
                    for current in $after; do
                        [ "$old" = "$current" ] && fresh=0
                    done
                done
                if [ "$fresh" = 1 ]; then
                    printf '%s\n' '__RADIUS_SYSTEMUI_RESTARTED__'
                    exit 0
                fi
            fi
            sleep 0.5
            attempt=$((attempt + 1))
        done
        exit 81
        """;
    private final ShellStarter starter;
    private final long authTimeoutMs;
    private final long restartTimeoutMs;

    RootSystemUiRestarter() {
        this(script -> new ProcessBuilder("su", "-c", script)
                .redirectErrorStream(true).start(), 30_000, 18_000);
    }
    RootSystemUiRestarter(ShellStarter starter, long authTimeoutMs, long restartTimeoutMs) {
        this.starter = starter;
        this.authTimeoutMs = authTimeoutMs;
        this.restartTimeoutMs = restartTimeoutMs;
    }

    Result restart() {
        Process process = null;
        Output output = new Output();
        boolean authorized = false;
        Thread reader = null;
        try {
            process = starter.start(SCRIPT);
            final Process shell = process;
            reader = new Thread(() -> output.drain(shell), "radius-su-output");
            reader.setDaemon(true);
            reader.start();
            long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(authTimeoutMs);
            while (!output.root) {
                if (!process.isAlive()) {
                    reader.join(250);
                    if (!output.root) return new Result(Status.ROOT_REQUIRED, output.detail());
                    break;
                }
                if (System.nanoTime() >= deadline) return new Result(Status.AUTH_TIMEOUT, output.detail());
                Thread.sleep(10);
            }
            authorized = true;
            process.getOutputStream().write("restart-systemui\n".getBytes(StandardCharsets.UTF_8));
            process.getOutputStream().flush();
            process.getOutputStream().close();
            if (!process.waitFor(restartTimeoutMs, TimeUnit.MILLISECONDS))
                return new Result(Status.RESTART_TIMEOUT, output.detail());
            reader.join(500);
            return new Result(process.exitValue() == 0 && output.done ? Status.SUCCESS : Status.RESTART_FAILED,
                    "exit=" + process.exitValue() + " " + output.detail());
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            return new Result(authorized ? Status.RESTART_FAILED : Status.AUTH_TIMEOUT, "interrupted");
        } catch (IOException | RuntimeException error) {
            return new Result(authorized ? Status.RESTART_FAILED : Status.ROOT_REQUIRED, error.toString());
        } finally {
            if (process != null) {
                // 先断开 stdin，防止等待授权的子进程在调用方超时后仍执行重启。
                try { process.getOutputStream().close(); } catch (IOException ignored) {}
                process.destroy();
                if (process.isAlive()) process.destroyForcibly();
                try { process.getInputStream().close(); } catch (IOException ignored) {}
                try { process.getErrorStream().close(); } catch (IOException ignored) {}
            }
        }
    }

    private static final class Output {
        volatile boolean root;
        volatile boolean done;
        private final StringBuilder text = new StringBuilder();
        void drain(Process process) {
            try (BufferedReader lines = new BufferedReader(new InputStreamReader(
                    process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = lines.readLine()) != null) {
                    if (ROOT_MARK.equals(line)) root = true;
                    if (DONE_MARK.equals(line)) done = true;
                    synchronized (text) {
                        text.append(line).append('\n');
                        if (text.length() > 4096) text.delete(0, text.length() - 4096);
                    }
                }
            } catch (IOException ignored) { /* 超时清理管道会唤醒 reader。 */ }
        }
        String detail() { synchronized (text) { return text.toString(); } }
    }
}
