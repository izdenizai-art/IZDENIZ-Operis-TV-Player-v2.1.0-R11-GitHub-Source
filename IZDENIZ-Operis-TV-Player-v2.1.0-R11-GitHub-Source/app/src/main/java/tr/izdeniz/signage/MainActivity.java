package tr.izdeniz.signage;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;

import org.json.JSONObject;

import java.io.File;

/** Native shell for Operis TV Player. Network, telemetry and device control stay outside WebView. */
public final class MainActivity extends Activity {
    private static final String PREFS = "operis_player_native";
    private WebView webView;
    private int backCount;
    private long lastBackAt;
    private PowerManager.WakeLock wakeLock;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        acquireWakeLock();
        applyDeviceOwnerStayAwakePolicy();
        immersive();

        webView = new WebView(this);
        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(true);
        // Compatibility with the previously working APK. Native HTTP is primary, but vendor WebViews
        // may still load trusted LAN media or legacy API calls from the packaged file:// asset.
        s.setAllowFileAccessFromFileURLs(true);
        s.setAllowUniversalAccessFromFileURLs(true);
        s.setAllowContentAccess(false);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        webView.setWebViewClient(new WebViewClient());
        webView.addJavascriptInterface(new NativeBridge(), "OperisNative");
        setContentView(webView);
        openLocal(false);
    }

    private SharedPreferences prefs() { return getSharedPreferences(PREFS, MODE_PRIVATE); }
    private String exitPin() { return prefs().getString("exit_pin", ""); }
    private ComponentName adminComponent() { return new ComponentName(this, OperisDeviceAdminReceiver.class); }
    private DevicePolicyManager dpm() { return (DevicePolicyManager) getSystemService(Context.DEVICE_POLICY_SERVICE); }
    private boolean isDeviceOwner() {
        DevicePolicyManager d = dpm();
        return d != null && d.isDeviceOwnerApp(getPackageName());
    }

    private void acquireWakeLock() {
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        if (pm == null) return;
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Operis:PlayerRuntime");
        wakeLock.setReferenceCounted(false);
        wakeLock.acquire();
    }

    /** Device Owner policy: while externally powered, Android must not sleep the display. */
    private void applyDeviceOwnerStayAwakePolicy() {
        if (!isDeviceOwner()) return;
        try {
            dpm().setGlobalSetting(adminComponent(), Settings.Global.STAY_ON_WHILE_PLUGGED_IN,
                String.valueOf(BatteryManager.BATTERY_PLUGGED_AC | BatteryManager.BATTERY_PLUGGED_USB | BatteryManager.BATTERY_PLUGGED_WIRELESS));
        } catch (Exception ignored) {}
    }

    private void openLocal(boolean setup) {
        webView.loadUrl("file:///android_asset/index.html" + (setup ? "?setup=1" : ""));
    }
    private void callJs(String action) {
        if (webView == null) return;
        String js = "window.operisMaintenanceAction&&window.operisMaintenanceAction(" + JSONObject.quote(action) + ")";
        webView.evaluateJavascript(js, null);
    }
    private void immersive() {
        getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION |
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN |
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }
    @Override public void onResume() { super.onResume(); immersive(); applyDeviceOwnerStayAwakePolicy(); }
    @Override public void onDestroy() {
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        if (webView != null) webView.destroy();
        super.onDestroy();
    }
    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) immersive();
    }

    @Override public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            long now = System.currentTimeMillis();
            if (now - lastBackAt > 4000) backCount = 0;
            lastBackAt = now;
            backCount++;
            if (backCount >= 5) { backCount = 0; showMaintenanceAuth(); }
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    private void showMaintenanceAuth() {
        String configured = exitPin();
        // Before the server has provisioned a maintenance PIN, only connection settings are exposed.
        if (configured.isEmpty()) {
            openLocal(true);
            return;
        }
        EditText pin = new EditText(this);
        pin.setSingleLine(true);
        pin.setHint("Bakım parolası");
        new AlertDialog.Builder(this).setTitle("Operis TV Player - Bakım")
            .setView(pin).setNegativeButton("İptal", null)
            .setPositiveButton("Aç", (d,w) -> {
                if (configured.equals(pin.getText().toString())) showMaintenanceMenu();
            }).show();
    }

    private void showMaintenanceMenu() {
        String[] items = {
            "Bağlantı ayarları",
            "Bağlantıyı test et",
            "Merkeze yeniden bağlan",
            "Yayını yenile",
            "Telemetri gönder",
            "Cihaz bilgileri",
            "Player'ı yeniden başlat",
            "Bakım ekranını kapat"
        };
        new AlertDialog.Builder(this).setTitle("Operis TV Player - Bakım")
            .setItems(items, (d,which) -> {
                switch (which) {
                    case 0: openLocal(true); break;
                    case 1: showConnectionTest(); break;
                    case 2: callJs("REFRESH_CONNECTION"); break;
                    case 3: callJs("REFRESH_CONTENT"); break;
                    case 4: callJs("TELEMETRY_REFRESH"); break;
                    case 5: showDeviceInfo(); break;
                    case 6: openLocal(false); break;
                    default: break;
                }
            }).show();
    }

    private void showConnectionTest() {
        final String server = prefs().getString("server", "");
        if (server.isEmpty()) {
            new AlertDialog.Builder(this).setTitle("Bağlantı Testi").setMessage("Sunucu adresi kayıtlı değil.").setPositiveButton("Tamam", null).show();
            return;
        }
        new Thread(() -> {
            OperisApiClient.Result r = OperisApiClient.request("GET", server + "/health", "");
            final String msg = r.status >= 200 && r.status < 300
                ? "Bağlantı başarılı: HTTP " + r.status
                : "Bağlantı başarısız: " + (r.error.isEmpty() ? "HTTP " + r.status : r.error);
            runOnUiThread(() -> new AlertDialog.Builder(MainActivity.this)
                .setTitle("Bağlantı Testi")
                .setMessage(msg)
                .setPositiveButton("Tamam", null)
                .show());
        }).start();
    }

    private void showDeviceInfo() {
        JSONObject t = NativeTelemetry.collect(this);
        new AlertDialog.Builder(this).setTitle("Cihaz Bilgileri").setMessage(t.toString()).setPositiveButton("Tamam", null).show();
    }

    public final class NativeBridge {
        @JavascriptInterface public String request(String method, String url, String body) {
            return OperisApiClient.request(method, url, body).toJson();
        }
        @JavascriptInterface public String telemetry() {
            return NativeTelemetry.collect(MainActivity.this).toString();
        }
        @JavascriptInterface public void persistConnection(String server, String code, String token) {
            SharedPreferences.Editor e = prefs().edit();
            if (server != null) e.putString("server", server.trim());
            if (code != null) e.putString("code", code.trim().toUpperCase());
            if (token != null) e.putString("token", token.trim());
            e.apply();
        }
        @JavascriptInterface public void updateExitPassword(String value) {
            if (value != null && value.matches("\\d{4,12}")) prefs().edit().putString("exit_pin", value).apply();
        }
        @JavascriptInterface public String cacheMedia(String url, String key) {
            try {
                String safe = (key == null ? "media" : key).replaceAll("[^A-Za-z0-9._-]", "_");
                File f = new File(new File(getCacheDir(), "media"), safe);
                if (!f.exists() || f.length() == 0) OperisApiClient.downloadToFile(url, f);
                return "file://" + f.getAbsolutePath();
            } catch (Exception e) {
                return "";
            }
        }
        @JavascriptInterface public void clearNativeMediaCache() {
            deleteTree(new File(getCacheDir(), "media"));
        }
        @JavascriptInterface public String installApk(String url, String sha256, int commandId) {
            try {
                return ApkInstaller.install(MainActivity.this, url, sha256, commandId);
            } catch (Exception e) {
                return "HATA:" + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            }
        }
        @JavascriptInterface public void restartPlayer() {
            runOnUiThread(() -> openLocal(false));
        }
        @JavascriptInterface public boolean rebootDevice() {
            if (!isDeviceOwner()) return false;
            try { dpm().reboot(adminComponent()); return true; } catch (Exception e) { return false; }
        }
        @JavascriptInterface public boolean setKiosk(boolean enabled) {
            if (!isDeviceOwner()) return false;
            try {
                dpm().setLockTaskPackages(adminComponent(), enabled ? new String[]{getPackageName()} : new String[]{});
                runOnUiThread(() -> {
                    try { if (enabled) startLockTask(); else stopLockTask(); } catch (Exception ignored) {}
                });
                return true;
            } catch (Exception e) { return false; }
        }
    }

    private static void deleteTree(File f) {
        if (f == null || !f.exists()) return;
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteTree(k);
        f.delete();
    }
}
