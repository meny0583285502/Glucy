package tk.glucodata.sukkar;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** Sukkarphone parents mode, drawn natively (no WebView): current value, recent readings and a small graph per device. */
public class SukkarParentsActivity extends Activity {
    private static final long REFRESH_MS = 60000;
    private final Handler h = new Handler(Looper.getMainLooper());
    private LinearLayout body;
    private TextView status;
    private int high = 250, low = 60;
    private boolean alive;

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#0f172a"));
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(12), dp(36), dp(12), dp(8));
        TextView title = new TextView(this);
        title.setText("סוכרפון");
        title.setTextColor(Color.WHITE);
        title.setTextSize(22);
        bar.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button site = new Button(this);
        site.setText("האתר המלא");
        site.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { startActivity(new Intent(SukkarParentsActivity.this, SukkarRemoteActivity.class)); } });
        bar.addView(site);
        Button menu = new Button(this);
        menu.setText("☰");
        menu.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { showMenu(); } });
        bar.addView(menu);
        root.addView(bar);

        status = new TextView(this);
        status.setTextColor(Color.parseColor("#94a3b8"));
        status.setPadding(dp(16), 0, dp(16), dp(4));
        root.addView(status);

        ScrollView sv = new ScrollView(this);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(12), dp(4), dp(12), dp(24));
        sv.addView(body);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        if (SukkarPrefs.phone(this).length() == 0) askPhone(""); else SukkarAlertService.start(this);
    }

    /** Native sign-in: just the phone number the child's account is registered under. */
    private void askPhone(String error) {
        final android.widget.EditText et = new android.widget.EditText(this);
        et.setInputType(android.text.InputType.TYPE_CLASS_PHONE);
        et.setHint("מספר הטלפון הרשום");
        et.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle("כניסה לסוכרפון")
            .setMessage(error.length() > 0 ? error : "הקלד את מספר הטלפון שאיתו נרשמת בסוכרפון")
            .setView(et).setCancelable(false);
        b.setPositiveButton("כניסה", new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                final String p = et.getText().toString().replaceAll("[^0-9]", "");
                if (p.length() < 7) { askPhone("מספר לא תקין"); return; }
                new Thread(new Runnable() { @Override public void run() {
                    String err = null;
                    try {
                        JSONObject j = new JSONObject(get("/devices?phone=" + p));
                        JSONArray a = j.optJSONArray("devices");
                        if (a == null || a.length() == 0) err = "המספר לא נמצא במערכת";
                    } catch (Exception e) { err = "לא ניתן להתחבר: " + e.getMessage(); }
                    final String fe = err;
                    runOnUiThread(new Runnable() { @Override public void run() {
                        if (fe != null) { askPhone(fe); return; }
                        SukkarPrefs.setPhone(SukkarParentsActivity.this, p);
                        SukkarAlertService.start(SukkarParentsActivity.this);
                        h.removeCallbacks(tick); h.post(tick);
                    } });
                } }).start();
            }
        });
        b.setNegativeButton("החלפת מצב", new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) { SukkarLauncherActivity.chooseAgain(SukkarParentsActivity.this); finish(); }
        });
        b.show();
    }

    @Override protected void onResume() { super.onResume(); alive = true; h.removeCallbacks(tick); h.post(tick); }
    @Override protected void onPause() { super.onPause(); alive = false; h.removeCallbacks(tick); }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!alive) return;
            new Thread(new Runnable() { @Override public void run() { load(); } }).start();
            h.postDelayed(this, REFRESH_MS);
        }
    };

    private void load() {
        final String phone = SukkarPrefs.phone(this);
        if (phone.length() == 0) return;
        try {
            try {
                JSONObject a = new JSONObject(get("/alert-settings?phone=" + phone));
                high = a.optInt("high", 250);
                low = a.optInt("low", 60);
            } catch (Exception e) {}
            JSONObject d = new JSONObject(get("/devices?phone=" + phone));
            JSONArray devs = d.optJSONArray("devices");
            final JSONArray[] reads;
            final String[] labels;
            final String[] notes;
            int n = devs == null ? 0 : devs.length();
            reads = new JSONArray[n];
            labels = new String[n];
            notes = new String[n];
            for (int k = 0; k < n; k++) {
                JSONObject dev = devs.getJSONObject(k);
                labels[k] = dev.optString("label", "");
                if (dev.optBoolean("paused")) { notes[k] = "החשבון מושהה"; continue; }
                int idx = dev.optInt("idx", k);
                try {
                    JSONObject r = new JSONObject(get("/data?phone=" + phone + "&dev=" + idx));
                    reads[k] = r.optJSONArray("readings");
                    if (reads[k] == null) notes[k] = r.optString("error", "אין נתונים");
                } catch (Exception e) { notes[k] = "שגיאת חיבור: " + e.getMessage(); }
            }
            final int count = n;
            runOnUiThread(new Runnable() { @Override public void run() { render(count, labels, reads, notes); } });
        } catch (final Exception e) {
            runOnUiThread(new Runnable() { @Override public void run() { status.setText("לא ניתן להתחבר: " + e.getMessage()); } });
        }
    }

    private int colorFor(int v) {
        if (v <= low) return Color.parseColor("#ef4444");
        if (v >= high) return Color.parseColor("#f59e0b");
        return Color.parseColor("#22c55e");
    }

    private void render(int n, String[] labels, JSONArray[] reads, String[] notes) {
        body.removeAllViews();
        status.setText("מתעדכן כל דקה");
        if (n == 0) { addText("אין מכשירים רשומים. פתח את האתר המלא להוספה.", 18, Color.WHITE); return; }
        for (int k = 0; k < n; k++) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackgroundColor(Color.parseColor("#1e293b"));
            card.setPadding(dp(16), dp(12), dp(16), dp(12));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, dp(8), 0, 0);
            body.addView(card, lp);
            if (labels[k].length() > 0) addTo(card, labels[k], 18, Color.parseColor("#cbd5e1"));
            JSONArray rd = reads[k];
            if (rd == null || rd.length() == 0) { addTo(card, notes[k] != null ? notes[k] : "אין נתונים עדיין", 16, Color.WHITE); continue; }
            try {
                JSONObject cur = rd.getJSONObject(0);
                int v = (int) Math.round(cur.optDouble("value", 0));
                String arrow = "";
                if (rd.length() > 1) {
                    double diff = v - rd.getJSONObject(1).optDouble("value", v);
                    arrow = diff >= 10 ? " ↑" : diff >= 4 ? " ↗" : diff <= -10 ? " ↓" : diff <= -4 ? " ↘" : " →";
                }
                TextView big = addTo(card, v + arrow, 72, colorFor(v));
                big.setGravity(Gravity.CENTER);
                TextView sub = addTo(card, cur.optString("ago", "") + "  ·  " + cur.optString("time", ""), 18, Color.parseColor("#cbd5e1"));
                sub.setGravity(Gravity.CENTER);
                final double[] vals = new double[rd.length()];
                for (int i = 0; i < rd.length(); i++) vals[i] = rd.getJSONObject(i).optDouble("value", 0);
                card.addView(new Graph(this, vals), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(150)));
                int shown = Math.min(rd.length(), 12);
                for (int i = 1; i < shown; i++) {
                    JSONObject r = rd.getJSONObject(i);
                    addTo(card, Math.round(r.optDouble("value", 0)) + "   ·   " + r.optString("time", "") + "   ·   " + r.optString("ago", ""), 15, Color.parseColor("#94a3b8"));
                }
            } catch (Exception e) { addTo(card, "שגיאה בהצגת הנתונים", 16, Color.WHITE); }
        }
    }

    private void addText(String t, int sp, int color) { addTo(body, t, sp, color); }

    private TextView addTo(LinearLayout parent, String t, int sp, int color) {
        TextView tv = new TextView(this);
        tv.setText(t);
        tv.setTextSize(sp);
        tv.setTextColor(color);
        parent.addView(tv);
        return tv;
    }

    private class Graph extends View {
        private final double[] v;
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG), guide = new Paint(), dot = new Paint(Paint.ANTI_ALIAS_FLAG);
        Graph(Activity a, double[] values) {
            super(a);
            v = values;
            line.setColor(Color.parseColor("#38bdf8")); line.setStyle(Paint.Style.STROKE); line.setStrokeWidth(dp(2));
            guide.setColor(Color.parseColor("#475569")); guide.setStrokeWidth(1);
            dot.setStyle(Paint.Style.FILL);
        }
        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), hgt = getHeight();
            double max = Math.max(high + 20, 0), min = 40;
            for (double x : v) { if (x > max) max = x; if (x < min) min = x; }
            float pad = dp(6);
            c.drawLine(0, y(high, min, max, hgt, pad), w, y(high, min, max, hgt, pad), guide);
            c.drawLine(0, y(low, min, max, hgt, pad), w, y(low, min, max, hgt, pad), guide);
            Path p = new Path();
            int n = v.length;
            for (int i = 0; i < n; i++) {
                // newest first: newest at the right edge
                float x = n == 1 ? w / 2f : w - pad - (w - 2 * pad) * i / (float) (n - 1);
                float yy = y(v[i], min, max, hgt, pad);
                if (i == 0) p.moveTo(x, yy); else p.lineTo(x, yy);
                dot.setColor(colorFor((int) Math.round(v[i])));
                c.drawCircle(x, yy, dp(3), dot);
            }
            c.drawPath(p, line);
        }
        private float y(double val, double min, double max, int hgt, float pad) {
            return (float) (hgt - pad - (val - min) / (max - min) * (hgt - 2 * pad));
        }
    }

    private void showMenu() {
        final String[] items = {"החלפת מספר (התנתקות)", "החלפת מצב (הורים / חיישן)", "יציאה מהאפליקציה"};
        new AlertDialog.Builder(this).setTitle("סוכרפון").setItems(items, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int which) {
                if (which == 0) {
                    SukkarPrefs.setPhone(SukkarParentsActivity.this, "");
                    stopService(new Intent(SukkarParentsActivity.this, SukkarAlertService.class));
                    askPhone("");
                } else if (which == 1) {
                    stopService(new Intent(SukkarParentsActivity.this, SukkarAlertService.class));
                    SukkarLauncherActivity.chooseAgain(SukkarParentsActivity.this);
                    finish();
                } else {
                    stopService(new Intent(SukkarParentsActivity.this, SukkarAlertService.class));
                    finishAffinity();
                }
            }
        }).show();
    }

    private String get(String path) throws Exception {
        try { return get(SukkarPrefs.BASE, path); } catch (Exception first) { return get(SukkarPrefs.ALT, path); }
    }

    private String get(String base, String path) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(base + path).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(25000);
        c.setRequestProperty("User-Agent", "SukkarphoneApp/1.0");
        try {
            InputStream in = c.getInputStream();
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
            return o.toString("UTF-8");
        } finally { c.disconnect(); }
    }
}
