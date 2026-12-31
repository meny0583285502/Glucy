package tk.glucodata.sukkar;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** The site's "contact us" form (name, phone, e-mail, message), sent to the same /contact call. */
final class SukkarContact {
    private SukkarContact() {}

    static void show(final Activity a) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setPadding(40, 20, 40, 0);
        final EditText name = add(box, a, "שם מלא", InputType.TYPE_CLASS_TEXT);
        final EditText phone = add(box, a, "טלפון", InputType.TYPE_CLASS_PHONE);
        final EditText mail = add(box, a, "מייל", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        final EditText msg = add(box, a, "תוכן הפנייה (לא חובה)", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        phone.setText(SukkarPrefs.phone(a));
        ScrollView sv = new ScrollView(a);
        sv.addView(box);
        new AlertDialog.Builder(a).setTitle("יצירת קשר ופניות").setView(sv)
            .setPositiveButton("שלח פנייה", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) {
                    final JSONObject o = new JSONObject();
                    try { o.put("name", name.getText().toString().trim()); o.put("phone", phone.getText().toString().trim()); o.put("email", mail.getText().toString().trim()); o.put("message", msg.getText().toString().trim()); } catch (Exception e) {}
                    new Thread(new Runnable() { @Override public void run() {
                        String res = "שגיאת רשת";
                        try {
                            JSONObject r = new JSONObject(post(SukkarPrefs.BASE, o.toString()));
                            res = r.optBoolean("success") ? "הפנייה נשלחה, תודה" : r.optString("error", "שגיאה בשליחה");
                        } catch (Exception e) {
                            try { JSONObject r = new JSONObject(post(SukkarPrefs.ALT, o.toString())); res = r.optBoolean("success") ? "הפנייה נשלחה, תודה" : r.optString("error", "שגיאה בשליחה"); } catch (Exception e2) {}
                        }
                        final String fr = res;
                        new Handler(Looper.getMainLooper()).post(new Runnable() { @Override public void run() { Toast.makeText(a, fr, Toast.LENGTH_LONG).show(); } });
                    } }).start();
                }
            }).setNegativeButton("ביטול", null).show();
    }

    private static EditText add(LinearLayout p, Activity a, String hint, int type) {
        EditText e = new EditText(a);
        e.setHint(hint); e.setInputType(type);
        p.addView(e);
        return e;
    }

    private static String post(String base, String body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(base + "/contact").openConnection();
        c.setConnectTimeout(15000); c.setReadTimeout(30000);
        c.setRequestMethod("POST"); c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json");
        OutputStream os = c.getOutputStream();
        os.write(body.getBytes("UTF-8")); os.close();
        java.io.InputStream in = c.getResponseCode() >= 400 ? c.getErrorStream() : c.getInputStream();
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[4096]; int n;
        while (in != null && (n = in.read(buf)) > 0) o.write(buf, 0, n);
        return o.toString("UTF-8");
    }
}
