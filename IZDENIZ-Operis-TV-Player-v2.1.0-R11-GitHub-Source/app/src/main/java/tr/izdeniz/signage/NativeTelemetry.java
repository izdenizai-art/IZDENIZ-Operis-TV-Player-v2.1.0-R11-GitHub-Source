package tr.izdeniz.signage;

import android.app.ActivityManager;
import android.app.admin.DevicePolicyManager;
import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.os.StatFs;
import android.os.SystemClock;
import android.util.DisplayMetrics;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;

/** Collects real device telemetry. Unsupported values are reported explicitly. */
public final class NativeTelemetry {
    private NativeTelemetry() {}

    public static JSONObject collect(Context ctx) {
        JSONObject o = new JSONObject();
        try {
            o.put("androidVersion", Build.VERSION.RELEASE == null ? "Desteklenmiyor" : Build.VERSION.RELEASE);
            o.put("sdkLevel", Build.VERSION.SDK_INT);
            o.put("manufacturer", Build.MANUFACTURER == null ? "Desteklenmiyor" : Build.MANUFACTURER);
            o.put("model", Build.MODEL == null ? "Desteklenmiyor" : Build.MODEL);
            o.put("uptimeSeconds", SystemClock.elapsedRealtime() / 1000L);

            ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            if (am != null) am.getMemoryInfo(mi);
            o.put("ramTotalMb", mi.totalMem > 0 ? mi.totalMem / 1048576L : "Desteklenmiyor");
            o.put("ramFreeMb", mi.availMem > 0 ? mi.availMem / 1048576L : "Desteklenmiyor");
            o.put("ramUsedMb", mi.totalMem > 0 ? (mi.totalMem - mi.availMem) / 1048576L : "Desteklenmiyor");

            StatFs fs = new StatFs(ctx.getFilesDir().getAbsolutePath());
            long total = fs.getTotalBytes();
            long free = fs.getAvailableBytes();
            o.put("storageTotalMb", total / 1048576L);
            o.put("storageFreeMb", free / 1048576L);
            o.put("storageUsedMb", (total - free) / 1048576L);

            DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
            o.put("resolution", dm.widthPixels + "x" + dm.heightPixels);

            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            Network active = cm == null ? null : cm.getActiveNetwork();
            NetworkCapabilities caps = active == null || cm == null ? null : cm.getNetworkCapabilities(active);
            String network = "Desteklenmiyor";
            if (caps != null) {
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) network = "ETHERNET";
                else if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) network = "WIFI";
                else if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) network = "CELLULAR";
                else network = "DIGER";
            }
            o.put("networkType", network);
            String ip = "Desteklenmiyor";
            if (active != null && cm != null) {
                LinkProperties lp = cm.getLinkProperties(active);
                if (lp != null) {
                    for (LinkAddress a : lp.getLinkAddresses()) {
                        String v = a.getAddress().getHostAddress();
                        if (v != null && v.indexOf(':') < 0 && !v.startsWith("127.")) { ip = v; break; }
                    }
                }
            }
            o.put("ipAddress", ip);

            DevicePolicyManager dpm = (DevicePolicyManager) ctx.getSystemService(Context.DEVICE_POLICY_SERVICE);
            boolean owner = dpm != null && dpm.isDeviceOwnerApp(ctx.getPackageName());
            o.put("deviceOwner", owner);
            o.put("rebootSupported", owner);
            o.put("kioskSupported", owner);
            o.put("powerOnSupported", "Desteklenmiyor");
            o.put("cpuUsage", readCpuUsage());
            o.put("cpuTemperature", readCpuTemperature());
        } catch (Exception ignored) {}
        return o;
    }

    private static Object readCpuTemperature() {
        String[] paths = {
            "/sys/class/thermal/thermal_zone0/temp",
            "/sys/class/thermal/thermal_zone1/temp",
            "/sys/devices/virtual/thermal/thermal_zone0/temp"
        };
        for (String p : paths) {
            try {
                File f = new File(p);
                if (!f.canRead()) continue;
                try (BufferedReader br = new BufferedReader(new FileReader(f))) {
                    double v = Double.parseDouble(br.readLine().trim());
                    if (v > 1000) v /= 1000.0;
                    if (v > 0 && v < 150) return Math.round(v * 10.0) / 10.0;
                }
            } catch (Exception ignored) {}
        }
        return "Desteklenmiyor";
    }

    private static Object readCpuUsage() {
        try {
            long[] a = readProcStat();
            Thread.sleep(120);
            long[] b = readProcStat();
            long total = b[0] - a[0];
            long idle = b[1] - a[1];
            if (total <= 0) return "Desteklenmiyor";
            return Math.round(((double)(total - idle) * 1000.0 / total)) / 10.0;
        } catch (Exception e) {
            return "Desteklenmiyor";
        }
    }

    private static long[] readProcStat() throws Exception {
        try (BufferedReader br = new BufferedReader(new FileReader("/proc/stat"))) {
            String[] p = br.readLine().trim().split("\\s+");
            long total = 0;
            for (int i = 1; i < p.length; i++) total += Long.parseLong(p[i]);
            long idle = Long.parseLong(p[4]) + (p.length > 5 ? Long.parseLong(p[5]) : 0);
            return new long[]{total, idle};
        }
    }
}
