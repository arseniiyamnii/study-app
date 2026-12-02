package io.github.arseniiyamnii.study;

import android.util.Base64;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@CapacitorPlugin(name = "NativeHttp")
public class NativeHttpPlugin extends Plugin {
    private final ExecutorService pool = Executors.newFixedThreadPool(4);

    @PluginMethod
    public void request(PluginCall call) {
        String url = call.getString("url");
        if (url == null) {
            call.reject("url required");
            return;
        }
        String method = call.getString("method", "GET");
        JSObject headers = call.getObject("headers", new JSObject());
        String body = call.getString("body");
        int timeout = call.getInt("timeout", 120000);
        pool.execute(() -> {
            try {
                byte[] payload = body == null ? null : Base64.decode(body, Base64.NO_WRAP);
                URL target = new URL(url);
                HttpURLConnection c = null;
                int status = 0;
                for (int hop = 0; hop < 5; hop++) {
                    c = (HttpURLConnection) target.openConnection();
                    c.setInstanceFollowRedirects(false);
                    c.setConnectTimeout(Math.min(timeout, 30000));
                    c.setReadTimeout(timeout);
                    c.setRequestMethod(method);
                    Iterator<String> keys = headers.keys();
                    while (keys.hasNext()) {
                        String k = keys.next();
                        c.setRequestProperty(k, headers.getString(k));
                    }
                    if (payload != null) {
                        c.setDoOutput(true);
                        c.setFixedLengthStreamingMode(payload.length);
                        try (OutputStream os = c.getOutputStream()) {
                            os.write(payload);
                        }
                    }
                    status = c.getResponseCode();
                    String loc = c.getHeaderField("Location");
                    if ((status == 301 || status == 302 || status == 303 || status == 307 || status == 308) && loc != null) {
                        target = new URL(target, loc);
                        c.disconnect();
                        continue;
                    }
                    break;
                }
                InputStream is = status >= 400 ? c.getErrorStream() : c.getInputStream();
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                if (is != null) {
                    byte[] buf = new byte[65536];
                    int n;
                    while ((n = is.read(buf)) > 0) out.write(buf, 0, n);
                    is.close();
                }
                JSObject h = new JSObject();
                for (Map.Entry<String, List<String>> e : c.getHeaderFields().entrySet()) {
                    if (e.getKey() != null) h.put(e.getKey().toLowerCase(), String.join(", ", e.getValue()));
                }
                JSObject ret = new JSObject();
                ret.put("status", status);
                ret.put("url", target.toString());
                ret.put("headers", h);
                ret.put("body", Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP));
                c.disconnect();
                call.resolve(ret);
            } catch (Exception e) {
                call.reject(e.toString());
            }
        });
    }
}
