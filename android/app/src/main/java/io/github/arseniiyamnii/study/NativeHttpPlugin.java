package io.github.arseniiyamnii.study;

import android.util.Base64;
import com.getcapacitor.JSArray;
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
        boolean follow = call.getBoolean("follow", true);
        pool.execute(() -> {
            try {
                byte[] payload = body == null ? null : Base64.decode(body, Base64.NO_WRAP);
                URL target = new URL(url);
                String curMethod = method;
                byte[] curBody = payload;
                HttpURLConnection c = null;
                int status = 0;
                JSArray chain = new JSArray();
                for (int hop = 0; hop < 10; hop++) {
                    c = (HttpURLConnection) target.openConnection();
                    c.setInstanceFollowRedirects(false);
                    c.setConnectTimeout(Math.min(timeout, 30000));
                    c.setReadTimeout(timeout);
                    c.setRequestMethod(curMethod);
                    Iterator<String> keys = headers.keys();
                    while (keys.hasNext()) {
                        String k = keys.next();
                        if (curBody == null && k.equalsIgnoreCase("content-type")) continue;
                        c.setRequestProperty(k, headers.getString(k));
                    }
                    if (curBody != null) {
                        c.setDoOutput(true);
                        c.setFixedLengthStreamingMode(curBody.length);
                        try (OutputStream os = c.getOutputStream()) {
                            os.write(curBody);
                        }
                    }
                    status = c.getResponseCode();
                    String loc = c.getHeaderField("Location");
                    boolean redirect = status == 301 || status == 302 || status == 303 || status == 307 || status == 308;
                    if (!redirect || loc == null || !follow) break;
                    chain.put(status + " " + loc);
                    target = new URL(target, loc);
                    if (status == 301 || status == 302 || status == 303) {
                        curMethod = "GET";
                        curBody = null;
                    }
                    c.disconnect();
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
                ret.put("redirects", chain);
                ret.put("body", Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP));
                c.disconnect();
                call.resolve(ret);
            } catch (Exception e) {
                call.reject(e.toString());
            }
        });
    }
}
