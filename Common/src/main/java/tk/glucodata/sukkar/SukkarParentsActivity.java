package tk.glucodata.sukkar;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Sukkarphone parents mode, drawn natively (no WebView, no browser): all the readings per device,
 * alert settings, monthly e-mail report, linked phones and insulin, with the same server calls as the site.
 */
public class SukkarParentsActivity extends Activity {
    private static final long REFRESH_MS = 60000;
    private static final long REFRESH_MS_UNUSED = 0;
    private int BG, CARD, MUTED, TEXT, LINE, ACCENT, BTN2, ON;
    private final Handler h = new Handler(Looper.getMainLooper());
    private LinearLayout cards, insBox, linkedBox, sections;
    private TextView updated;
    private boolean alive;
    private boolean hasNs;
    private boolean sound;
    private String lastBeepKey = "";
    private android.media.ToneGenerator tone;
    private android.widget.Spinner monthSel;

    // settings form fields
    private CheckBox alertEnabled, shabbat, rptEnabled, rptIns, insShow;
    private EditText alertHigh, alertLow, rptEmail, rptCc, newPhone;
    private TextView alertMsg, rptMsg, linkMsg, insNote;
    private View rptInsRow, insSection;

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }
    private String phone() { return SukkarPrefs.phone(this); }

    private static int colorFor(double v) {
        if (v < 55) return Color.parseColor("#f87171");
        if (v < 70) return Color.parseColor("#fbbf24");
        if (v <= 180) return Color.parseColor("#4ade80");
        if (v <= 240) return Color.parseColor("#fb923c");
        return Color.parseColor("#ef4444");
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        SukkarTheme.load(this);
        BG = SukkarTheme.BG; CARD = SukkarTheme.CARD; MUTED = SukkarTheme.MUTED; TEXT = SukkarTheme.TEXT; LINE = SukkarTheme.LINE;
        ACCENT = SukkarTheme.ACCENT; BTN2 = SukkarTheme.BTN2; ON = SukkarTheme.ON;
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(14), dp(34), dp(8), dp(6));
        TextView title = new TextView(this);
        title.setText("סוכרפון");
        title.setTextColor(ACCENT);
        title.setTextSize(22);
        bar.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button menu = new Button(this);
        menu.setText("☰");
        menu.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { showMenu(); } });
        bar.addView(menu);
        root.addView(bar);

        ScrollView sv = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(12), dp(2), dp(12), dp(28));
        sv.addView(body);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        updated = text(body, "", 14, MUTED);
        updated.setGravity(Gravity.CENTER);
        cards = new LinearLayout(this);
        cards.setOrientation(LinearLayout.VERTICAL);
        body.addView(cards);
        insBox = new LinearLayout(this);
        insBox.setOrientation(LinearLayout.VERTICAL);
        body.addView(insBox);
        sections = new LinearLayout(this);
        sections.setOrientation(LinearLayout.VERTICAL);
        body.addView(sections);
        buildSections();
        setContentView(root);
        if (phone().length() == 0) openAuth(); else { SukkarAlertService.start(this); loadAll(); }
    }

    // ---------- small view helpers ----------
    private TextView text(ViewGroup p, String t, int sp, int color) {
        TextView tv = new TextView(this);
        tv.setText(t); tv.setTextSize(sp); tv.setTextColor(color);
        p.addView(tv);
        return tv;
    }

    private LinearLayout card(ViewGroup p, int border) {
        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.HORIZONTAL);
        GradientDrawable g = new GradientDrawable();
        g.setColor(CARD); g.setCornerRadius(dp(12));
        outer.setBackground(g);
        if (border != 0) {
            View stripe = new View(this);
            stripe.setBackgroundColor(border);
            outer.addView(stripe, new LinearLayout.LayoutParams(dp(6), ViewGroup.LayoutParams.MATCH_PARENT));
            outer.setClipToOutline(true);
        }
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(16), dp(12), dp(16), dp(12));
        outer.addView(c, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, dp(10));
        p.addView(outer, lp);
        c.setTag(outer);
        return c;
    }

    private void box(View v, boolean filled) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(8));
        if (filled) g.setColor(ACCENT); else { g.setColor(BG); g.setStroke(dp(1), LINE); }
        v.setBackground(g);
    }

    private EditText field(ViewGroup p, String hint, int type) {
        EditText e = new EditText(this);
        e.setHint(hint); e.setInputType(type);
        e.setTextColor(TEXT); e.setHintTextColor(MUTED);
        e.setPadding(dp(11), dp(9), dp(11), dp(9));
        box(e, false);
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ep.setMargins(0, dp(6), 0, dp(4));
        p.addView(e, ep);
        return e;
    }

    private CheckBox check(ViewGroup p, String label) {
        CheckBox c = new CheckBox(this);
        c.setText(label); c.setTextColor(TEXT);
        p.addView(c);
        return c;
    }

    private Button button(ViewGroup p, String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label); b.setOnClickListener(l);
        b.setTextColor(ON); b.setAllCaps(false); b.setTypeface(null, android.graphics.Typeface.BOLD);
        box(b, true);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.setMargins(0, dp(6), 0, dp(4));
        p.addView(b, bp);
        return b;
    }

    /** A collapsible section: tap the heading to open or close. */
    private LinearLayout section(String heading, boolean open) {
        LinearLayout c = card(sections, 0);
        final LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setVisibility(open ? View.VISIBLE : View.GONE);
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView ht = text(head, heading, 16, TEXT);
        ht.setTypeface(null, android.graphics.Typeface.BOLD);
        head.removeView(ht);
        head.addView(ht, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView sign = text(head, open ? "−" : "+", 22, MUTED);
        head.setPadding(0, dp(2), 0, dp(2));
        head.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) {
            boolean show = content.getVisibility() != View.VISIBLE;
            content.setVisibility(show ? View.VISIBLE : View.GONE);
            sign.setText(show ? "−" : "+");
        } });
        c.addView(head);
        c.addView(content);
        c.setTag(content);
        return content;
    }

    private TextView snoozeMsg;

    private void refreshSnooze() {
        if (snoozeMsg == null) return;
        long u = SukkarPrefs.snoozeUntil(this);
        if (u > System.currentTimeMillis()) {
            snoozeMsg.setText("ההתראות והצליל מושתקים עד " + new java.text.SimpleDateFormat("HH:mm").format(new java.util.Date(u)));
            snoozeMsg.setTextColor(Color.parseColor("#fbbf24"));
        } else {
            snoozeMsg.setText("ההתראות פעילות");
            snoozeMsg.setTextColor(MUTED);
        }
    }

    private void snoozeRow(ViewGroup p, String[] labels, final int[] mins) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < labels.length; i++) {
            final int m = mins[i];
            Button b = new Button(this);
            b.setText(labels[i]); b.setTextColor(ON); b.setAllCaps(false); b.setTypeface(null, android.graphics.Typeface.BOLD);
            box(b, true);
            b.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) {
                SukkarPrefs.setSnoozeUntil(SukkarParentsActivity.this, System.currentTimeMillis() + m * 60000L);
                refreshSnooze();
            } });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(dp(3), dp(6), dp(3), dp(2));
            row.addView(b, lp);
        }
        p.addView(row);
    }

    private void buildSections() {
        // snooze alerts
        LinearLayout sn = section("השתקת התראות", true);
        snoozeMsg = text(sn, "", 14, MUTED);
        snoozeRow(sn, new String[]{"15 דקות", "30 דקות", "שעה"}, new int[]{15, 30, 60});
        snoozeRow(sn, new String[]{"שעתיים", "4 שעות", "8 שעות"}, new int[]{120, 240, 480});
        button(sn, "הפעלת התראות עכשיו", new View.OnClickListener() { @Override public void onClick(View v) {
            SukkarPrefs.setSnoozeUntil(SukkarParentsActivity.this, 0L);
            refreshSnooze();
        } });
        text(sn, "משתיק את ההתראות וצליל ההתראה באפליקציה הזו. צינתוקים בטלפון מהמערכת הקולית לא מושפעים.", 12, MUTED);
        refreshSnooze();

        // alerts
        LinearLayout a = section("ניהול התראות (צינתוק)", true);
        alertEnabled = check(a, "שלחו צינתוק כשהערך חורג");
        alertHigh = field(a, "צינתוק כשהערך מעל", InputType.TYPE_CLASS_NUMBER);
        alertLow = field(a, "צינתוק כשהערך מתחת ל-", InputType.TYPE_CLASS_NUMBER);
        button(a, "שמירת הגדרות", new View.OnClickListener() { @Override public void onClick(View v) { saveAlerts(); } });
        alertMsg = text(a, "", 14, MUTED);
        shabbat = check(a, "כרגע אין צינתוקים בשבת וביו״ט. האם אתם מעוניינים לקבל?");
        text(a, "אפשר לבטל בכל רגע. כרגע זה עדיין לא עובד, אנחנו בתהליך רישום.", 13, MUTED);
        shabbat.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { saveShabbat(); } });

        // insulin
        LinearLayout ins = section("נתוני הזרקה (בולוס)", true);
        insSection = (View) ((View) ins.getParent()).getParent();
        insSection.setVisibility(View.GONE);
        insShow = check(ins, "הצג נתוני הזרקה");
        insNote = text(ins, "", 13, MUTED);
        insShow.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { saveInsulin(); } });

        // report
        LinearLayout r = section("דוח חודשי", false);
        monthSel = new android.widget.Spinner(this);
        final String[] names = {"ינואר","פברואר","מרץ","אפריל","מאי","יוני","יולי","אוגוסט","ספטמבר","אוקטובר","נובמבר","דצמבר"};
        final String[] vals = new String[3]; String[] labels = new String[3];
        java.util.Calendar cal = java.util.Calendar.getInstance();
        for (int i = 0; i < 3; i++) {
            int mm = cal.get(java.util.Calendar.MONTH) - i, yy = cal.get(java.util.Calendar.YEAR);
            if (mm < 0) { mm += 12; yy -= 1; }
            vals[i] = yy + "-" + (mm + 1 < 10 ? "0" : "") + (mm + 1);
            labels[i] = names[mm] + " " + yy + (i == 0 ? " (עד היום)" : "");
        }
        monthSel.setAdapter(new android.widget.ArrayAdapter<String>(this, android.R.layout.simple_spinner_dropdown_item, labels));
        r.addView(monthSel);
        final String[] fvals = vals;
        button(r, "הצגה והורדת הדוח (נפתח בדפדפן)", new View.OnClickListener() { @Override public void onClick(View v) {
            browse("/report?phone=" + phone() + "&month=" + fvals[monthSel.getSelectedItemPosition()]); } });
        text(r, "ממוצע, מספר מדידות וטבלה יומית. אפשר להוריד כאקסל או לשמור כ-PDF.", 13, MUTED);
        rptEnabled = check(r, "שלחו לי דוח חודשי למייל (ב-1 לכל חודש)");
        rptEmail = field(r, "מייל", InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS | InputType.TYPE_CLASS_TEXT);
        rptCc = field(r, "עוד מיילים, מופרדים בפסיק", InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS | InputType.TYPE_CLASS_TEXT);
        rptIns = check(r, "כלול בדוח נתוני הזרקה (בולוס)");
        rptInsRow = rptIns;
        rptInsRow.setVisibility(View.GONE);
        button(r, "שמירת דוח למייל", new View.OnClickListener() { @Override public void onClick(View v) { saveReport(); } });
        rptMsg = text(r, "", 14, MUTED);

        // linked phones
        LinearLayout l = section("מספרים מקושרים", false);
        newPhone = field(l, "מספר טלפון נוסף", InputType.TYPE_CLASS_PHONE);
        button(l, "קשר מספר", new View.OnClickListener() { @Override public void onClick(View v) { linkPhone(); } });
        linkMsg = text(l, "", 14, MUTED);
        linkedBox = new LinearLayout(this);
        linkedBox.setOrientation(LinearLayout.VERTICAL);
        l.addView(linkedBox);

        LinearLayout info = section("מידע ועוד", false);
        text(info, "אפשר לשמוע את הערכים גם בטלפון, במערכת סוכרפון, דרך מספר הטלפון שהוזן.", 14, TEXT);
        final CheckBox snd = check(info, "🔔 אפשר צליל התראה");
        snd.setChecked("1".equals(SukkarPrefs.str(this, "sound")));
        sound = snd.isChecked();
        snd.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) {
            sound = snd.isChecked(); SukkarPrefs.putStr(SukkarParentsActivity.this, "sound", sound ? "1" : "0");
            if (sound) beep();
        } });
        button(info, "הוספת מכשיר או אדם נוסף", new View.OnClickListener() { @Override public void onClick(View v) {
            startActivityForResult(new Intent(SukkarParentsActivity.this, SukkarAuthActivity.class).putExtra("add", true), 78); } });
        button(info, "יצירת קשר ופניות", new View.OnClickListener() { @Override public void onClick(View v) { SukkarContact.show(SukkarParentsActivity.this); } });
        button(info, "תוכנות ואפליקציות להורדה (בדפדפן)", new View.OnClickListener() { @Override public void onClick(View v) { browse("/#apps"); } });
    }

    private void browse(String path) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(SukkarPrefs.BASE + path))); } catch (Exception e) { Toast.makeText(this, "לא נמצא דפדפן במכשיר", Toast.LENGTH_SHORT).show(); }
    }

    private void beep() {
        try {
            if (tone == null) tone = new android.media.ToneGenerator(android.media.AudioManager.STREAM_ALARM, 90);
            tone.startTone(android.media.ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 600);
        } catch (Exception e) {}
    }

    // ---------- lifecycle / refresh ----------
    @Override protected void onResume() { super.onResume(); alive = true; h.removeCallbacks(tick); h.post(tick); h.removeCallbacks(agoTick); h.postDelayed(agoTick, 20000); }
    @Override protected void onPause() { super.onPause(); alive = false; h.removeCallbacks(tick); h.removeCallbacks(agoTick); }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!alive) return;
            bg(new Runnable() { @Override public void run() { loadReadings(); } });
            h.postDelayed(this, REFRESH_MS);
        }
    };

    private void bg(Runnable r) { new Thread(r).start(); }
    private void ui(Runnable r) { runOnUiThread(r); }

    private void loadAll() {
        bg(new Runnable() { @Override public void run() { loadReadings(); loadAlerts(); loadReport(); loadLinked(); } });
    }

    private void loadReadings() {
        final String ph = phone();
        if (ph.length() == 0) return;
        try {
            JSONObject d = new JSONObject(get("/devices?phone=" + ph));
            final JSONArray devs = d.optJSONArray("devices") == null ? new JSONArray() : d.optJSONArray("devices");
            final int n = devs.length();
            final JSONObject[] res = new JSONObject[n];
            for (int k = 0; k < n; k++) {
                int idx = devs.getJSONObject(k).optInt("idx", k);
                try { res[k] = new JSONObject(get("/data?phone=" + ph + "&dev=" + idx)); }
                catch (Exception e) { res[k] = new JSONObject().put("error", "שגיאת רשת"); }
            }
            ui(new Runnable() { @Override public void run() { renderReadings(devs, res); } });
        } catch (final Exception e) {
            ui(new Runnable() { @Override public void run() { updated.setText("לא ניתן להתחבר: " + e.getMessage()); } });
        }
    }

    private void renderReadings(JSONArray devs, JSONObject[] res) {
        cards.removeAllViews();
        agoViews.clear(); agoTs.clear();
        int n = devs.length();
        if (n == 0) { text(cards, "אין כרגע חשבון מחובר למספר הזה. אפשר לחבר חשבון חדש דרך האתר של סוכרפון.", 16, TEXT); updated.setText(""); return; }
        boolean problem = false;
        for (int k = 0; k < n; k++) {
            JSONObject dev = devs.optJSONObject(k), r = res[k];
            if (n > 1) { TextView t = text(cards, dev.optString("label", ""), 20, TEXT); t.setPadding(0, dp(12), 0, 0); }
            if (r.optBoolean("paused")) {
                LinearLayout c = card(cards, 0);
                text(c, "החשבון מושהה.", 16, TEXT);
                final int idx = dev.optInt("idx", k);
                button(c, "חזרה לחשבון", new View.OnClickListener() { @Override public void onClick(View v) {
                    JSONObject o = new JSONObject();
                    try { o.put("phone", phone()); o.put("idx", idx); } catch (Exception e) {}
                    post("/resume-device", o, new Runnable() { @Override public void run() { loadAll(); } });
                } });
                continue;
            }
            JSONArray rd = r.optJSONArray("readings");
            if (r.has("error") || rd == null || rd.length() == 0) {
                problem = true;
                LinearLayout c = card(cards, 0);
                text(c, r.optString("error", "אין נתונים זמינים"), 16, TEXT);
                continue;
            }
            int high = alertHighV, low = alertLowV;
            addHero(rd, high, low);
            if (rd.length() > 1) { TextView lt = text(cards, "מדידות אחרונות", 13, MUTED); lt.setPadding(dp(4), dp(6), 0, dp(4)); }
            for (int i = 0; i < rd.length(); i++) {
                JSONObject x = rd.optJSONObject(i);
                if (x == null) continue;
                double v = x.optDouble("value", 0);
                boolean alert = i == 0 && (v > high || v < low);
                if (alert) {
                    String key = k + ":" + Math.round(v) + "@" + x.optString("time", "");
                    if (!key.equals(lastBeepKey)) { lastBeepKey = key; if (sound && !SukkarPrefs.snoozed(this)) beep(); }
                }
                LinearLayout c = card(cards, alert ? Color.parseColor("#ef4444") : colorFor(v));
                LinearLayout row = new LinearLayout(this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                c.addView(row);
                TextView tm = text(row, x.optString("ago", "") + " (" + x.optString("time", "") + ")", 14, MUTED);
                row.removeView(tm);
                row.addView(tm, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                TextView val = text(row, (alert ? "⚠️ " : "") + Math.round(v), 26, colorFor(v));
                val.setTypeface(null, android.graphics.Typeface.BOLD);
                text(row, "  מ״ג/ד״ל", 11, MUTED);
            }
        }
        updated.setText(problem ? "חלק מהנתונים לא זמינים" : "עודכן: " + new java.text.SimpleDateFormat("HH:mm:ss").format(new java.util.Date()));
    }

    private final java.util.ArrayList<TextView> agoViews = new java.util.ArrayList<TextView>();
    private final java.util.ArrayList<Long> agoTs = new java.util.ArrayList<Long>();
    private final Runnable agoTick = new Runnable() {
        @Override public void run() {
            if (!alive) return;
            for (int i = 0; i < agoViews.size(); i++) agoViews.get(i).setText(SukkarHeroView.agoText(agoTs.get(i)));
            refreshSnooze();
            h.postDelayed(this, 20000);
        }
    };

    /** Big circle with value + trend arrow + "updated X ago" for the newest reading. */
    private void addHero(JSONArray rd, int high, int low) {
        JSONObject a = rd.optJSONObject(0);
        if (a == null) return;
        double v = a.optDouble("value", 0);
        long ts = a.optLong("ts", 0);
        boolean old = ts > 0 && System.currentTimeMillis() - ts > 20 * 60000L;
        double rate = Double.NaN, delta = 0; int mins = 0;
        if (ts > 0 && !old) {
            double bestGap = 1e9;
            for (int i = 1; i < rd.length(); i++) {
                JSONObject x = rd.optJSONObject(i);
                if (x == null || x.optLong("ts", 0) <= 0) continue;
                double diff = (ts - x.optLong("ts", 0)) / 60000.0;
                if (diff < 7 || diff > 30) continue;
                double gap = Math.abs(diff - 15);
                if (gap < bestGap) { bestGap = gap; delta = v - x.optDouble("value", v); mins = (int) Math.round(diff); rate = delta / diff; }
            }
        }
        boolean alert = v > high || v < low;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(0, dp(6), 0, dp(18));
        SukkarHeroView hv = new SukkarHeroView(this);
        hv.set((int) Math.round(v), colorFor(v), rate, old, alert);
        box.addView(hv);
        TextView ago = text(box, ts > 0 ? SukkarHeroView.agoText(ts) : "עודכן " + a.optString("ago", ""), 20, TEXT);
        ago.setGravity(Gravity.CENTER);
        ago.setTypeface(null, android.graphics.Typeface.BOLD);
        ago.setPadding(0, dp(14), 0, 0);
        if (ts > 0) { agoViews.add(ago); agoTs.add(ts); }
        String sub;
        if (!Double.isNaN(rate)) sub = SukkarHeroView.title(rate) + " (" + (delta > 0 ? "+" : (delta < 0 ? "−" : "")) + Math.round(Math.abs(delta)) + " ב-" + mins + " דקות)";
        else if (old) sub = "המדידה האחרונה ישנה, אין מגמה";
        else sub = a.optString("time", "").length() > 0 ? "שעת מדידה " + a.optString("time", "") : "";
        if (sub.length() > 0) { TextView st = text(box, sub, 15, MUTED); st.setGravity(Gravity.CENTER); }
        cards.addView(box, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private int alertHighV = 250, alertLowV = 60;

    private void loadAlerts() {
        try {
            final JSONObject d = new JSONObject(get("/alert-settings?phone=" + phone()));
            if (d.has("error")) return;
            alertHighV = d.optInt("high", 250); alertLowV = d.optInt("low", 60);
            ui(new Runnable() { @Override public void run() {
                alertEnabled.setChecked(d.optBoolean("enabled")); shabbat.setChecked(d.optBoolean("shabbat"));
                alertHigh.setText(String.valueOf(d.optInt("high", 250))); alertLow.setText(String.valueOf(d.optInt("low", 60)));
            } });
        } catch (Exception e) {}
    }

    private void loadReport() {
        try {
            final JSONObject d = new JSONObject(get("/report-settings?phone=" + phone()));
            if (d.has("error")) return;
            hasNs = d.optBoolean("hasNs");
            ui(new Runnable() { @Override public void run() {
                rptEnabled.setChecked(d.optBoolean("enabled")); rptEmail.setText(d.optString("email", "")); rptCc.setText(d.optString("cc", ""));
                rptIns.setChecked(d.optBoolean("reportInsulin"));
                rptInsRow.setVisibility(hasNs ? View.VISIBLE : View.GONE);
                insSection.setVisibility(hasNs ? View.VISIBLE : View.GONE);
                insShow.setChecked(d.optBoolean("showInsulin"));
                refreshInsulin();
            } });
        } catch (Exception e) {}
    }

    private void loadLinked() {
        try {
            JSONObject d = new JSONObject(get("/linked?phone=" + phone()));
            final JSONArray ph = d.optJSONArray("phones") == null ? new JSONArray() : d.optJSONArray("phones");
            ui(new Runnable() { @Override public void run() { renderLinked(ph); } });
        } catch (Exception e) {}
    }

    private void renderLinked(JSONArray phones) {
        linkedBox.removeAllViews();
        text(linkedBox, "מספרים מקושרים:", 15, MUTED);
        final String me = phone();
        for (int i = 0; i < phones.length(); i++) {
            final String p = phones.optString(i);
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            linkedBox.addView(row);
            TextView t = text(row, p + (p.equals(me) ? " (שלך)" : ""), 17, TEXT);
            row.removeView(t);
            row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            Button edit = new Button(this); edit.setText("עריכה");
            edit.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { editPhone(p); } });
            row.addView(edit);
            if (!p.equals(me)) {
                Button rm = new Button(this); rm.setText("הסרה");
                rm.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { removePhone(p); } });
                row.addView(rm);
            }
        }
    }

    // ---------- actions ----------
    private void post(final String path, final JSONObject body, final Runnable then) {
        bg(new Runnable() { @Override public void run() {
            try { postJson(path, body); } catch (Exception e) {}
            if (then != null) ui(then);
        } });
    }

    private interface Result { void done(JSONObject d, String err); }

    private void call(final String path, final JSONObject body, final Result r) {
        bg(new Runnable() { @Override public void run() {
            JSONObject d = null; String err = null;
            try { d = new JSONObject(postJson(path, body)); } catch (Exception e) { err = "שגיאת רשת"; }
            final JSONObject fd = d; final String fe = err;
            ui(new Runnable() { @Override public void run() { r.done(fd, fe); } });
        } });
    }

    private void saveAlerts() {
        JSONObject o = new JSONObject();
        try { o.put("phone", phone()); o.put("enabled", alertEnabled.isChecked()); o.put("high", alertHigh.getText().toString()); o.put("low", alertLow.getText().toString()); } catch (Exception e) {}
        alertMsg.setText("");
        call("/alert-settings", o, new Result() { @Override public void done(JSONObject d, String err) {
            if (d != null && d.optBoolean("success")) {
                alertHighV = d.optInt("high", alertHighV); alertLowV = d.optInt("low", alertLowV);
                alertMsg.setText(d.optBoolean("enabled") ? "נשמר. צינתוק יישלח מעל " + d.optInt("high") + " או מתחת ל-" + d.optInt("low") : "נשמר. התראה טלפונית כבויה");
                bg(new Runnable() { @Override public void run() { loadReadings(); } });
            } else alertMsg.setText(d != null ? d.optString("error", "שגיאה בשמירה") : err);
        } });
    }

    private void saveShabbat() {
        final boolean on = shabbat.isChecked();
        JSONObject o = new JSONObject();
        try { o.put("phone", phone()); o.put("shabbatOnly", true); o.put("shabbat", on); } catch (Exception e) {}
        call("/alert-settings", o, new Result() { @Override public void done(JSONObject d, String err) {
            if (d == null || !d.optBoolean("success")) { shabbat.setChecked(!on); Toast.makeText(SukkarParentsActivity.this, d != null ? d.optString("error", "שגיאה") : err, Toast.LENGTH_SHORT).show(); }
        } });
    }

    private void saveReport() {
        JSONObject o = new JSONObject();
        try { o.put("phone", phone()); o.put("enabled", rptEnabled.isChecked()); o.put("email", rptEmail.getText().toString().trim()); o.put("cc", rptCc.getText().toString().trim()); o.put("reportInsulin", rptIns.isChecked()); } catch (Exception e) {}
        rptMsg.setText("");
        call("/report-settings", o, new Result() { @Override public void done(JSONObject d, String err) {
            if (d != null && d.optBoolean("success")) {
                rptMsg.setText(!d.optBoolean("enabled") ? "נשמר. דוח חודשי כבוי" : (d.optBoolean("sentNow") ? "נשמר. דוח " + d.optString("monthLabel") + " נשלח עכשיו אל " + d.optString("email") : "נשמר. הדוח יישלח ב-1 לכל חודש אל " + d.optString("email")));
            } else rptMsg.setText(d != null ? d.optString("error", "שגיאה בשמירה") : err);
        } });
    }

    private void saveInsulin() {
        JSONObject o = new JSONObject();
        try { o.put("phone", phone()); o.put("showInsulin", insShow.isChecked()); } catch (Exception e) {}
        post("/insulin", o, new Runnable() { @Override public void run() { refreshInsulin(); } });
    }

    private void refreshInsulin() {
        insBox.removeAllViews();
        if (!insShow.isChecked()) { insNote.setText("סמנו כדי להציג מתחת לערכי הסוכר כמה בולוס הוזרק."); return; }
        insNote.setText("מוצג מעל לערכי הסוכר.");
        bg(new Runnable() { @Override public void run() {
            try {
                final JSONObject d = new JSONObject(get("/insulin?phone=" + phone()));
                ui(new Runnable() { @Override public void run() {
                    insBox.removeAllViews();
                    LinearLayout c = card(insBox, Color.parseColor("#60a5fa"));
                    text(c, "נתוני הזרקה (בולוס)", 16, TEXT);
                    if (d.has("error")) { text(c, d.optString("error"), 14, MUTED); return; }
                    text(c, d.optString("todayTotal") + " יח׳ היום (" + d.optString("todayCount") + " הזרקות)   ·   " + d.optString("last24") + " יח׳ ב-24 שעות", 15, TEXT);
                    JSONArray it = d.optJSONArray("items");
                    if (it == null || it.length() == 0) { text(c, "אין הזרקות ב-36 השעות האחרונות", 14, MUTED); return; }
                    for (int i = 0; i < it.length(); i++) {
                        JSONObject x = it.optJSONObject(i); if (x == null) continue;
                        String when = x.optString("when", ""); String[] hm = when.split(" ");
                        text(c, (hm.length > 1 ? hm[1] : when) + "   " + x.optString("insulin") + " יח׳" + (x.optDouble("carbs", 0) > 0 ? "  ·  " + x.optString("carbs") + "g" : ""), 14, TEXT);
                    }
                } });
            } catch (Exception e) {}
        } });
    }

    private void linkPhone() {
        String p = newPhone.getText().toString().replaceAll("[^0-9]", "");
        if (p.length() < 7) { linkMsg.setText("מספר לא תקין"); return; }
        JSONObject o = new JSONObject();
        try { o.put("currentPhone", phone()); o.put("newPhone", p); } catch (Exception e) {}
        call("/link-phone", o, new Result() { @Override public void done(JSONObject d, String err) {
            if (d != null && d.optBoolean("success")) { linkMsg.setText(d.optString("message", "המספר קושר")); newPhone.setText(""); bg(new Runnable() { @Override public void run() { loadLinked(); } }); }
            else linkMsg.setText(d != null ? d.optString("error", "שגיאה בקישור") : err);
        } });
    }

    private void removePhone(final String p) {
        new AlertDialog.Builder(this).setMessage("להסיר את המספר " + p + "?").setPositiveButton("הסרה", new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                JSONObject o = new JSONObject();
                try { o.put("currentPhone", phone()); o.put("targetPhone", p); } catch (Exception e) {}
                call("/remove-linked", o, new Result() { @Override public void done(JSONObject r, String err) {
                    linkMsg.setText(r != null && r.optBoolean("success") ? "המספר הוסר" : (r != null ? r.optString("error", "שגיאה בהסרה") : err));
                    bg(new Runnable() { @Override public void run() { loadLinked(); } });
                } });
            }
        }).setNegativeButton("ביטול", null).show();
    }

    private void editPhone(final String old) {
        final EditText et = new EditText(this);
        et.setInputType(InputType.TYPE_CLASS_PHONE); et.setText(old);
        new AlertDialog.Builder(this).setTitle("עריכת המספר").setView(et).setPositiveButton("שמירה", new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                final String np = et.getText().toString().replaceAll("[^0-9]", "");
                if (np.length() < 7) { linkMsg.setText("מספר לא תקין"); return; }
                JSONObject o = new JSONObject();
                try { o.put("currentPhone", phone()); o.put("oldPhone", old); o.put("newPhone", np); } catch (Exception e) {}
                call("/edit-phone", o, new Result() { @Override public void done(JSONObject r, String err) {
                    if (r != null && r.optBoolean("success")) {
                        if (old.equals(phone())) { SukkarPrefs.setPhone(SukkarParentsActivity.this, np); loadAll(); }
                        else bg(new Runnable() { @Override public void run() { loadLinked(); } });
                        linkMsg.setText("המספר עודכן");
                    } else linkMsg.setText(r != null ? r.optString("error", "שגיאה בעדכון") : err);
                } });
            }
        }).setNegativeButton("ביטול", null).show();
    }

    private void openAuth() {
        startActivityForResult(new Intent(this, SukkarAuthActivity.class), 77);
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == 78) { if (res == RESULT_OK) loadAll(); return; }
        if (req == 77) {
            if (res == RESULT_OK && phone().length() > 0) { SukkarAlertService.start(this); loadAll(); }
            else finish();
        }
    }

    /** Old phone-only dialog, kept unused. */
    private void askPhone(String error) {
        final EditText et = new EditText(this);
        et.setInputType(InputType.TYPE_CLASS_PHONE);
        et.setHint("מספר הטלפון הרשום");
        AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle("כניסה לסוכרפון")
            .setMessage(error.length() > 0 ? error : "הקלד את מספר הטלפון שאיתו נרשמת בסוכרפון")
            .setView(et).setCancelable(false);
        b.setPositiveButton("כניסה", new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                final String p = et.getText().toString().replaceAll("[^0-9]", "");
                if (p.length() < 7) { askPhone("מספר לא תקין"); return; }
                bg(new Runnable() { @Override public void run() {
                    String err = null;
                    try {
                        JSONArray a = new JSONObject(get("/devices?phone=" + p)).optJSONArray("devices");
                        if (a == null || a.length() == 0) err = "המספר לא נמצא במערכת";
                    } catch (Exception e) { err = "לא ניתן להתחבר: " + e.getMessage(); }
                    final String fe = err;
                    ui(new Runnable() { @Override public void run() {
                        if (fe != null) { askPhone(fe); return; }
                        SukkarPrefs.setPhone(SukkarParentsActivity.this, p);
                        SukkarAlertService.start(SukkarParentsActivity.this);
                        loadAll();
                    } });
                } });
            }
        });
        b.setNegativeButton("החלפת מצב", new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) { SukkarLauncherActivity.chooseAgain(SukkarParentsActivity.this); finish(); }
        });
        b.show();
    }

    private void showMenu() {
        final String[] items = {"רענן עכשיו", "החלפת מספר (התנתקות)", "החלפת מצב (הורים / חיישן)", "יציאה מהאפליקציה", SukkarTheme.light ? "מצב כהה" : "מצב בהיר"};
        new AlertDialog.Builder(this).setTitle("סוכרפון").setItems(items, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int which) {
                if (which == 0) loadAll();
                else if (which == 1) {
                    SukkarPrefs.setPhone(SukkarParentsActivity.this, "");
                    stopService(new Intent(SukkarParentsActivity.this, SukkarAlertService.class));
                    cards.removeAllViews();
                    openAuth();
                } else if (which == 2) {
                    stopService(new Intent(SukkarParentsActivity.this, SukkarAlertService.class));
                    SukkarLauncherActivity.chooseAgain(SukkarParentsActivity.this);
                    finish();
                } else if (which == 4) {
                    SukkarTheme.toggle(SukkarParentsActivity.this); recreate();
                } else {
                    stopService(new Intent(SukkarParentsActivity.this, SukkarAlertService.class));
                    finishAffinity();
                }
            }
        }).show();
    }

    // ---------- network ----------
    private String get(String path) throws Exception {
        try { return req(SukkarPrefs.BASE, path, null); } catch (Exception first) { return req(SukkarPrefs.ALT, path, null); }
    }

    private String postJson(String path, JSONObject body) throws Exception {
        String s = body.toString();
        try { return req(SukkarPrefs.BASE, path, s); } catch (Exception first) { return req(SukkarPrefs.ALT, path, s); }
    }

    private String req(String base, String path, String body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(base + path).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(25000);
        c.setRequestProperty("User-Agent", "SukkarphoneApp/1.0");
        if (body != null) {
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            OutputStream os = c.getOutputStream();
            os.write(body.getBytes("UTF-8"));
            os.close();
        }
        try {
            InputStream in = c.getResponseCode() >= 400 ? c.getErrorStream() : c.getInputStream();
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while (in != null && (n = in.read(buf)) > 0) o.write(buf, 0, n);
            return o.toString("UTF-8");
        } finally { c.disconnect(); }
    }
}
