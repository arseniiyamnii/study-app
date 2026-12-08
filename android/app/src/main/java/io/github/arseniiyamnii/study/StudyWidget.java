package io.github.arseniiyamnii.study;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.util.SizeF;
import android.widget.RemoteViews;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

public class StudyWidget extends AppWidgetProvider {
    static final String PREFS = "study_widget";
    private static final Uri DECKS = Uri.parse("content://com.ichi2.anki.flashcards/decks");

    static void refresh(Context ctx) {
        Intent i = new Intent(ctx, StudyWidget.class).setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE);
        int[] ids = AppWidgetManager.getInstance(ctx).getAppWidgetIds(new ComponentName(ctx, StudyWidget.class));
        if (ids.length == 0) return;
        i.putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids);
        ctx.sendBroadcast(i);
    }

    @Override
    public void onUpdate(Context ctx, AppWidgetManager mgr, int[] ids) {
        PendingResult pr = goAsync();
        new Thread(() -> {
            try {
                State s = compute(ctx);
                for (int id : ids) mgr.updateAppWidget(id, views(ctx, mgr, id, s));
            } catch (Exception ignored) {
            } finally {
                pr.finish();
            }
        }).start();
    }

    @Override
    public void onAppWidgetOptionsChanged(Context ctx, AppWidgetManager mgr, int id, Bundle opts) {
        onUpdate(ctx, mgr, new int[] { id });
    }

    static final class Line {
        String text;
        int left;
        Line(String text, int left) { this.text = text; this.left = left; }
    }

    static final class State {
        int total;
        double frac;
        int color;
        boolean has;
        List<Line> lines = new ArrayList<>();
    }

    static String today() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    static State compute(Context ctx) throws Exception {
        SharedPreferences p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        State s = new State();
        String raw = p.getString("data", null);
        if (raw == null) return s;
        s.has = true;
        JSONObject d = new JSONObject(raw);
        String day = today();
        boolean sameDay = day.equals(d.optString("day"));
        List<Double> fracs = new ArrayList<>();

        JSONObject pwa = d.optJSONObject("pwa");
        if (pwa != null) {
            int done = sameDay ? pwa.optInt("done") : 0;
            int goal = Math.max(1, sameDay ? pwa.optInt("goal", 10) : pwa.optInt("goalNext", pwa.optInt("goal", 10)));
            int base = Math.max(1, sameDay ? pwa.optInt("base", goal) : goal);
            String tier = sameDay ? pwa.optString("tier", "fire") : "fire";
            String icon = "blue".equals(tier) ? "💙" : "black".equals(tier) ? "🖤" : "🔥";
            int left = Math.max(0, goal - done);
            s.total += left;
            fracs.add(Math.max(0, base - done) / (double) base);
            s.lines.add(new Line("🇬🇷 Греческий " + (left == 0 ? "✓ " : "") + icon + " " + done + "/" + goal, left));
        }

        JSONArray anki = d.optJSONArray("anki");
        Map<String, int[]> droid = null;
        if (anki != null) {
            for (int i = 0; i < anki.length(); i++) {
                JSONObject a = anki.getJSONObject(i);
                int[] c = null;
                if ("ankidroid".equals(a.optString("kind"))) {
                    if (droid == null) droid = readDecks(ctx);
                    if (droid != null) c = sumDroid(droid, a.optJSONArray("decks"));
                }
                if (c == null) {
                    JSONObject cc = a.optJSONObject("counts");
                    if (cc == null) continue;
                    c = new int[] { cc.optInt("new"), cc.optInt("learn"), cc.optInt("review") };
                }
                int left = c[0] + c[1] + c[2];
                String key = "peak_" + a.optString("id");
                String pk = p.getString(key, "");
                int peak = pk.startsWith(day + "|") ? Integer.parseInt(pk.substring(day.length() + 1)) : 0;
                if (left > peak) {
                    peak = left;
                    p.edit().putString(key, day + "|" + peak).apply();
                }
                s.total += left;
                if (peak > 0) fracs.add(left / (double) peak);
                s.lines.add(new Line("🗂 " + a.optString("name") + (left == 0 ? " ✓" : "  " + c[0] + " · " + c[1] + " · " + c[2]), left));
            }
        }

        double sum = 0;
        for (double f : fracs) sum += f;
        s.frac = fracs.isEmpty() ? 0 : sum / fracs.size();
        s.color = color(s.total == 0 ? 0 : s.frac, Calendar.getInstance());
        return s;
    }

    static int color(double left, Calendar now) {
        double min = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        double start = 7 * 60, end = 23 * 60 + 50;
        double t = Math.max(0, Math.min(1, (min - start) / (end - start)));
        double allowed = 1 - t * t;
        double danger;
        if (left <= 0) danger = 0;
        else if (allowed <= 0.001) danger = 1;
        else danger = Math.max(0, Math.min(1, left / allowed - 1));
        float hue = (float) (120 * (1 - danger));
        return Color.HSVToColor(new float[] { hue, 0.78f, 0.78f });
    }

    static Map<String, int[]> readDecks(Context ctx) {
        try (Cursor c = ctx.getContentResolver().query(DECKS, null, null, null, null)) {
            if (c == null) return null;
            Map<String, int[]> m = new HashMap<>();
            int iId = c.getColumnIndex("deck_id"), iName = c.getColumnIndex("deck_name"), iCnt = c.getColumnIndex("deck_count");
            while (c.moveToNext()) {
                JSONArray cnt = new JSONArray(c.getString(iCnt));
                String name = c.getString(iName);
                m.put(c.getString(iId) + "\u0000" + name, new int[] { cnt.optInt(2), cnt.optInt(0), cnt.optInt(1) });
            }
            return m;
        } catch (Exception e) {
            return null;
        }
    }

    static int[] sumDroid(Map<String, int[]> all, JSONArray ids) {
        List<String> roots = new ArrayList<>();
        for (String k : all.keySet()) {
            String id = k.substring(0, k.indexOf('\u0000')), name = k.substring(k.indexOf('\u0000') + 1);
            boolean pick;
            if (ids == null || ids.length() == 0) pick = !name.contains("::");
            else {
                pick = false;
                for (int i = 0; i < ids.length(); i++) if (id.equals(ids.optString(i))) pick = true;
            }
            if (pick) roots.add(k);
        }
        int[] t = new int[3];
        for (String k : roots) {
            String name = k.substring(k.indexOf('\u0000') + 1);
            boolean nested = false;
            for (String o : roots) {
                String on = o.substring(o.indexOf('\u0000') + 1);
                if (!on.equals(name) && name.startsWith(on + "::")) nested = true;
            }
            if (nested) continue;
            int[] c = agg(all, name);
            for (int i = 0; i < 3; i++) t[i] += c[i];
        }
        return t;
    }

    static int[] agg(Map<String, int[]> all, String name) {
        int[] own = null;
        for (Map.Entry<String, int[]> e : all.entrySet()) {
            if (e.getKey().substring(e.getKey().indexOf('\u0000') + 1).equals(name)) { own = e.getValue(); break; }
        }
        int depth = name.split("::", -1).length;
        int[] t = new int[3];
        boolean kids = false;
        for (String k : all.keySet()) {
            String n = k.substring(k.indexOf('\u0000') + 1);
            if (n.startsWith(name + "::") && n.split("::", -1).length == depth + 1) {
                kids = true;
                int[] c = agg(all, n);
                for (int i = 0; i < 3; i++) t[i] += c[i];
            }
        }
        if (!kids) return own != null ? own : t;
        return t;
    }

    static Bitmap badge(State s, int px) {
        Bitmap b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        bg.setColor(s.has ? s.color : Color.GRAY);
        float r = px * 0.28f;
        cv.drawRoundRect(new RectF(0, 0, px, px), r, r, bg);
        Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
        t.setColor(Color.WHITE);
        t.setTextAlign(Paint.Align.CENTER);
        t.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        t.setShadowLayer(px * 0.03f, 0, px * 0.01f, 0x66000000);
        String main = !s.has ? "?" : s.total == 0 ? "✓" : String.valueOf(s.total);
        float size = px * (main.length() <= 2 ? 0.5f : main.length() == 3 ? 0.4f : 0.3f);
        t.setTextSize(size);
        cv.drawText(main, px / 2f, px * 0.5f + size * 0.3f, t);
        Paint l = new Paint(t);
        l.setTypeface(Typeface.DEFAULT);
        l.setTextSize(px * 0.14f);
        cv.drawText(!s.has ? "открой" : s.total == 0 ? "готово" : "учёба", px / 2f, px * 0.86f, l);
        return b;
    }

    static RemoteViews small(Context ctx, State s, PendingIntent open) {
        RemoteViews v = new RemoteViews(ctx.getPackageName(), R.layout.widget_small);
        v.setImageViewBitmap(R.id.badge, badge(s, 192));
        v.setOnClickPendingIntent(R.id.root, open);
        return v;
    }

    static RemoteViews wide(Context ctx, State s, PendingIntent open) {
        RemoteViews v = new RemoteViews(ctx.getPackageName(), R.layout.widget_wide);
        v.setImageViewBitmap(R.id.badge, badge(s, 192));
        StringBuilder sb = new StringBuilder();
        if (!s.has) sb.append("Открой «Учёбу», чтобы виджет узнал задания");
        for (Line l : s.lines) sb.append(sb.length() > 0 ? "\n" : "").append(l.text);
        v.setTextViewText(R.id.lines, sb.toString());
        v.setTextViewText(R.id.updated, "обновлено " + new SimpleDateFormat("HH:mm", Locale.US).format(new Date()));
        v.setOnClickPendingIntent(R.id.root, open);
        return v;
    }

    static RemoteViews views(Context ctx, AppWidgetManager mgr, int id, State s) {
        Intent i = new Intent(ctx, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent open = PendingIntent.getActivity(ctx, 0, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        if (Build.VERSION.SDK_INT >= 31) {
            Map<SizeF, RemoteViews> m = new HashMap<>();
            m.put(new SizeF(40f, 40f), small(ctx, s, open));
            m.put(new SizeF(150f, 40f), wide(ctx, s, open));
            return new RemoteViews(m);
        }
        Bundle o = mgr.getAppWidgetOptions(id);
        int w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0);
        return w >= 150 ? wide(ctx, s, open) : small(ctx, s, open);
    }
}
