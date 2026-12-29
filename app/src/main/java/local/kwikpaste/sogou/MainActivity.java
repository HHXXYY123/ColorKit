package local.kwikpaste.sogou;

import androidx.activity.ComponentActivity;
import com.colorkit.module.R;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import org.json.JSONArray;

public final class MainActivity extends ComponentActivity {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private Bridge bridge;
    private final SyncPage page = new SyncPage();
    private boolean sogouSupported;
    private boolean busy;
    private boolean foreground;
    private String code;
    private String candidate;
    private String peers = "";
    private String message = "";

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        bridge = Bridge.get(this);
        if (saved != null) {
            code = saved.getString("code");
            candidate = saved.getString("candidate");
        }
        try {
            sogouSupported = getPackageManager().getApplicationInfo("com.sohu.inputmethod.sogou", 0).enabled;
        } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {
            sogouSupported = false;
        }
        page.attach(this);
        render();
    }

    @Override protected void onResume() {
        super.onResume();
        foreground = true;
        if (code != null) schedulePoll();
        else if (bridge.paired()) status();
        ui.post(statusTick);
    }

    @Override protected void onPause() {
        foreground = false;
        ui.removeCallbacks(poll);
        ui.removeCallbacks(statusTick);
        super.onPause();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putString("code", code);
        state.putString("candidate", candidate);
        super.onSaveInstanceState(state);
    }

    private void render() {
        if (isDestroyed()) return;
        boolean paired = bridge.paired();
        String detail = message;
        if ("正在等待 LSPosed 连接".equals(detail) && bridge.configurable()) detail = "";
        if (detail.isEmpty() && candidate != null) detail = "请核对电脑名称：" + candidate;
        if (detail.isEmpty() && code != null) detail = "在电脑快贴的「微信输入法同步」中输入上方配对码。";
        if (detail.isEmpty() && bridge.syncError() != null) detail = bridge.syncError();
        if (detail.isEmpty() && !bridge.configurable()) detail = getString(R.string.sync_offline,getString(R.string.app_name));
        page.update(paired,peers,code,candidate!=null,detail,busy,bridge.configurable(),
            bridge.enabled(),bridge.images(),bridge.usesSogouClipboard(),sogouSupported);
    }
    void sharing(boolean enabled) {
        if (busy || !bridge.paired() || !bridge.configurable()) return;
        bridge.setEnabled(enabled); render();
    }
    void images(boolean enabled) {
        if (busy || !bridge.paired() || !bridge.configurable() || !bridge.enabled()) return;
        bridge.setImages(enabled); render();
    }
    void clipboard(boolean nativeMode) {
        if (!bridge.configurable() || (nativeMode && !sogouSupported)) return;
        bridge.setSogouClipboard(nativeMode); render();
    }
    void status() {
        invoke("status", null, null, (result, error) -> {
            if (result != null) {
                JSONArray devices = result.optJSONArray("peers");
                peers = devices == null || devices.length() == 0 ? "" : devices.optString(0);
            }
        });
    }

    void issue() {
        invoke("issue", null, null, (result, error) -> {
            if (result != null) {
                code = result.optString("code", null);
                candidate = null;
                schedulePoll();
            }
        });
    }

    void confirm() {
        String approved = candidate;
        if (approved == null) return;
        invoke("confirm", "peer", approved, (result, error) -> {
            if (result != null) {
                peers = approved;
                code = candidate = null;
            } else schedulePoll();
        });
    }

    void cancel() {
        invoke("cancel", null, null, (result, error) -> {
            code = candidate = null;
        });
    }

    private final Runnable statusTick = new Runnable() {
        @Override public void run() {
            if (!foreground) return;
            render();
            ui.postDelayed(this, 2500);
        }
    };

    private final Runnable poll = () -> {
        if (busy || !foreground || code == null) {
            schedulePoll();
            return;
        }
        bridge.request("pair_state", null, null, (result, error) -> {
            if (isDestroyed() || code == null || busy) return;
            if (error != null) message = error;
            else {
                message = "";
                switch (result.optString("pair_state")) {
                    case "confirm" -> candidate = result.optString("peer", null);
                    case "waiting" -> candidate = null;
                    default -> {
                        code = candidate = null;
                        message = "配对码已失效，请重新生成。";
                    }
                }
            }
            render();
            schedulePoll();
        });
    };

    private void schedulePoll() {
        ui.removeCallbacks(poll);
        if (foreground && code != null) ui.postDelayed(poll, 1300);
    }

    private void invoke(String op, String key, String value, Bridge.Reply done) {
        if (busy) return;
        busy = true;
        message = "正在连接…";
        render();
        bridge.request(op, key, value, (result, error) -> {
            if (isDestroyed()) return;
            busy = false;
            message = error == null ? "" : error;
            done.receive(result, error);
            render();
            schedulePoll();
        });
    }

}
