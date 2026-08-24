package tr.izdeniz.signage;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** Native HTTP client. All player API traffic goes through this class, not WebView fetch(). */
public final class OperisApiClient {
    public static final int CONNECT_TIMEOUT_MS = 7000;
    public static final int READ_TIMEOUT_MS = 15000;

    public static final class Result {
        public final int status;
        public final String body;
        public final String error;
        Result(int status, String body, String error) {
            this.status = status;
            this.body = body == null ? "" : body;
            this.error = error == null ? "" : error;
        }
        public String toJson() {
            try {
                JSONObject o = new JSONObject();
                o.put("status", status);
                o.put("body", body);
                o.put("error", error);
                return o.toString();
            } catch (Exception e) {
                return "{\"status\":0,\"body\":\"\",\"error\":\"json_error\"}";
            }
        }
    }

    private OperisApiClient() {}

    public static Result request(String method, String url, String body) {
        HttpURLConnection c = null;
        try {
            URL u = new URL(url);
            String scheme = u.getProtocol();
            if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) {
                return new Result(0, "", "Desteklenmeyen sunucu protokolü");
            }
            c = (HttpURLConnection) u.openConnection();
            c.setConnectTimeout(CONNECT_TIMEOUT_MS);
            c.setReadTimeout(READ_TIMEOUT_MS);
            c.setUseCaches(false);
            c.setRequestMethod(method == null ? "GET" : method.toUpperCase());
            c.setRequestProperty("Accept", "application/json");
            if (body != null && !body.isEmpty()) {
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                c.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream out = c.getOutputStream()) {
                    out.write(bytes);
                }
            }
            int status = c.getResponseCode();
            InputStream in = status >= 400 ? c.getErrorStream() : c.getInputStream();
            return new Result(status, readUtf8(in), "");
        } catch (SocketTimeoutException e) {
            return new Result(0, "", "Bağlantı zaman aşımı");
        } catch (java.net.ConnectException e) {
            return new Result(0, "", "Sunucuya TCP bağlantısı kurulamadı");
        } catch (java.net.UnknownHostException e) {
            return new Result(0, "", "Sunucu adresi çözümlenemedi");
        } catch (Exception e) {
            String m = e.getMessage();
            return new Result(0, "", m == null || m.trim().isEmpty() ? e.getClass().getSimpleName() : m);
        } finally {
            if (c != null) c.disconnect();
        }
    }

    public static String downloadToFile(String url, File target) throws Exception {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(CONNECT_TIMEOUT_MS);
            c.setReadTimeout(60000);
            c.setUseCaches(false);
            int status = c.getResponseCode();
            if (status < 200 || status >= 300) throw new IllegalStateException("HTTP " + status);
            File parent = target.getParentFile();
            if (parent != null && !parent.exists() && !parent.mkdirs()) throw new IllegalStateException("cache_dir_create_failed");
            File tmp = new File(target.getAbsolutePath() + ".tmp");
            try (InputStream in = c.getInputStream(); FileOutputStream out = new FileOutputStream(tmp)) {
                byte[] buf = new byte[32768];
                int n;
                while ((n = in.read(buf)) >= 0) out.write(buf, 0, n);
                out.getFD().sync();
            }
            if (target.exists() && !target.delete()) throw new IllegalStateException("cache_replace_failed");
            if (!tmp.renameTo(target)) throw new IllegalStateException("cache_commit_failed");
            return target.getAbsolutePath();
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static String readUtf8(InputStream in) throws Exception {
        if (in == null) return "";
        try (InputStream src = in; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = src.read(buf)) >= 0) out.write(buf, 0, n);
            return out.toString("UTF-8");
        }
    }
}
