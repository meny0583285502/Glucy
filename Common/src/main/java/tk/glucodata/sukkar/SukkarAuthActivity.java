package tk.glucodata.sukkar;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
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

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.LinkedHashMap;
import java.util.Map;

/** Sukkarphone parents mode: native sign-in (name + phone) and sign-up for every account type, no browser involved. */
public class SukkarAuthActivity extends Activity {
    private static final int BG = Color.parseColor("#1e1e2e"), CARD = Color.parseColor("#2a2a3e"),
        MUTED = Color.parseColor("#9090a8"), ACCENT = Color.parseColor("#4ade80"), OFF = Color.parseColor("#4a4a6a");
    private final Handler h = new Handler(Looper.getMainLooper());
    private LinearLayout form;
    private TextView msg;
    private Button tabLogin, tabJoin;
    private boolean joinMode = false;
    private String source = "libre";
    private String mtRole = "patient";
    private final Map<String, EditText> f = new LinkedHashMap<String, EditText>();
    private CheckBox phoneAlert, report, insulin;

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        sv.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(48), dp(18), dp(32));
        sv.addView(root);

        TextView title = new TextView(this);
        title.setText("סוכרפון");
        title.setTextColor(ACCENT); title.setTextSize(34); title.setGravity(Gravity.CENTER);
        root.addView(title);
        TextView sub = new TextView(this);
        sub.setText("מעקב אחרי ערכי סוכר מרחוק");
        sub.setTextColor(MUTED); sub.setTextSize(16); sub.setGravity(Gravity.CENTER);
        sub.setPadding(0, dp(2), 0, dp(18));
        root.addView(sub);

        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabLogin = chip(tabs, "כניסה", new View.OnClickListener() { @Override public void onClick(View v) { joinMode = false; build(); } });
        tabJoin = chip(tabs, "הרשמה", new View.OnClickListener() { @Override public void onClick(View v) { joinMode = true; build(); } });
        root.addView(tabs);

        form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable g = new GradientDrawable();
        g.setColor(CARD); g.setCornerRadius(dp(16));
        form.setBackground(g);
        form.setPadding(dp(16), dp(14), dp(16), dp(16));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(12), 0, 0);
        root.addView(form, lp);

        msg = new TextView(this);
        msg.setTextColor(Color.parseColor("#fbbf24")); msg.setTextSize(15);
        msg.setPadding(0, dp(12), 0, 0);
        root.addView(msg);

        Button mode = new Button(this);
        mode.setText("החלפת מצב (הורים / חיישן)");
        mode.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { SukkarLauncherActivity.chooseAgain(SukkarAuthActivity.this); setResult(RESULT_CANCELED); finish(); } });
        root.addView(mode);

        setContentView(sv);
        build();
    }

    private Button chip(LinearLayout p, String t, View.OnClickListener l) {
        Button c = new Button(this);
        c.setText(t); c.setTextColor(Color.WHITE); c.setOnClickListener(l);
        p.addView(c, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return c;
    }

    private void paint(Button b, boolean on) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(on ? ACCENT : OFF); g.setCornerRadius(dp(8));
        b.setBackground(g);
        b.setTextColor(on ? BG : Color.WHITE);
        b.setAllCaps(false);
    }

    private EditText field(String key, String label, int type) {
        TextView t = new TextView(this);
        t.setText(label); t.setTextColor(MUTED); t.setTextSize(14);
        t.setPadding(0, dp(8), 0, 0);
        form.addView(t);
        EditText e = new EditText(this);
        e.setInputType(type); e.setTextColor(Color.WHITE); e.setSingleLine(true);
        e.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        if ((type & InputType.TYPE_CLASS_TEXT) != 0 && (type & InputType.TYPE_TEXT_VARIATION_PERSON_NAME) != 0) e.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        form.addView(e);
        f.put(key, e);
        return e;
    }

    private CheckBox box(String label, boolean on) {
        CheckBox c = new CheckBox(this);
        c.setText(label); c.setTextColor(Color.parseColor("#e2e8f0")); c.setChecked(on);
        form.addView(c);
        return c;
    }

    private void build() {
        paint(tabLogin, !joinMode); paint(tabJoin, joinMode);
        form.removeAllViews(); f.clear(); msg.setText("");
        final int NAME = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PERSON_NAME;
        final int TEXT = InputType.TYPE_CLASS_TEXT, EMAIL = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS;
        final int PASS = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, PHONE = InputType.TYPE_CLASS_PHONE;
        if (!joinMode) {
            field("name", "שם מלא (כפי שנרשמת)", NAME);
            field("phone", "מספר טלפון", PHONE);
            action("כניסה", new View.OnClickListener() { @Override public void onClick(View v) { login(); } });
            return;
        }
        TextView t = new TextView(this);
        t.setText("איזה חשבון רוצים לחבר?"); t.setTextColor(Color.WHITE); t.setTextSize(17);
        form.addView(t);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        final String[][] kinds = {{"libre", "ליברה (LibreLinkUp)"}, {"dexcom", "דקסקום (Dexcom)"}, {"nightscout", "נייטסקאוט (Nightscout)"}, {"xdrip", "xDrip+"}, {"medtronic", "מדטרוניק 780G (בהרצה)"}};
        for (final String[] k : kinds) {
            Button c = new Button(this);
            c.setText(k[1]); c.setTextColor(Color.WHITE);
            paint(c, source.equals(k[0]));
            c.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { source = k[0]; build(); } });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, dp(4), 0, 0);
            row.addView(c, lp);
        }
        form.addView(row);
        field("name", "שם מלא", NAME);
        field("label", "שם האדם שעוקבים אחריו (יוקרא בטלפון, לא חובה)", NAME).setHint("לדוגמה: מיכל");
        if (source.equals("libre")) {
            field("email", "מייל של חשבון LibreLinkUp", EMAIL);
            field("password", "סיסמה", PASS);
            hint("חשבון חדש: ליברה דורשת סיסמה של לפחות 12 תווים, עם אותיות וספרות, בלי רצף של 4 תווים (כמו 1234), ובלי שם פרטי, שם משפחה, חלק מהמייל או המילים libre / freestyle / linkup. מי שכבר יש לו חשבון: הסיסמה הקיימת שלו.");
            field("dob", "תאריך לידה (נדרש רק אם החשבון עדיין לא רשום ב-LibreView), שנה-חודש-יום", TEXT);
        } else if (source.equals("dexcom")) {
            field("dxUser", "שם משתמש של Dexcom", TEXT);
            field("dxPass", "סיסמה של Dexcom", PASS);
            field("dxEmail", "מייל ליצירת קשר", EMAIL);
        } else if (source.equals("nightscout")) {
            field("nsUrl", "כתובת אתר הנייטסקאוט", TEXT).setHint("https://nightscout-yourname.onrender.com");
            field("nsSecret", "קוד גישה לקריאה בלבד (Access Token)", TEXT);
            field("nsEmail", "מייל ליצירת קשר", EMAIL);
        } else if (source.equals("xdrip")) {
            field("xdEmail", "מייל ליצירת קשר", EMAIL);
        } else {
            LinearLayout r = new LinearLayout(this);
            final Button p = new Button(this), c = new Button(this);
            p.setText("מטופל"); c.setText("שותף טיפול");
            p.setTextColor(Color.WHITE); c.setTextColor(Color.WHITE);
            paint(p, mtRole.equals("patient")); paint(c, mtRole.equals("carepartner"));
            p.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { mtRole = "patient"; build(); } });
            c.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { mtRole = "carepartner"; build(); } });
            r.addView(p, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            r.addView(c, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            form.addView(r);
            field("mtUser", "שם משתמש של CareLink", TEXT);
            field("mtPass", "סיסמה של CareLink", PASS);
            if (mtRole.equals("carepartner")) field("mtPatient", "שם המשתמש של המטופל", TEXT);
            field("mtEmail", "מייל ליצירת קשר", EMAIL);
        }
        field("phone", "מספר טלפון (איתו תשמעו את הערכים ותיכנסו)", PHONE);
        phoneAlert = box("אני מאשר/ת קבלת התראה טלפונית אוטומטית (צינתוק) למספר שהזנתי, אם הערך יעלה מעל 250 או ירד מתחת ל-60 (אפשר לשנות את הגבולות בדשבורד)", false);
        report = box("אני מאשר/ת קבלת דוח חודשי למייל (נשלח ב-1 לכל חודש על החודש הקודם). נדרשת כתובת מייל.", false);
        if (source.equals("nightscout")) insulin = box("הצג נתוני הזרקה (בולוס)", false);
        action("הרשמה", new View.OnClickListener() { @Override public void onClick(View v) { join(); } });
        if (source.equals("libre")) hint("אם החשבון כבר אישר את הזמנת המעקב דרך אפליקציית LibreLinkUp, ההרשמה תתחבר מיד. אם החשבון עוד לא קיים ב-LibreView, המערכת תרשום אותו אוטומטית ותשלח מייל אימות, וברגע שתאשרו אותו בתיבת הדואר החיבור יושלם לבד (בלי ללחוץ שוב על הרשמה).");
        final String gpath = source.equals("libre") ? "/guide" : source + "-guide";
        Button gb = new Button(this);
        gb.setText("מדריך התחברות (נפתח בדפדפן)");
        gb.setAllCaps(false); gb.setTextColor(Color.WHITE);
        paint(gb, false);
        final String gu = gpath.startsWith("/") ? gpath : "/" + gpath;
        gb.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) {
            try { startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(SukkarPrefs.BASE + gu))); } catch (Exception e) { msg.setText("לא נמצא דפדפן במכשיר"); }
        } });
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        glp.setMargins(0, dp(10), 0, 0);
        form.addView(gb, glp);
    }

    private void hint(String t) {
        TextView tv = new TextView(this);
        tv.setText(t); tv.setTextColor(MUTED); tv.setTextSize(12);
        tv.setPadding(0, dp(4), 0, dp(4));
        form.addView(tv);
    }

    private void action(String t, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(t); b.setTextColor(Color.WHITE); b.setTextSize(18);
        paint(b, true);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(14), 0, 0);
        form.addView(b, lp);
    }

    private String v(String k) { EditText e = f.get(k); return e == null ? "" : e.getText().toString().trim(); }

    private void login() {
        final String name = v("name"), phone = v("phone").replaceAll("[^0-9]", "");
        if (name.length() == 0 || phone.length() < 9) { msg.setText("נא למלא שם ומספר טלפון תקינים"); return; }
        msg.setText("מתחבר...");
        JSONObject o = new JSONObject();
        try { o.put("name", name); o.put("phone", phone); } catch (Exception e) {}
        send("/login", o, new Result() { @Override public void done(JSONObject d, String err) {
            if (d != null && d.optBoolean("success")) enter(d.optString("phone", phone));
            else msg.setText(d != null ? d.optString("error", "הכניסה נכשלה") : err);
        } });
    }

    private void join() {
        JSONObject o = new JSONObject();
        try {
            o.put("source", source);
            for (Map.Entry<String, EditText> e : f.entrySet()) o.put(e.getKey(), e.getValue().getText().toString().trim());
            if (source.equals("libre")) { o.put("dateOfBirth", v("dob")); }
            if (source.equals("medtronic")) o.put("mtRole", mtRole);
            o.put("phoneAlertEnabled", phoneAlert.isChecked());
            o.put("reportEnabled", report.isChecked());
            if (insulin != null) o.put("insulin", insulin.isChecked());
        } catch (Exception e) {}
        final String phone = v("phone").replaceAll("[^0-9]", "");
        msg.setText("נרשם, זה יכול לקחת כמה שניות...");
        send("/join", o, new Result() { @Override public void done(JSONObject d, String err) {
            if (d == null || !d.optBoolean("success")) { msg.setText(d != null ? d.optString("error", "ההרשמה נכשלה") : err); return; }
            msg.setText("");
            String text = d.optString("message", "");
            if (d.has("uploadUrl")) text = "כתובת ההעלאה שלך ל-xDrip+ (העתק אותה להגדרות Nightscout ב-xDrip+):\n\n" + d.optString("uploadUrl");
            else if (text.length() == 0) text = "ההרשמה הושלמה.";
            final String p = d.optString("phone", phone);
            new AlertDialog.Builder(SukkarAuthActivity.this).setTitle("סוכרפון").setMessage(text).setCancelable(false)
                .setPositiveButton("המשך", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface x, int w) { enter(p); } }).show();
        } });
    }

    private void enter(String phone) {
        SukkarPrefs.setPhone(this, phone);
        setResult(RESULT_OK);
        finish();
    }

    private interface Result { void done(JSONObject d, String err); }

    private void send(final String path, final JSONObject body, final Result r) {
        new Thread(new Runnable() { @Override public void run() {
            JSONObject d = null; String err = null;
            try { d = new JSONObject(post(path, body.toString())); } catch (Exception e) { err = "לא ניתן להתחבר לשרת: " + e.getMessage(); }
            final JSONObject fd = d; final String fe = err;
            h.post(new Runnable() { @Override public void run() { r.done(fd, fe); } });
        } }).start();
    }

    private String post(String path, String body) throws Exception {
        try { return req(SukkarPrefs.BASE, path, body); } catch (Exception first) { return req(SukkarPrefs.ALT, path, body); }
    }

    private String req(String base, String path, String body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(base + path).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(60000);
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json");
        c.setRequestProperty("User-Agent", "SukkarphoneApp/1.0");
        OutputStream os = c.getOutputStream();
        os.write(body.getBytes("UTF-8"));
        os.close();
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
