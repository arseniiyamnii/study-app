package io.github.arseniiyamnii.study;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.util.Base64;
import androidx.activity.result.ActivityResult;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.PermissionState;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.ActivityCallback;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;
import java.io.OutputStream;
import java.util.Iterator;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@CapacitorPlugin(
    name = "Content",
    permissions = { @Permission(alias = "ankidroid", strings = { "com.ichi2.anki.permission.READ_WRITE_DATABASE" }) }
)
public class ContentPlugin extends Plugin {
    private final ExecutorService pool = Executors.newSingleThreadExecutor();

    @PluginMethod
    public void appInfo(PluginCall call) {
        JSObject r = new JSObject();
        try {
            PackageInfo pi = getContext().getPackageManager().getPackageInfo(call.getString("package", ""), 0);
            r.put("installed", true);
            r.put("version", pi.versionName);
        } catch (PackageManager.NameNotFoundException e) {
            r.put("installed", false);
        }
        r.put("permission", getPermissionState("ankidroid").toString());
        call.resolve(r);
    }

    @PluginMethod
    public void requestAnkiPermission(PluginCall call) {
        if (getPermissionState("ankidroid") == PermissionState.GRANTED) {
            JSObject r = new JSObject();
            r.put("permission", "granted");
            call.resolve(r);
            return;
        }
        requestPermissionForAlias("ankidroid", call, "permCallback");
    }

    @PermissionCallback
    private void permCallback(PluginCall call) {
        JSObject r = new JSObject();
        r.put("permission", getPermissionState("ankidroid").toString());
        call.resolve(r);
    }

    @PluginMethod
    public void query(PluginCall call) {
        pool.execute(() -> {
            try (
                Cursor c = resolver().query(
                    Uri.parse(call.getString("uri")),
                    strings(call.getArray("projection")),
                    call.getString("selection"),
                    strings(call.getArray("selectionArgs")),
                    call.getString("sortOrder")
                )
            ) {
                JSArray rows = new JSArray();
                if (c != null) {
                    String[] names = c.getColumnNames();
                    while (c.moveToNext()) {
                        JSObject row = new JSObject();
                        for (int i = 0; i < names.length; i++) {
                            switch (c.getType(i)) {
                                case Cursor.FIELD_TYPE_NULL:
                                    row.put(names[i], JSObject.NULL);
                                    break;
                                case Cursor.FIELD_TYPE_INTEGER:
                                    row.put(names[i], String.valueOf(c.getLong(i)));
                                    break;
                                case Cursor.FIELD_TYPE_FLOAT:
                                    row.put(names[i], c.getDouble(i));
                                    break;
                                case Cursor.FIELD_TYPE_BLOB:
                                    row.put(names[i], Base64.encodeToString(c.getBlob(i), Base64.NO_WRAP));
                                    break;
                                default:
                                    row.put(names[i], c.getString(i));
                            }
                        }
                        rows.put(row);
                    }
                }
                JSObject r = new JSObject();
                r.put("rows", rows);
                call.resolve(r);
            } catch (Exception e) {
                call.reject(e.getClass().getSimpleName() + ": " + e.getMessage());
            }
        });
    }

    @PluginMethod
    public void update(PluginCall call) {
        pool.execute(() -> {
            try {
                int n = resolver().update(
                    Uri.parse(call.getString("uri")),
                    values(call.getObject("values", new JSObject())),
                    call.getString("selection"),
                    strings(call.getArray("selectionArgs"))
                );
                JSObject r = new JSObject();
                r.put("count", n);
                call.resolve(r);
            } catch (Exception e) {
                call.reject(e.getClass().getSimpleName() + ": " + e.getMessage());
            }
        });
    }

    @PluginMethod
    public void insert(PluginCall call) {
        pool.execute(() -> {
            try {
                Uri u = resolver().insert(Uri.parse(call.getString("uri")), values(call.getObject("values", new JSObject())));
                JSObject r = new JSObject();
                r.put("uri", u == null ? null : u.toString());
                call.resolve(r);
            } catch (Exception e) {
                call.reject(e.getClass().getSimpleName() + ": " + e.getMessage());
            }
        });
    }

