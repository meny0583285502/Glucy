package tk.glucodata;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Sukkarphone: connects the Nightscout uploader to the Sukkarphone server.
 * The user pastes the upload address from the Sukkarphone site
 * (https://SECRET@host/api/v1/) and the uploader is configured from it.
 */
public final class SukkarSetup {
    private static final String PREFS = "sukkarphone";
    private static final Pattern ADDR = Pattern.compile("^\\s*(https?)://([^@/\\s]+)@([^/\\s]+)(/\\S*)?\\s*$");

    private SukkarSetup() {}

    /** Shows the dialog on first start (and up to two more times if skipped). */
    public static void maybeAsk(final Activity act) {
        try {
            SharedPreferences sp = act.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            if (sp.getBoolean("done", false)) return;
            int skipped = sp.getInt("skipped", 0);
            if (skipped >= 3) return;
            if (Natives.getuseuploader()) return;
            show(act);
        } catch (Throwable t) {
            // never block the app because of this dialog
        }
    }

    public static void show(final Activity act) {
        final SharedPreferences sp = act.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * act.getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad / 2, pad, 0);
        TextView help = new TextView(act);
        help.setText("כדי שההורים יראו את הסוכר ויקבלו התראות, הדבק כאן את כתובת ההעלאה מאתר סוכרפון (בחירה: xDrip+ קבלת נתונים). הכתובת נראית כך: https://...@libre2.meny85502.workers.dev/api/v1/");
        box.addView(help);
        final EditText addr = new EditText(act);
        addr.setSingleLine(true);
        addr.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        addr.setHint("https://...@.../api/v1/");
        box.addView(addr);
        new AlertDialog.Builder(act)
            .setTitle("חיבור לסוכרפון")
            .setView(box)
            .setCancelable(false)
            .setPositiveButton("חבר", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) {
                    Matcher m = ADDR.matcher(addr.getText().toString());
                    if (!m.matches()) {
                        Toast.makeText(act, "הכתובת לא תקינה, השיטה לא הוגדרה", Toast.LENGTH_LONG).show();
                        sp.edit().putInt("skipped", sp.getInt("skipped", 0) + 1).apply();
                        return;
                    }
                    String url = m.group(1) + "://" + m.group(3);
                    String secret = m.group(2);
                    try {
                        Natives.setNightUploader(url, secret, true, false);
                        Natives.setpostTreatments(true);
                        sp.edit().putBoolean("done", true).apply();
                        Toast.makeText(act, "מחובר לסוכרפון", Toast.LENGTH_LONG).show();
                    } catch (Throwable t) {
                        Toast.makeText(act, "החיבור נכשל", Toast.LENGTH_LONG).show();
                    }
                }
            })
            .setNegativeButton("דלג", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) {
                    sp.edit().putInt("skipped", sp.getInt("skipped", 0) + 1).apply();
                }
            })
            .show();
    }
}
