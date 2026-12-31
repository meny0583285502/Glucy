package tk.glucodata.sukkar;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.ScrollView;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;
import tk.glucodata.R;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Launcher entry. First start: parents (remote viewer) or sensor (receiver).
 * Sensor: choose the sensor type, then where to upload (Sukkarphone or Nightscout).
 */
public class SukkarLauncherActivity extends Activity {
    private static final Pattern ADDR = Pattern.compile("^\\s*(https?)://([^@/\\s]+)@([^/\\s]+)(/\\S*)?\\s*$");

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        try {
            if (!getSharedPreferences("sukkarphone", MODE_PRIVATE).getBoolean("heSet", false)) {
                getSharedPreferences("sukkarphone", MODE_PRIVATE).edit().putBoolean("heSet", true).apply();
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("he"));
            }
        } catch (Throwable t) {}
        if (Build.VERSION.SDK_INT >= 33) {
            try { requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 7); } catch (Exception e) {}
        }
        String m = SukkarPrefs.mode(this);
        if (m.length() == 0) { askMode(); return; }
        go(m);
    }

    /** Lets the user pick the mode again (from the remote screen's menu). */
    public static void chooseAgain(Activity a) {
        SukkarPrefs.setMode(a, "");
        SukkarPrefs.setSensorSetupDone(a, false);
        a.startActivity(new Intent(a, SukkarLauncherActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    private interface Act { void run(); }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    /** Draws a full-screen choice page: logo, title, subtitle and big cards. */
    private void showChoice(String title, String subtitle, String[] heads, String[] descs, final Act[] acts) {
        ScrollView sv = new ScrollView(this);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{Color.parseColor("#0F172A"), Color.parseColor("#1E3A8A")});
        sv.setBackground(bg);
        sv.setFillViewport(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(dp(22), dp(48), dp(22), dp(32));
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_launcher_foreground);
        root.addView(logo, new LinearLayout.LayoutParams(dp(110), dp(110)));
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(Color.WHITE);
        t.setTextSize(28);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.CENTER);
        root.addView(t);
        TextView st = new TextView(this);
        st.setText(subtitle);
        st.setTextColor(Color.parseColor("#CBD5E1"));
        st.setTextSize(16);
        st.setGravity(Gravity.CENTER);
        st.setPadding(0, dp(6), 0, dp(26));
        root.addView(st);
        for (int i = 0; i < heads.length; i++) {
            final Act a = acts[i];
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(20), dp(18), dp(20), dp(18));
            GradientDrawable cb = new GradientDrawable();
            cb.setColor(Color.parseColor("#26FFFFFF"));
            cb.setCornerRadius(dp(20));
            cb.setStroke(dp(1), Color.parseColor("#55FFFFFF"));
            card.setBackground(cb);
            card.setClickable(true);
            card.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { a.run(); } });
            TextView h = new TextView(this);
            h.setText(heads[i]);
            h.setTextColor(Color.WHITE);
            h.setTextSize(20);
            h.setTypeface(Typeface.DEFAULT_BOLD);
            card.addView(h);
            if (descs[i] != null && descs[i].length() > 0) {
                TextView d = new TextView(this);
                d.setText(descs[i]);
                d.setTextColor(Color.parseColor("#CBD5E1"));
                d.setTextSize(14);
                d.setPadding(0, dp(4), 0, 0);
                card.addView(d);
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 0, 0, dp(14));
            root.addView(card, lp);
        }
        sv.addView(root, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(sv);
    }

    private void askMode() {
        showChoice("ברוכים הבאים לסוכרפון", "איך תרצה להשתמש במכשיר הזה?",
            new String[]{"חיישן", "הורים"},
            new String[]{"המכשיר מחובר לחיישן הסוכר וקורא אותו ישירות", "צפייה מרחוק בסוכר של הילד או של בן המשפחה, עם התראות"},
            new Act[]{
                new Act() { @Override public void run() { SukkarPrefs.setMode(SukkarLauncherActivity.this, SukkarPrefs.MODE_SENSOR); go(SukkarPrefs.MODE_SENSOR); } },
                new Act() { @Override public void run() { SukkarPrefs.setMode(SukkarLauncherActivity.this, SukkarPrefs.MODE_REMOTE); go(SukkarPrefs.MODE_REMOTE); } }});
    }

    private void go(String mode) {
        if (SukkarPrefs.MODE_REMOTE.equals(mode)) {
            startActivity(new Intent(this, SukkarParentsActivity.class));
            finish();
        } else if (!SukkarPrefs.sensorSetupDone(this)) {
            chosenSensor = "PICKER";
            finishSetup();
        } else {
            openReceiver();
        }
    }

    private void openReceiver() {
        startActivity(new Intent(this, tk.glucodata.MainActivity.class));
        finish();
    }

    private void askSensor() {
        showChoice("איזה חיישן מחובר?", "בחר את סוג החיישן",
            new String[]{"ליברה", "דקסקום", "מדטרוניק"},
            new String[]{"ליברה 2 וליברה 3", "דקסקום G7 ו-ONE+", "ניסיוני, משאבת MiniMed"},
            new Act[]{
                new Act() { @Override public void run() { chosenSensor = "LIBRE"; askUpload(); } },
                new Act() { @Override public void run() { chosenSensor = "DEXCOM"; askUpload(); } },
                new Act() { @Override public void run() { medtronicInfo(); } }});
    }

    private void medtronicInfo() {
        new AlertDialog.Builder(this)
            .setTitle("מדטרוניק (ניסיוני)")
            .setMessage("החיבור הישיר למשאבת MiniMed דרך בלוטות׳ עדיין לא עובד: המשאבה מתנתקת לפני שלב האימות, ולכן הוא עדיין לא נכלל באפליקציה.\n\nבינתיים אפשר להעביר נתונים כך: באפליקציית MiniMed הרשמית על טלפון אחר, ובאתר סוכרפון להירשם דרך xDrip+ כעוקב CareLink. הנתונים יגיעו לאתר ומשם להורים.\n\nאפשר גם להמשיך בלי חיישן ולחזור לכאן אחר כך.")
            .setCancelable(false)
            .setPositiveButton("המשך בלי חיישן", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) { chosenSensor = null; askUpload(); }
            })
            .setNegativeButton("חזרה", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) { askSensor(); }
            })
            .show();
    }

    private void askUpload() {
        showChoice("לאן להעלות את הנתונים?", "כך ההורים יראו את הסוכר",
            new String[]{"דרך סוכרפון", "דרך Nightscout", "בלי העלאה"},
            new String[]{"מומלץ. מדביקים את כתובת ההעלאה מהאתר", "כתובת האתר ומפתח ה-API שלך", "רק קריאה במכשיר הזה"},
            new Act[]{
                new Act() { @Override public void run() { uploadSukkar(); } },
                new Act() { @Override public void run() { uploadNightscout(); } },
                new Act() { @Override public void run() { finishSetup(); } }});
    }

    private String chosenSensor = null;

    private void finishSetup() {
        SukkarPrefs.setSensorSetupDone(this, true);
        if (chosenSensor != null) {
            tk.glucodata.SukkarSetup.setPendingWizard(chosenSensor);
            Intent i = new Intent(this, tk.glucodata.MainActivity.class);
            i.putExtra(tk.glucodata.ui.PendingNavigation.EXTRA_ROUTE, "sensors");
            startActivity(i);
            finish();
        } else {
            openReceiver();
        }
    }

    private LinearLayout box(String help, EditText... fields) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad / 2, pad, 0);
        TextView t = new TextView(this);
        t.setText(help);
        box.addView(t);
        for (EditText f : fields) box.addView(f);
        return box;
    }

    private void uploadSukkar() {
        final EditText addr = new EditText(this);
        addr.setSingleLine(true);
        addr.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        addr.setHint("https://...@.../api/v1/");
        new AlertDialog.Builder(this)
            .setTitle("חיבור לסוכרפון")
            .setView(box("הדבק כאן את כתובת ההעלאה מאתר סוכרפון (הרשמה דרך \"xDrip+ קבלת נתונים\"). היא נראית כך: https://...@libre2.meny85502.workers.dev/api/v1/", addr))
            .setCancelable(false)
            .setPositiveButton("חבר", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) {
                    Matcher m = ADDR.matcher(addr.getText().toString());
                    if (!m.matches()) {
                        Toast.makeText(SukkarLauncherActivity.this, "הכתובת לא תקינה", Toast.LENGTH_LONG).show();
                        askUpload();
                        return;
                    }
                    configure(m.group(1) + "://" + m.group(3), m.group(2));
                }
            })
            .setNegativeButton("חזרה", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) { askUpload(); }
            })
            .show();
    }

    private void uploadNightscout() {
        final EditText url = new EditText(this);
        url.setSingleLine(true);
        url.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        url.setHint("https://my-site.example.com");
        final EditText secret = new EditText(this);
        secret.setSingleLine(true);
        secret.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        secret.setHint("API secret");
        new AlertDialog.Builder(this)
            .setTitle("חיבור ל-Nightscout")
            .setView(box("כתובת האתר ומפתח ה-API:", url, secret))
            .setCancelable(false)
            .setPositiveButton("חבר", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) {
                    String u = url.getText().toString().trim();
                    while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
                    if (!u.startsWith("http")) {
                        Toast.makeText(SukkarLauncherActivity.this, "הכתובת לא תקינה", Toast.LENGTH_LONG).show();
                        askUpload();
                        return;
                    }
                    configure(u, secret.getText().toString().trim());
                }
            })
            .setNegativeButton("חזרה", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) { askUpload(); }
            })
            .show();
    }

    private void configure(String url, String secret) {
        // The native uploader is only ready once the main screen has started; it applies this.
        SukkarPrefs.setPendingUpload(this, url, secret);
        Toast.makeText(this, "ההעלאה תוגדר עם פתיחת האפליקציה", Toast.LENGTH_LONG).show();
        finishSetup();
    }
}
