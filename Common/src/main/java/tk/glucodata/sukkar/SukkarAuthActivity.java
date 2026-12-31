package tk.glucodata.sukkar;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Sukkarphone parents mode, entry: sign-in (name + phone, with quick login), the matching questionnaire,
 * sign-up for every account type with the site's labels and notes, adding another person to a number,
 * guides, contact form. Native, no WebView.
 */
public class SukkarAuthActivity extends Activity {
    private int BG, CARD, MUTED, TEXT, LINE, ACCENT, BTN2, ON;
    private final Handler h = new Handler(Looper.getMainLooper());
    private LinearLayout form;
    private TextView msg;
    private Button tabLogin, tabJoin;
    private boolean joinMode = false, formShown = false, addMode = false;
    private String source = "libre";
    private String mtRole = "patient";
    private final Map<String, EditText> f = new LinkedHashMap<String, EditText>();
    private CheckBox phoneAlert, report, insulin;
    // questionnaire state
    private int wizStep = 0;
    private final Map<String, String> wizA = new LinkedHashMap<String, String>();

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        SukkarTheme.load(this);
        BG = SukkarTheme.BG; CARD = SukkarTheme.CARD; MUTED = SukkarTheme.MUTED; TEXT = SukkarTheme.TEXT; LINE = SukkarTheme.LINE;
        ACCENT = SukkarTheme.ACCENT; BTN2 = SukkarTheme.BTN2; ON = SukkarTheme.ON;
        addMode = getIntent().getBooleanExtra("add", false);
        if (addMode) { joinMode = true; formShown = true; }
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        sv.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(40), dp(18), dp(32));
        sv.addView(root);

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        title.setText("סוכרפון");
        title.setTextColor(ACCENT); title.setTextSize(30); title.setTypeface(null, Typeface.BOLD);
        top.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button theme = new Button(this);
        theme.setText(SukkarTheme.light ? "מצב כהה" : "מצב בהיר");
        theme.setAllCaps(false); theme.setTextColor(TEXT); paint(theme, false);
        theme.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { SukkarTheme.toggle(SukkarAuthActivity.this); recreate(); } });
        top.addView(theme);
        root.addView(top);
        TextView sub = new TextView(this);
        sub.setText(addMode ? "הוספת אדם או מכשיר נוסף למספר שלך" : "מעקב אחרי ערכי סוכר מרחוק");
        sub.setTextColor(MUTED); sub.setTextSize(15);
        sub.setPadding(0, dp(2), 0, dp(10));
        root.addView(sub);

        if (!addMode) {
            LinearLayout tabs = new LinearLayout(this);
            tabs.setOrientation(LinearLayout.HORIZONTAL);
            tabJoin = chip(tabs, "הרשמה", new View.OnClickListener() { @Override public void onClick(View v) { joinMode = true; build(); } });
            tabLogin = chip(tabs, "התחברות מהירה", new View.OnClickListener() { @Override public void onClick(View v) { joinMode = false; build(); } });
            root.addView(tabs);
        }

        form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable g = new GradientDrawable();
        g.setColor(CARD); g.setCornerRadius(dp(14));
        form.setBackground(g);
        form.setPadding(dp(16), dp(14), dp(16), dp(16));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(12), 0, 0);
        root.addView(form, lp);

        msg = new TextView(this);
        msg.setTextColor(Color.parseColor("#d97706")); msg.setTextSize(15);
        msg.setPadding(0, dp(12), 0, 0);
        root.addView(msg);

        Button contact = new Button(this);
        contact.setText("יצירת קשר ופניות"); contact.setAllCaps(false); contact.setTextColor(TEXT); paint(contact, false);
        contact.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { SukkarContact.show(SukkarAuthActivity.this); } });
        root.addView(contact, margin(14));
        Button apps = new Button(this);
        apps.setText("תוכנות ואפליקציות להורדה (נפתח בדפדפן)"); apps.setAllCaps(false); apps.setTextColor(TEXT); paint(apps, false);
        apps.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { browse("/#apps"); } });
        root.addView(apps, margin(8));
        if (!addMode) {
            Button mode = new Button(this);
            mode.setText("החלפת מצב (הורים / חיישן)"); mode.setAllCaps(false); mode.setTextColor(TEXT); paint(mode, false);
            mode.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { SukkarLauncherActivity.chooseAgain(SukkarAuthActivity.this); setResult(RESULT_CANCELED); finish(); } });
            root.addView(mode, margin(8));
        }
        TextView foot = new TextView(this);
        foot.setText("סוכרפון: ניתן לשמוע את ערכי הסוכר גם דרך המערכת הטלפונית.");
        foot.setTextColor(MUTED); foot.setTextSize(12); foot.setPadding(0, dp(14), 0, 0);
        root.addView(foot);

        setContentView(sv);
        if (!addMode && SukkarPrefs.str(this, "ql_name").length() > 0) joinMode = false;
        else if (!addMode) joinMode = true;
        build();
    }

    private LinearLayout.LayoutParams margin(int top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(top), 0, 0);
        return lp;
    }

    private void browse(String path) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(SukkarPrefs.BASE + path))); } catch (Exception e) { msg.setText("לא נמצא דפדפן במכשיר"); }
    }

    private Button chip(LinearLayout p, String t, View.OnClickListener l) {
        Button c = new Button(this);
        c.setText(t); c.setAllCaps(false); c.setOnClickListener(l);
        p.addView(c, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return c;
    }

    private void paint(Button b, boolean on) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(on ? ACCENT : BTN2); g.setCornerRadius(dp(8));
        b.setBackground(g);
        b.setTextColor(on ? ON : TEXT);
        b.setAllCaps(false);
    }

    private TextView label(String t) {
        TextView tv = new TextView(this);
        tv.setText(t); tv.setTextColor(MUTED); tv.setTextSize(14);
        tv.setPadding(0, dp(10), 0, dp(2));
        form.addView(tv);
        return tv;
    }

    private EditText field(String key, String label, int type, String hint) {
        label(label);
        EditText e = new EditText(this);
        e.setInputType(type); e.setTextColor(TEXT); e.setHintTextColor(MUTED); e.setSingleLine(true);
        if (hint != null) e.setHint(hint);
        e.setPadding(dp(11), dp(9), dp(11), dp(9));
        GradientDrawable g = new GradientDrawable();
        g.setColor(BG); g.setCornerRadius(dp(8)); g.setStroke(dp(1), LINE);
        e.setBackground(g);
        form.addView(e, margin(2));
        f.put(key, e);
        return e;
    }

    private CheckBox box(String text, boolean on) {
        CheckBox c = new CheckBox(this);
        c.setText(text); c.setTextColor(TEXT); c.setChecked(on);
        form.addView(c, margin(8));
        return c;
    }

    private void note(String t) {
        TextView tv = new TextView(this);
        tv.setText(t); tv.setTextColor(MUTED); tv.setTextSize(13);
        tv.setPadding(0, dp(8), 0, dp(2));
        form.addView(tv);
    }

    private Button action(String t, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(t); b.setTextSize(17); b.setTypeface(null, Typeface.BOLD);
        paint(b, true);
        b.setOnClickListener(l);
        form.addView(b, margin(16));
        return b;
    }

    private Button secondary(String t, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(t); paint(b, false);
        b.setOnClickListener(l);
        form.addView(b, margin(8));
        return b;
    }

    // ---------- screens ----------
    private void build() {
        if (tabJoin != null) { paint(tabJoin, joinMode); paint(tabLogin, !joinMode); }
        form.removeAllViews(); f.clear(); msg.setText("");
        if (!joinMode) { buildLogin(); return; }
        if (!formShown) { buildWizard(); return; }
        buildJoin();
    }

    private void buildLogin() {
        String qn = SukkarPrefs.str(this, "ql_name"), qp = SukkarPrefs.str(this, "ql_phone");
        if (qn.length() > 0 && qp.length() > 0) {
            TextView t = new TextView(this);
            t.setText("שלום " + qn + ", אפשר להיכנס ישר לדשבורד:");
            t.setTextColor(TEXT); t.setTextSize(16);
            form.addView(t);
            action("כניסה מהירה", new View.OnClickListener() { @Override public void onClick(View v) { quickLogin(); } });
            secondary("זה לא אני", new View.OnClickListener() { @Override public void onClick(View v) {
                SukkarPrefs.putStr(SukkarAuthActivity.this, "ql_name", ""); SukkarPrefs.putStr(SukkarAuthActivity.this, "ql_phone", ""); build(); } });
            return;
        }
        field("name", "שם מלא", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PERSON_NAME, "שם");
        field("phone", "מספר טלפון", InputType.TYPE_CLASS_PHONE, "0501234567");
        action("כניסה", new View.OnClickListener() { @Override public void onClick(View v) { login(); } });
    }

    // questionnaire (same questions and recommendations as the site)
    private String[][] wizOptions(int step) {
        String co = wizA.get("co");
        List<String> keys = new ArrayList<String>();
        keys.add("co");
        if (co != null && !co.equals("medtronic")) {
            keys.add("dev");
            if (!"omnipod".equals(wizA.get("dev"))) keys.add("app");
            String app = wizA.get("app");
            if (!"omnipod".equals(wizA.get("dev")) && (app == null || app.equals("xdrip") || app.equals("aaps"))) keys.add("ns");
        }
        if (step >= keys.size()) return null;
        String k = keys.get(step);
        if (k.equals("co")) return new String[][]{{"q", "נתחיל: עם איזו חברה אתם רואים את מספר הסוכר?"}, {"libre", "ליברה", "FreeStyle Libre"}, {"dexcom", "דקסקום", "Dexcom G6 או G7"}, {"medtronic", "מדטרוניק", "780G (בהרצה)"}, {"k", "co"}, {"n", String.valueOf(co != null ? keys.size() : 4)}};
        if (k.equals("dev")) return new String[][]{{"q", "באיזה מכשיר אתם צופים בערכים?"}, {"omnipod", "אומניפוד 5", "משאבה עם אפליקציית Omnipod 5"}, {"jelly", "ג'לי סטאר", "מכשיר אנדרואיד קטן"}, {"other", "אחר או לא יודע", ""}, {"k", "dev"}, {"n", String.valueOf(keys.size())}};
        if (k.equals("app")) {
            boolean dx = "dexcom".equals(co);
            return new String[][]{{"q", "איפה האפליקציה מותקנת, ואיזו אפליקציה מקבלת את הנתונים?"}, dx ? new String[]{"g7", "אפליקציית Dexcom (G7 או G6)", ""} : new String[]{"librelink", "אפליקציית ליברה (LibreLink)", ""},
                {"xdrip", "xDrip+", "אפליקציה באנדרואיד"}, {"aaps", "AAPS", "מערכת לולאה סגורה באנדרואיד"}, {"unknown", "לא יודע", ""}, {"k", "app"}, {"n", String.valueOf(keys.size())}};
        }
        return new String[][]{{"q", "יש לכם חשבון נייטסקאוט?"}, {"yes", "כן, יש לנו אתר נייטסקאוט", ""}, {"no", "לא", ""}, {"k", "ns"}, {"n", String.valueOf(keys.size())}};
    }

    private void buildWizard() {
        final String[][] o = wizOptions(wizStep);
        if (o == null) { buildWizResult(); return; }
        TextView st = new TextView(this);
        st.setText("שאלה " + (wizStep + 1) + " מתוך " + o[o.length - 1][1]);
        st.setTextColor(MUTED); st.setTextSize(13);
        form.addView(st);
        TextView q = new TextView(this);
        q.setText(o[0][1]); q.setTextColor(TEXT); q.setTextSize(19); q.setTypeface(null, Typeface.BOLD);
        q.setPadding(0, dp(4), 0, dp(8));
        form.addView(q);
        final String key = o[o.length - 2][1];
        for (int i = 1; i < o.length - 2; i++) {
            final String val = o[i][0];
            Button b = new Button(this);
            b.setText(o[i][1] + (o[i][2].length() > 0 ? "\n" + o[i][2] : ""));
            paint(b, false);
            b.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { wizA.put(key, val); wizStep++; build(); } });
            form.addView(b, margin(8));
        }
        if (wizStep > 0) secondary("חזרה", new View.OnClickListener() { @Override public void onClick(View v) { wizStep--; build(); } });
        secondary("אני יודע מה אני צריך: בחירה ידנית", new View.OnClickListener() { @Override public void onClick(View v) { formShown = true; build(); } });
    }

    private void buildWizResult() {
        TextView q = new TextView(this);
        q.setText("ההתאמות בשבילכם"); q.setTextColor(TEXT); q.setTextSize(19); q.setTypeface(null, Typeface.BOLD);
        form.addView(q);
        String co = wizA.get("co"), dev = wizA.get("dev"), app = "omnipod".equals(dev) ? null : wizA.get("app");
        boolean omni = "omnipod".equals(dev);
        boolean xa = "xdrip".equals(app) || "aaps".equals(app);
        boolean hasNs = "yes".equals(wizA.get("ns")) && !omni && xa;
        List<Object[]> recs = new ArrayList<Object[]>();
        if ("medtronic".equals(co)) {
            recs.add(new Object[]{9, "medtronic", "מדטרוניק 780G (בהרצה)", "הפרטים נשמרים, והצגת הערכים עדיין בהרצה. נעדכן כשהחיבור יופעל."});
        } else {
            if ("libre".equals(co)) recs.add(new Object[]{3 + ("librelink".equals(app) ? 3 : 0) + ("unknown".equals(app) ? 2 : 0) + (omni ? 1 : 0) - (xa ? 2 : 0), "libre", "ליברה: חשבון LibreLinkUp",
                omni ? "דרך חשבון הליברה המקושר ל-Omnipod: מזמינים אותנו כאיש קשר, ואין צורך להתקין שום דבר. יש מדריך צעד אחר צעד." : "ההתחברות הרגילה: מזמינים אותנו כאיש קשר באפליקציית ליברה, ואין צורך להתקין שום דבר. יש מדריך מלא."});
            else recs.add(new Object[]{3 + ("g7".equals(app) ? 3 : 0) + (omni ? 2 : 0) + ("unknown".equals(app) ? 1 : 0) - (xa ? 1 : 0), "dexcom", "Dexcom: חשבון בעל החיישן",
                omni ? "אפליקציית Dexcom פועלת לצד Omnipod 5. מפעילים בה שיתוף (Share) ומזינים כאן את שם המשתמש והסיסמה של Dexcom." : "מפעילים שיתוף (Share) באפליקציית Dexcom ומזינים כאן את שם המשתמש והסיסמה של Dexcom. עובד גם עם Omnipod 5."});
            int xs = ("xdrip".equals(app) ? 5 : 0) + ("jelly".equals(dev) ? 1 : 0) + ("aaps".equals(app) ? 1 : 0);
            if (xs > 0) recs.add(new Object[]{xs, "xdrip", "xDrip+ (העלאה אלינו)", "מדביקים באפליקציית xDrip+ כתובת אישית אחת, בלי סיסמאות. מתאים כשהנתונים כבר נכנסים ל-xDrip+ בטלפון אנדרואיד."});
            int ns = (hasNs ? 4 : 0) + ("aaps".equals(app) ? 3 : 0);
            if (ns > 0) recs.add(new Object[]{ns, "nightscout", "נייטסקאוט", hasNs ? "יש לכם אתר: מזינים את הכתובת וקוד גישה לקריאה בלבד (לא סיסמת אדמין)." : "AAPS מעלה נתונים לנייטסקאוט. אם אין לכם עדיין אתר, יש כאן מדריך הקמה צעד אחר צעד."});
        }
        java.util.Collections.sort(recs, new java.util.Comparator<Object[]>() { @Override public int compare(Object[] a, Object[] b) { return (Integer) b[0] - (Integer) a[0]; } });
        for (int i = 0; i < recs.size(); i++) {
            final Object[] r = recs.get(i);
            LinearLayout c = new LinearLayout(this);
            c.setOrientation(LinearLayout.VERTICAL);
            GradientDrawable g = new GradientDrawable();
            g.setColor(BG); g.setCornerRadius(dp(12)); g.setStroke(dp(2), i == 0 ? ACCENT : LINE);
            c.setBackground(g);
            c.setPadding(dp(12), dp(10), dp(12), dp(12));
            if (i == 0) { TextView tag = new TextView(this); tag.setText("הכי מתאים"); tag.setTextColor(ACCENT); tag.setTextSize(12); tag.setTypeface(null, Typeface.BOLD); c.addView(tag); }
            TextView t = new TextView(this); t.setText((String) r[2]); t.setTextColor(TEXT); t.setTextSize(17); t.setTypeface(null, Typeface.BOLD); c.addView(t);
            TextView w = new TextView(this); w.setText((String) r[3]); w.setTextColor(MUTED); w.setTextSize(14); w.setPadding(0, dp(4), 0, dp(8)); c.addView(w);
            Button go = new Button(this); go.setText("המשך להרשמה"); paint(go, true);
            go.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { source = (String) r[1]; formShown = true; build(); } });
            c.addView(go);
            form.addView(c, margin(10));
        }
        if ("dexcom".equals(co)) note("דקסקום G7: אם החיבור לא עובד לכם, ננסה אופציה אחרת יחד. פנו אלינו דרך \"יצירת קשר\" שבתחתית הדף.");
        secondary("חזרה לשאלות", new View.OnClickListener() { @Override public void onClick(View v) { wizStep = Math.max(0, wizStep - 1); build(); } });
        secondary("בחירה ידנית", new View.OnClickListener() { @Override public void onClick(View v) { formShown = true; build(); } });
    }

    private void buildJoin() {
        final int NAME = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PERSON_NAME;
        final int TEXTT = InputType.TYPE_CLASS_TEXT, EMAIL = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS;
        final int PASS = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, PHONE = InputType.TYPE_CLASS_PHONE;
        if (!addMode) secondary("→ חזרה לשאלון ההתאמה", new View.OnClickListener() { @Override public void onClick(View v) { formShown = false; wizStep = 0; wizA.clear(); build(); } });
        final String[][] kinds = {{"libre", "ליברה", "LibreLinkUp"}, {"dexcom", "Dexcom", "גם עם Omnipod 5"}, {"nightscout", "נייטסקאוט", "דקסקום G7"}, {"medtronic", "מדטרוניק", "780G (בהרצה)"}, {"xdrip", "xDrip+", "קבלת נתונים"}};
        for (final String[] k : kinds) {
            Button c = new Button(this);
            c.setText(k[1] + "  ·  " + k[2]);
            paint(c, source.equals(k[0]));
            c.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { source = k[0]; build(); } });
            form.addView(c, margin(4));
        }
        final String gu = source.equals("libre") ? "/guide" : "/" + source + "-guide";
        String gt = source.equals("libre") ? "הוראות התחברות - לחצו כאן למדריך המלא" : source.equals("dexcom") ? "מדריך: חיבור Dexcom (מה להפעיל באפליקציה ומה להזין)"
            : source.equals("xdrip") ? "מדריך: איך מחברים xDrip+ (מה להגדיר באפליקציה)" : source.equals("medtronic") ? "מדריך מלא: איך מחברים מדטרוניק 780G (מה להוריד ומה להזין)" : "מדריך הקמת אתר נייטסקאוט";
        secondary(gt + " (נפתח בדפדפן)", new View.OnClickListener() { @Override public void onClick(View v) { browse(gu); } });
        if (addMode) note("כדי להוסיף אדם נוסף לאותו מספר: הזינו בשדה שם מלא את השם שבו נרשמתם בפעם הראשונה, וכתבו את שם האדם החדש בשדה למטה.");

        field("name", "שם מלא", NAME, "שם");
        field("label", addMode ? "שם האדם החדש (יוקרא בטלפון, חובה)" : "שם האדם שעוקבים אחריו (יוקרא בטלפון, לא חובה)", NAME, "לדוגמה: מיכל");
        if (source.equals("libre")) {
            field("email", "מייל של חשבון ה-follower (LibreLinkUp)", EMAIL, "you@example.com");
            field("password", "סיסמה", PASS, "סיסמה");
            note("חשבון חדש: ליברה דורשת סיסמה של לפחות 12 תווים, עם אותיות וספרות, בלי רצף של 4 תווים (כמו 1234), ובלי שם פרטי, שם משפחה, חלק מהמייל או המילים libre / freestyle / linkup. מי שכבר יש לו חשבון: הסיסמה הקיימת שלו.");
            field("dob", "תאריך לידה (נדרש רק אם החשבון עדיין לא רשום ב-LibreView), שנה-חודש-יום", TEXTT, "1990-01-31");
        } else if (source.equals("dexcom")) {
            field("dxUser", "שם משתמש של Dexcom (או מייל, או טלפון עם + וקידומת)", TEXTT, "username או you@example.com");
            field("dxPass", "סיסמה של Dexcom", PASS, "סיסמה");
            field("dxEmail", "מייל (חובה - לעדכונים ויצירת קשר)", EMAIL, "you@example.com");
        } else if (source.equals("nightscout")) {
            field("nsUrl", "כתובת אתר הנייטסקאוט שלכם", TEXTT, "https://nightscout-yourname.onrender.com");
            field("nsSecret", "קוד גישה לקריאה בלבד (Access Token)", TEXTT, "readonly-1234abcd5678efgh");
            field("nsEmail", "מייל (חובה - לעדכונים ויצירת קשר)", EMAIL, "you@example.com");
            insulin = box("הצג נתוני הזרקה (בולוס) בדשבורד ובדוח המייל", true);
        } else if (source.equals("xdrip")) {
            field("xdEmail", "מייל (חובה - לעדכונים ויצירת קשר)", EMAIL, "you@example.com");
            insulin = box("הצג נתוני הזרקה (בולוס) בדשבורד ובדוח המייל (דורש להשאיר מסומן Upload treatments בהגדרות xDrip+)", true);
        } else {
            field("mtUser", "שם משתמש ב-CareLink (של המטופל)", TEXTT, "username");
            field("mtPass", "סיסמה של CareLink", PASS, "סיסמה");
            label("אני נכנס/ת כ-");
            LinearLayout r = new LinearLayout(this);
            final Button p = new Button(this), c = new Button(this);
            p.setText("מטופל"); c.setText("שותף טיפול");
            paint(p, mtRole.equals("patient")); paint(c, mtRole.equals("carepartner"));
            p.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { mtRole = "patient"; build(); } });
            c.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { mtRole = "carepartner"; build(); } });
            r.addView(p, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            r.addView(c, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            form.addView(r);
            if (mtRole.equals("carepartner")) field("mtPatient", "שם המשתמש של המטופל", TEXTT, "patient username");
            field("mtEmail", "מייל (חובה - לעדכונים ויצירת קשר)", EMAIL, "you@example.com");
        }
        EditText ph = field("phone", "מספר טלפון", PHONE, "0501234567");
        if (addMode) ph.setText(SukkarPrefs.phone(this));
        phoneAlert = box("אני מאשר/ת קבלת התראה טלפונית אוטומטית (צינתוק) למספר שהזנתי, אם הערך יעלה מעל 250 או ירד מתחת ל-60 (אפשר לשנות את הגבולות בדשבורד)", false);
        report = box("אני מאשר/ת קבלת דוח ממוצע סוכר חודשי למייל (נשלח ב-1 לכל חודש על החודש הקודם). נדרשת כתובת מייל.", false);
        action(addMode ? "הוספת מכשיר נוסף" : "הרשמה", new View.OnClickListener() { @Override public void onClick(View v) { join(); } });
        if (source.equals("dexcom")) note("הסיסמה של Dexcom נשמרת אצלנו רק כדי למשוך את הערכים, והיא של בעל החיישן (לא של עוקב). מומלץ סיסמה שלא משתמשים בה בשירותים אחרים. אם הסיסמה שגויה כמה פעמים, Dexcom נועל את החשבון לכמה דקות.");
        else if (source.equals("medtronic")) note("החיבור למדטרוניק 780G נמצא בהרצה: הפרטים נשמרים, אבל הצגת הערכים עדיין לא פעילה, ונעדכן כשהיא תופעל. בהרשמה לא נבדקים הפרטים מול CareLink. שם המשתמש והסיסמה הם של חשבון CareLink של המטופל (ראו המדריך).");
        else if (source.equals("xdrip")) note("הערכים מגיעים רק כל עוד xDrip+ בטלפון של המטופל פועל ומחובר לאינטרנט. החיבור נמצא בהרצה ומוגבל כרגע למספר קטן של משתמשים.");
        else if (source.equals("nightscout")) note("ההרשמה בודקת שהאתר שלכם פעיל ושהסיסמה נכונה. אם האתר \"ישן\" (Render החינמי), הבדיקה עלולה לקחת עד דקה - אפשר להמתין. אחרי ההרשמה אפשר לצפות בערכים בדשבורד, לשמוע אותם בטלפון ולקבל צינתוק התראה.");
        else note("אם החשבון כבר אישר את הזמנת המעקב דרך אפליקציית LibreLinkUp - ההרשמה תתחבר מיד. אם החשבון עוד לא קיים ב-LibreView - המערכת תרשום אותו אוטומטית, תשלח מייל אימות, וברגע שתאשרו אותו בתיבת הדואר - החיבור יושלם לבד (בלי ללחוץ שוב על הרשמה).");
    }

    // ---------- actions ----------
    private String v(String k) { EditText e = f.get(k); return e == null ? "" : e.getText().toString().trim(); }

    private void quickLogin() {
        final String n = SukkarPrefs.str(this, "ql_name"), p = SukkarPrefs.str(this, "ql_phone");
        msg.setText("נכנס...");
        JSONObject o = new JSONObject();
        try { o.put("name", n); o.put("phone", p); } catch (Exception e) {}
        send("/login", o, new Result() { @Override public void done(JSONObject d, String err) {
            if (d != null && d.optBoolean("success")) enter(d.optString("phone", p), n);
            else { SukkarPrefs.putStr(SukkarAuthActivity.this, "ql_name", ""); SukkarPrefs.putStr(SukkarAuthActivity.this, "ql_phone", ""); build(); msg.setText(d != null ? d.optString("error", "הכניסה נכשלה") : err); }
        } });
    }

    private void login() {
        final String name = v("name"), phone = v("phone").replaceAll("[^0-9]", "");
        if (name.length() == 0 || phone.length() < 9) { msg.setText("נא למלא שם וטלפון"); return; }
        msg.setText("בודק...");
        JSONObject o = new JSONObject();
        try { o.put("name", name); o.put("phone", phone); } catch (Exception e) {}
        send("/login", o, new Result() { @Override public void done(JSONObject d, String err) {
            if (d != null && d.optBoolean("success")) enter(d.optString("phone", phone), name);
            else msg.setText(d != null ? d.optString("error", "הכניסה נכשלה") : err);
        } });
    }

    private void join() {
        JSONObject o = new JSONObject();
        try {
            o.put("source", source);
            for (Map.Entry<String, EditText> e : f.entrySet()) o.put(e.getKey(), e.getValue().getText().toString().trim());
            o.put("dateOfBirth", v("dob"));
            if (source.equals("medtronic")) o.put("mtRole", mtRole);
            o.put("phoneAlertEnabled", phoneAlert.isChecked());
            o.put("reportEnabled", report.isChecked());
            o.put("insulin", insulin != null && insulin.isChecked());
            o.put("addDevice", addMode);
        } catch (Exception e) {}
        final String phone = v("phone").replaceAll("[^0-9]", "");
        final String name = v("name");
        msg.setText("נרשם, זה יכול לקחת כמה שניות...");
        send("/join", o, new Result() { @Override public void done(JSONObject d, String err) {
            if (d == null || !d.optBoolean("success")) {
                if (d != null && d.optBoolean("exists")) {
                    addMode = true; build();
                    msg.setText("המספר הזה כבר רשום. כדי להוסיף מכשיר נוסף (אדם נוסף) לאותו מספר: הזינו בשדה שם מלא את השם שבו נרשמתם בפעם הראשונה, כתבו את שם האדם החדש, והשלימו את שאר הפרטים.");
                } else msg.setText(d != null ? d.optString("error", "שגיאה בהרשמה") : err);
                return;
            }
            msg.setText("");
            if (d.optString("status").equals("xdrip") && d.has("uploadUrl")) {
                final String p = d.optString("phone", phone);
                new AlertDialog.Builder(SukkarAuthActivity.this).setTitle("xDrip+").setCancelable(false)
                    .setMessage("כתובת ההעלאה שלך (העתק אותה להגדרות Nightscout ב-xDrip+):\n\n" + d.optString("uploadUrl"))
                    .setPositiveButton("המשך", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface x, int w) { enter(p, name); } }).show();
                return;
            }
            enter(d.optString("phone", phone), name);
        } });
    }

    private void enter(String phone, String name) {
        if (!addMode) SukkarPrefs.setPhone(this, phone);
        SukkarPrefs.putStr(this, "ql_name", name); SukkarPrefs.putStr(this, "ql_phone", phone);
        setResult(RESULT_OK);
        finish();
    }

    private interface Result { void done(JSONObject d, String err); }

    private void send(final String path, final JSONObject body, final Result r) {
        new Thread(new Runnable() { @Override public void run() {
            JSONObject d = null; String err = null;
            try { d = new JSONObject(post(path, body.toString())); } catch (Exception e) { err = "שגיאת רשת, נסה שוב"; }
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
