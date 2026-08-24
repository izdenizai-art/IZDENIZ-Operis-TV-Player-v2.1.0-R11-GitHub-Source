package tr.izdeniz.signage;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInstaller;

import org.json.JSONObject;

/** Reports PackageInstaller result. Final update success is still confirmed by the server after new-version heartbeat. */
public final class ApkInstallReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context ctx, Intent intent) {
        int commandId = intent.getIntExtra("commandId", 0);
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        String message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
        SharedPreferences p = ctx.getSharedPreferences("operis_player_native", Context.MODE_PRIVATE);
        String server = p.getString("server", "");
        String code = p.getString("code", "");
        String token = p.getString("token", "");
        if (commandId <= 0 || server.isEmpty() || code.isEmpty() || token.isEmpty()) return;
        try {
            JSONObject body = new JSONObject();
            body.put("code", code);
            body.put("token", token);
            body.put("commandId", commandId);
            JSONObject result = new JSONObject();
            if (status == PackageInstaller.STATUS_SUCCESS) {
                body.put("status", "BASARILI");
                result.put("phase", "KURULDU");
                result.put("detail", "Android kurulumu tamamlandı; yeni sürüm heartbeat bekleniyor");
            } else if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                body.put("status", "CALISIYOR");
                result.put("phase", "KULLANICI_ONAYI_GEREKLI");
                result.put("detail", "Android kurulum onayı bekleniyor");
                Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
                if (confirm != null) {
                    confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    ctx.startActivity(confirm);
                }
            } else {
                body.put("status", "BASARISIZ");
                result.put("phase", "BASARISIZ");
                result.put("detail", message == null ? "APK kurulumu başarısız" : message);
            }
            body.put("result", result);
            OperisApiClient.request("POST", server + "/api/device/commands/ack", body.toString());
        } catch (Exception ignored) {}
    }
}
