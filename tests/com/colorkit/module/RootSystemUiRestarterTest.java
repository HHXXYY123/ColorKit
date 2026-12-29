package com.colorkit.module;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

/** 主机回归：su 是权限边界，模拟管道只验证授权/超时/退出协议；真机另测。 */
public final class RootSystemUiRestarterTest {
    static int count;
    static void check(boolean ok, String message) {
        count++;
        if (!ok) throw new AssertionError(message);
    }

    static final class ShellProcess extends Process {
        final PipedInputStream output = new PipedInputStream();
        final PipedOutputStream fromShell;
        final ByteArrayOutputStream toShell = new ByteArrayOutputStream();
        final String response;
        final int code;
        volatile boolean alive;
        boolean destroyed;
        ShellProcess(String response, int code, boolean alive) throws IOException {
            this.response = response;
            this.code = code;
            this.alive = alive;
            fromShell = new PipedOutputStream(output);
            fromShell.write(response.getBytes(StandardCharsets.UTF_8));
            if (!alive) fromShell.close();
        }
        public OutputStream getOutputStream() { return toShell; }
        public InputStream getInputStream() { return output; }
        public InputStream getErrorStream() { return InputStream.nullInputStream(); }
        public int waitFor() { alive = false; return code; }
        public boolean waitFor(long n, TimeUnit unit) { return !alive; }
        public int exitValue() { if (alive) throw new IllegalThreadStateException(); return code; }
        public boolean isAlive() { return alive; }
        public void destroy() { destroyed = true; alive = false; try { fromShell.close(); } catch (IOException ignored) {} }
        public Process destroyForcibly() { destroy(); return this; }
        String sent() { return toShell.toString(StandardCharsets.UTF_8); }
    }

    static RootSystemUiRestarter.Result run(ShellProcess p) {
        return new RootSystemUiRestarter(script -> p, 60, 60).restart();
    }

    public static void main(String[] args) throws Exception {
        ShellProcess denied = new ShellProcess("Permission denied\n", 1, false);
        check(run(denied).status() == RootSystemUiRestarter.Status.ROOT_REQUIRED, "拒绝授权应报告未获 Root");
        check(denied.sent().isEmpty(), "未授权不得写入重启令牌");
        check(denied.destroyed, "失败应回收 su");

        ShellProcess timeout = new ShellProcess("", 0, true);
        check(run(timeout).status() == RootSystemUiRestarter.Status.AUTH_TIMEOUT, "授权等待必须有超时");
        check(timeout.sent().isEmpty(), "授权超时不得留下延迟重启令牌");
        check(timeout.destroyed, "授权超时应终止 su");

        ShellProcess success = new ShellProcess("__RADIUS_ROOT_UID_0__\n__RADIUS_SYSTEMUI_RESTARTED__\n", 0, false);
        check(run(success).status() == RootSystemUiRestarter.Status.SUCCESS, "只有完成标记和退出码均成功才通过");
        check(success.sent().equals("restart-systemui\n"), "获 Root 后发送一次重启令牌");

        ShellProcess failed = new ShellProcess("__RADIUS_ROOT_UID_0__\n", 1, false);
        check(run(failed).status() == RootSystemUiRestarter.Status.RESTART_FAILED, "Root 已获但 kill 失败不能谎报成功");
        ShellProcess falseSuccess = new ShellProcess("__RADIUS_ROOT_UID_0__\n", 0, false);
        check(run(falseSuccess).status() == RootSystemUiRestarter.Status.RESTART_FAILED, "exit 0 不代表 SystemUI 已恢复");
        ShellProcess hung = new ShellProcess("__RADIUS_ROOT_UID_0__\n", 0, true);
        check(run(hung).status() == RootSystemUiRestarter.Status.RESTART_TIMEOUT, "重启阶段也必须有超时");
        check(hung.destroyed, "重启超时应回收进程");

        RootSystemUiRestarter.Result missing = new RootSystemUiRestarter(script -> {
            throw new IOException("su not found");
        }, 60, 60).restart();
        check(missing.status() == RootSystemUiRestarter.Status.ROOT_REQUIRED, "没有 su 应提示 Root，而不是走广播");

        final int[] starts = {0};
        RootSystemUiRestarter fresh = new RootSystemUiRestarter(script -> {
            starts[0]++;
            return new ShellProcess("Permission denied\n", 1, false);
        }, 60, 60);
        fresh.restart(); fresh.restart();
        check(starts[0] == 2, "每次点击必须重新请求，不缓存授权/拒绝状态");
        System.out.println("Root 重启协议测试通过：" + count + " 项断言");
    }
}