    @PluginMethod
    public void launch(PluginCall call) {
        try {
            Intent i;
            String action = call.getString("action");
            String pkg = call.getString("package");
            if (action == null) {
                i = getContext().getPackageManager().getLaunchIntentForPackage(pkg);
                if (i == null) {
                    call.reject("not installed");
                    return;
                }
            } else {
                i = new Intent(action);
                if (pkg != null) i.setPackage(pkg);
                String data = call.getString("data");
                if (data != null) i.setData(Uri.parse(data));
            }
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(i);
            call.resolve();
        } catch (Exception e) {
            call.reject(e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    @PluginMethod
    public void saveFile(PluginCall call) {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType(call.getString("mime", "application/octet-stream"));
        i.putExtra(Intent.EXTRA_TITLE, call.getString("name", "file"));
        startActivityForResult(call, i, "saveResult");
    }

    @ActivityCallback
    private void saveResult(PluginCall call, ActivityResult result) {
        if (call == null) return;
        Intent data = result.getData();
        if (data == null || data.getData() == null) {
            JSObject r = new JSObject();
            r.put("saved", false);
            call.resolve(r);
            return;
        }
        Uri target = data.getData();
        pool.execute(() -> {
            try (OutputStream out = resolver().openOutputStream(target, "wt")) {
                out.write(Base64.decode(call.getString("data", ""), Base64.NO_WRAP));
                JSObject r = new JSObject();
                r.put("saved", true);
                r.put("uri", target.toString());
                call.resolve(r);
            } catch (Exception e) {
                call.reject(e.getClass().getSimpleName() + ": " + e.getMessage());
            }
        });
    }

    @PluginMethod
    public void shareFile(PluginCall call) {
        try {
            java.io.File dir = new java.io.File(getContext().getCacheDir(), "share");
            dir.mkdirs();
            java.io.File f = new java.io.File(dir, call.getString("name", "file"));
            try (java.io.FileOutputStream out = new java.io.FileOutputStream(f)) {
                out.write(Base64.decode(call.getString("data", ""), Base64.NO_WRAP));
            }
            Uri u = androidx.core.content.FileProvider.getUriForFile(getContext(), getContext().getPackageName() + ".fileprovider", f);
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType(call.getString("mime", "application/octet-stream"));
            send.putExtra(Intent.EXTRA_STREAM, u);
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            String pkg = call.getString("package");
            Intent chooser;
            if (pkg != null) {
                send.setPackage(pkg);
                chooser = send;
            } else {
                chooser = Intent.createChooser(send, call.getString("title", ""));
            }
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(chooser);
            call.resolve();
        } catch (Exception e) {
            call.reject(e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    @PluginMethod
    public void setGestureExclusion(PluginCall call) {
        JSArray arr = call.getArray("rects", new JSArray());
        getActivity().runOnUiThread(() -> {
            try {
                android.webkit.WebView wv = getBridge().getWebView();
                float d = getContext().getResources().getDisplayMetrics().density;
                java.util.List<android.graphics.Rect> rects = new java.util.ArrayList<>();
                for (int i = 0; i < arr.length(); i++) {
                    org.json.JSONObject o = arr.getJSONObject(i);
                    int x = Math.round((float) o.optDouble("x", 0) * d);
                    int y = Math.round((float) o.optDouble("y", 0) * d);
                    int w = Math.round((float) o.optDouble("w", 0) * d);
                    int h = Math.round((float) o.optDouble("h", 0) * d);
                    rects.add(new android.graphics.Rect(x, y, x + w, y + h));
                }
                androidx.core.view.ViewCompat.setSystemGestureExclusionRects(wv, rects);
                call.resolve();
            } catch (Exception e) {
                call.reject(e.getClass().getSimpleName() + ": " + e.getMessage());
            }
        });
    }

    private ContentResolver resolver() {
        return getContext().getContentResolver();
    }

    private static String[] strings(JSArray a) {
        if (a == null) return null;
        String[] out = new String[a.length()];
        for (int i = 0; i < out.length; i++) out[i] = a.optString(i);
        return out;
    }

    private static ContentValues values(JSObject o) {
        ContentValues v = new ContentValues();
        Iterator<String> keys = o.keys();
        while (keys.hasNext()) {
            String k = keys.next();
            Object val = o.opt(k);
            if (val instanceof Integer) v.put(k, (Integer) val);
            else if (val instanceof Long) v.put(k, (Long) val);
            else if (val instanceof Double) v.put(k, (Double) val);
            else if (val instanceof Boolean) v.put(k, (Boolean) val);
            else if (val == null || val == JSObject.NULL) v.putNull(k);
            else v.put(k, val.toString());
        }
        return v;
    }
}
