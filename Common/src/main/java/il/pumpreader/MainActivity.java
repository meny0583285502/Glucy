package il.pumpreader;

import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.le.AdvertiseCallback;
import android.bluetooth.le.AdvertiseData;
import android.bluetooth.le.AdvertiseSettings;
import android.bluetooth.le.BluetoothLeAdvertiser;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final int INK = 0xFFF1F5F9, DIM = 0xFF94A3B8, WARN = 0xFFFBBF24;
    private static final String DEFAULT_SITE = "https://libre2.meny85502.workers.dev";
    private static final String DEFAULT_UPDATE = "https://libre2.meny85502.workers.dev/pumpreader-version.json";
    private final Handler ui = new Handler();
    private TextView big, when, sensor, details, status, upload, log;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            java.util.ArrayList<String> need = new java.util.ArrayList<String>();
            String[] perms = {"android.permission.BLUETOOTH_CONNECT", "android.permission.BLUETOOTH_ADVERTISE", "android.permission.POST_NOTIFICATIONS"};
            for (String q : perms) {
                if (q.endsWith("POST_NOTIFICATIONS") && android.os.Build.VERSION.SDK_INT < 33) continue;
                if (checkSelfPermission(q) != android.content.pm.PackageManager.PERMISSION_GRANTED) need.add(q);
            }
            if (!need.isEmpty()) requestPermissions(need.toArray(new String[0]), 77);
        }
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int p = dp(20);
        col.setPadding(p, p, p, p);
        status = text(col, 18, INK);
        big = text(col, 92, INK);
        big.setTypeface(Typeface.DEFAULT_BOLD);
        big.setGravity(Gravity.CENTER);
        big.setTextDirection(View.TEXT_DIRECTION_LTR);
        when = text(col, 18, DIM);
        when.setGravity(Gravity.CENTER);
        sensor = text(col, 20, WARN);
        sensor.setGravity(Gravity.CENTER);
        details = text(col, 20, INK);
        upload = text(col, 14, DIM);
        button(col, "1. בדיקת הטאבלט", new View.OnClickListener() { @Override public void onClick(View v) { check(); }});
        button(col, "2. צימוד למשאבה", new View.OnClickListener() { @Override public void onClick(View v) { pair(); }});
        button(col, "התחבר מחדש", new View.OnClickListener() { @Override public void onClick(View v) { service(PumpService.RESUME); }});
        button(col, "עצור", new View.OnClickListener() { @Override public void onClick(View v) {
            stopService(new Intent(MainActivity.this, PumpService.class));
        }});
        button(col, "3. חיבור לאתר", new View.OnClickListener() { @Override public void onClick(View v) { server(); }});
        button(col, "בדיקת עדכון", new View.OnClickListener() { @Override public void onClick(View v) { update(); }});
        button(col, "מידע ויצירת קשר", new View.OnClickListener() { @Override public void onClick(View v) { info(); }});
        button(col, "העתק יומן", new View.OnClickListener() { @Override public void onClick(View v) {
            ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("log", Live.logText()));
            toast("היומן הועתק");
        }});
        TextView note = text(col, 14, WARN);
        note.setText("כלי ניסיוני לקריאה בלבד, לא מאושר על ידי מדטרוניק. אין בו התראות. החלטות טיפול רק לפי המשאבה.");
        log = text(col, 12, DIM);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(0xFF0F172A);
        sv.addView(col);
        setContentView(sv);
    }

    @Override protected void onResume() { super.onResume(); ui.post(tick); }
    @Override protected void onPause() { ui.removeCallbacks(tick); super.onPause(); }

    private final Runnable tick = new Runnable() { @Override public void run() { show(); ui.postDelayed(this, 1000); }};

    private void show() {
        status.setText(Live.status);
        Codec.Glucose g = Live.glucose;
        Codec.Status s = Live.pump;
        long now = SystemClock.elapsedRealtime();
        long at = Live.measuredAt;
        String msg = s == null || Live.old(Live.pumpReadAt, 10) ? "" : Codec.sensorText(s.sensorMsg);
        boolean blocked = s != null && Codec.sensorBlocksGlucose(s.sensorMsg);
        boolean stale = at == TimeAnchor.UNKNOWN ? Live.old(Live.glucoseReadAt, 12) : Live.old(at, 15);
        if (g == null || blocked || stale) {
            big.setText("---");
            big.setTextColor(DIM);
            when.setText(g == null ? "אין עדיין נתון" : blocked ? "אין ערך סוכר עדכני"
                    : "הנתון האחרון ישן מדי להצגה. בדוק במשאבה");
        } else {
            boolean unknown = at == TimeAnchor.UNKNOWN;
            big.setText(g.mgdl + (unknown ? "?" : " " + Codec.arrow(g.trend)));
            big.setTextColor(unknown ? DIM : INK);
            when.setText(unknown ? "mg/dL · זמן המדידה עוד לא ידוע, יתברר במדידה הבאה"
                    : "mg/dL · נמדד לפני כ-" + (now - at) / 60_000L + " דקות");
        }
        sensor.setText(msg);
        sensor.setVisibility(msg.isEmpty() ? View.GONE : View.VISIBLE);
        StringBuilder d = new StringBuilder();
        d.append("אינסולין פעיל: ").append(Live.old(Live.iobReadAt, 6) || Double.isNaN(Live.iob) ? "אין נתון" : String.format(Locale.US, "%.2f", Live.iob) + " יח׳");
        boolean ps = s != null && !Live.old(Live.pumpReadAt, 10);
        d.append("\nמכל: ").append(!ps ? "אין נתון" : !s.reservoirAttached ? "לא מחובר" : String.format(Locale.US, "%.0f", s.reservoir) + " יח׳");
        d.append("\nסוללת משאבה: ").append(!ps || Live.battery < 0 ? "אין נתון" : Live.battery + "%");
        details.setText(d);
        upload.setText(PumpService.prefs(this).getString("url", "").isEmpty() ? "העלאה לשרת: כבויה"
                : Live.upload.isEmpty() ? "העלאה לשרת: ממתין לנתון" : Live.upload);
        log.setText(Live.logText());
    }

    private boolean bluetoothOn() {
        BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
        if (a == null) { alert("אין בלוטוס במכשיר הזה."); return false; }
        if (!a.isEnabled()) {
            startActivity(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE));
            return false;
        }
        return true;
    }

    /** Neutral test advertisement: the pump does not recognise it, so nothing can connect by mistake. */
    private void check() {
        if (!bluetoothOn()) return;
        if (Live.running) { alert("לחץ קודם על עצור, ואז בדוק."); return; }
        final BluetoothLeAdvertiser a = BluetoothAdapter.getDefaultAdapter().getBluetoothLeAdvertiser();
        if (a == null) { result(false, "אין רכיב שידור"); return; }
        final AdvertiseCallback cb = new AdvertiseCallback() {
            @Override public void onStartSuccess(AdvertiseSettings s) {
                a.stopAdvertising(this);
                result(true, "");
            }
            @Override public void onStartFailure(int code) { result(false, "קוד " + code); }
        };
        a.startAdvertising(new AdvertiseSettings.Builder().setConnectable(true).setTimeout(5000).build(),
                new AdvertiseData.Builder().setIncludeTxPowerLevel(true).build(), cb);
    }

    private void result(final boolean ok, final String why) {
        Live.log("בדיקת שידור: " + (ok ? "תקין" : "נכשל " + why));
        runOnUiThread(new Runnable() { @Override public void run() {
            if (isFinishing()) return;
            alert(ok ? "הטאבלט יודע לשדר BLE. אפשר לנסות צימוד."
                    : "הטאבלט לא הצליח לשדר BLE (" + why + "). בלי זה המשאבה לא תמצא אותו.");
        }});
    }

    private void pair() {
        if (!bluetoothOn()) return;
        new AlertDialog.Builder(this).setTitle("צימוד למשאבה")
                .setMessage("1. לחץ כאן על התחל, והשאר את הטאבלט ליד המשאבה.\n\n"
                        + "2. במשאבה פתח את התפריט ובחר Paired Devices (מכשירים מצומדים).\n\n"
                        + "3. בחר Pair New Device (צימוד מכשיר חדש) והמתן לחיפוש.\n\n"
                        + "4. בחר " + PumpService.NAME + " ואז Confirm (אישור).\n\n"
                        + "5. אם קופצת בטאבלט בקשת צימוד, אשר אותה.\n\n"
                        + "אל תיגע בחיישן או במשדר שברשימה.")
                .setPositiveButton("התחל", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { service(PumpService.PAIR); }
                }).setNegativeButton("ביטול", null).show();
    }

    private void service(String action) {
        if (bluetoothOn()) startService(new Intent(this, PumpService.class).setAction(action));
    }

    private void server() {
        final SharedPreferences sp = PumpService.prefs(this);
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(20), dp(8), dp(20), 0);
        final EditText u = new EditText(this);
        u.setHint("https://סיסמה@כתובת-האתר/api/v1/");
        u.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        u.setText(sp.getString("url", ""));
        final EditText k = new EditText(this);
        k.setHint(sp.getString("secret", "").isEmpty() ? "סיסמה (רק אם היא לא בתוך הכתובת)" : "סיסמה (שמורה, ריק = ללא שינוי)");
        k.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        l.addView(u);
        l.addView(k);
        new AlertDialog.Builder(this).setTitle("הכתובת מהאתר, כמו ב-xDrip").setView(l)
                .setPositiveButton("שמור", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        String s = u.getText().toString().trim();
                        Address a = s.isEmpty() ? null : Address.parse(s);
                        if (!s.isEmpty() && a == null) { alert("הכתובת לא תקינה. היא חייבת להתחיל ב-https://"); return; }
                        SharedPreferences.Editor e = sp.edit().putString("url", a == null ? "" : a.url);
                        String key = a != null && !a.secret.isEmpty() ? a.secret : k.getText().toString().trim();
                        if (s.isEmpty()) e.remove("secret");
                        else if (!key.isEmpty()) e.putString("secret", key);
                        e.apply();
                        Live.upload = "";
                        if (a != null) testServer();
                    }
                }).setNegativeButton("ביטול", null).show();
    }

    private void update() {
        toast("בודק אם יש גרסה חדשה");
        new Thread() { @Override public void run() {
            final Updater.Result r = Updater.check(getApplicationContext(),
                    PumpService.prefs(MainActivity.this).getString("updateUrl", DEFAULT_UPDATE));
            runOnUiThread(new Runnable() { @Override public void run() {
                if (isFinishing()) return;
                if (!r.error.isEmpty()) { alert(r.error); return; }
                if (!r.newer) { alert("האפליקציה מעודכנת (גרסה " + Updater.myVersionName(MainActivity.this) + ")."); return; }
                new AlertDialog.Builder(MainActivity.this).setTitle("יש גרסה חדשה: " + r.versionName)
                        .setMessage((r.notes.isEmpty() ? "" : r.notes + "\n\n") + "להורדה ולהתקנה?")
                        .setPositiveButton("הורד", new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int w) {
                                if (r.apkUrl.startsWith("https://")) Updater.open(MainActivity.this, r.apkUrl);
                                else alert("בקובץ העדכון חסרה כתובת הורדה.");
                            }
                        }).setNegativeButton("אחר כך", null).show();
            }});
        }}.start();
    }

    private void info() {
        final SharedPreferences sp = PumpService.prefs(this);
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(20), dp(8), dp(20), 0);
        TextView v = new TextView(this);
        v.setText("גרסה " + Updater.myVersionName(this) + " · קורא משאבה 780G\nכלי ניסיוני לקריאה בלבד, לא מאושר על ידי Medtronic.");
        v.setTextSize(15);
        l.addView(v);
        final EditText site = new EditText(this);
        site.setHint("כתובת האתר שלך");
        site.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        site.setText(sp.getString("siteUrl", DEFAULT_SITE));
        final EditText up = new EditText(this);
        up.setHint("כתובת קובץ עדכון (version.json)");
        up.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        up.setText(sp.getString("updateUrl", DEFAULT_UPDATE));
        l.addView(label("האתר שלך:"));
        l.addView(site);
        l.addView(label("כתובת לבדיקת עדכונים:"));
        l.addView(up);
        new AlertDialog.Builder(this).setTitle("מידע ויצירת קשר").setView(l)
                .setPositiveButton("פתח את האתר", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        String s = site.getText().toString().trim();
                        sp.edit().putString("siteUrl", s).putString("updateUrl", up.getText().toString().trim()).apply();
                        if (s.startsWith("https://")) Updater.open(MainActivity.this, s);
                        else alert("כתובת האתר חייבת להתחיל ב-https://");
                    }
                })
                .setNeutralButton("שמור בלבד", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        sp.edit().putString("siteUrl", site.getText().toString().trim())
                                .putString("updateUrl", up.getText().toString().trim()).apply();
                    }
                })
                .setNegativeButton("סגור", null).show();
    }

    private TextView label(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(14);
        t.setPadding(0, dp(10), 0, 0);
        return t;
    }

    private void testServer() {
        toast("בודק את החיבור לאתר");
        new Thread() { @Override public void run() {
            final String r = Uploader.test(getApplicationContext());
            Live.log("בדיקת אתר: " + r);
            runOnUiThread(new Runnable() { @Override public void run() { if (!isFinishing()) alert(r); }});
        }}.start();
    }

    private void alert(String m) { new AlertDialog.Builder(this).setMessage(m).setPositiveButton("אישור", null).show(); }
    private void toast(String m) { Toast.makeText(this, m, Toast.LENGTH_SHORT).show(); }
    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private TextView text(LinearLayout to, int sp, int color) {
        TextView t = new TextView(this);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setPadding(0, dp(6), 0, dp(6));
        to.addView(t, new LinearLayout.LayoutParams(-1, -2));
        return t;
    }

    private void button(LinearLayout to, String s, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s);
        b.setTextSize(18);
        b.setMinHeight(dp(56));
        b.setOnClickListener(l);
        to.addView(b, new LinearLayout.LayoutParams(-1, -2));
    }
}
