package tk.glucodata.sukkar;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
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

    private void askMode() {
        new AlertDialog.Builder(this)
            .setTitle("ברוכים הבאים לסוכרפון")
            .setMessage("איך תרצה להשתמש במכשיר הזה?")
            .setCancelable(false)
            .setPositiveButton("חיישן (מחובר לסנסור)", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) { SukkarPrefs.setMode(SukkarLauncherActivity.this, SukkarPrefs.MODE_SENSOR); go(SukkarPrefs.MODE_SENSOR); }
            })
            .setNegativeButton("הורים (צפייה מרחוק)", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) { SukkarPrefs.setMode(SukkarLauncherActivity.this, SukkarPrefs.MODE_REMOTE); go(SukkarPrefs.MODE_REMOTE); }
            })
            .show();
    }

    private void go(String mode) {
        if (SukkarPrefs.MODE_REMOTE.equals(mode)) {
            startActivity(new Intent(this, SukkarRemoteActivity.class));
            finish();
        } else if (!SukkarPrefs.sensorSetupDone(this)) {
            askSensor();
        } else {
            openReceiver();
        }
    }

    private void openReceiver() {
        startActivity(new Intent(this, tk.glucodata.MainActivity.class));
        finish();
    }

    private void askSensor() {
        final String[] items = {"ליברה (Libre)", "דקסקום (Dexcom)", "מדטרוניק (ניסיוני, עוד לא זמין)"};
        new AlertDialog.Builder(this)
            .setTitle("איזה חיישן מחובר?")
            .setItems(items, new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int which) {
                    if (which == 2) {
                        Toast.makeText(SukkarLauncherActivity.this, "מדטרוניק עדיין בפיתוח. בינתיים בחר ליברה או דקסקום.", Toast.LENGTH_LONG).show();
                        askSensor();
                        return;
                    }
                    askUpload();
                }
            })
            .setCancelable(false)
            .show();
    }

    private void askUpload() {
        final String[] items = {"דרך סוכרפון", "דרך Nightscout", "בלי העלאה"};
        new AlertDialog.Builder(this)
            .setTitle("לאן להעלות את הנתונים?")
            .setItems(items, new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int which) {
                    if (which == 0) uploadSukkar();
                    else if (which == 1) uploadNightscout();
                    else finishSetup();
                }
            })
            .setCancelable(false)
            .show();
    }

    private void finishSetup() {
        SukkarPrefs.setSensorSetupDone(this, true);
        openReceiver();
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
