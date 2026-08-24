package tr.izdeniz.signage;

import android.app.PendingIntent;
import android.app.admin.DevicePolicyManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.os.Build;

import java.io.File;
import java.io.FileInputStream;
import java.io.OutputStream;
import java.security.MessageDigest;

/** Native APK download, SHA-256 verification and PackageInstaller flow. */
public final class ApkInstaller {
    private ApkInstaller() {}

    public static String install(Context ctx, String url, String expectedSha256, int commandId) throws Exception {
        File apkDir = new File(ctx.getCacheDir(), "apk");
        if (!apkDir.exists() && !apkDir.mkdirs()) throw new IllegalStateException("APK cache klasörü oluşturulamadı");
        File apk = new File(apkDir, "candidate-" + commandId + ".apk");
        OperisApiClient.downloadToFile(url, apk);
        String actual = sha256(apk);
        if (expectedSha256 != null && !expectedSha256.trim().isEmpty() && !actual.equalsIgnoreCase(expectedSha256.trim())) {
            if (!apk.delete()) apk.deleteOnExit();
            throw new SecurityException("APK SHA-256 eşleşmiyor");
        }

        PackageInstaller installer = ctx.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(ctx.getPackageName());
        int sessionId = installer.createSession(params);
        try (PackageInstaller.Session session = installer.openSession(sessionId);
             FileInputStream in = new FileInputStream(apk);
             OutputStream out = session.openWrite("Operis-TV-Player.apk", 0, apk.length())) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) >= 0) out.write(buf, 0, n);
            session.fsync(out);
            Intent status = new Intent(ctx, ApkInstallReceiver.class)
                .setAction("tr.izdeniz.signage.APK_INSTALL_STATUS")
                .putExtra("commandId", commandId);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 31) flags |= PendingIntent.FLAG_MUTABLE;
            PendingIntent pi = PendingIntent.getBroadcast(ctx, commandId, status, flags);
            session.commit(pi.getIntentSender());
        }
        return isDeviceOwner(ctx) ? "KURULUYOR" : "KULLANICI_ONAYI_GEREKLI";
    }

    private static boolean isDeviceOwner(Context ctx) {
        DevicePolicyManager dpm = (DevicePolicyManager) ctx.getSystemService(Context.DEVICE_POLICY_SERVICE);
        return dpm != null && dpm.isDeviceOwnerApp(ctx.getPackageName());
    }

    private static String sha256(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] b = new byte[65536];
            int n;
            while ((n = in.read(b)) >= 0) md.update(b, 0, n);
        }
        StringBuilder s = new StringBuilder();
        for (byte x : md.digest()) s.append(String.format("%02x", x));
        return s.toString();
    }
}
