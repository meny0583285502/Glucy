package il.pumpreader;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import org.json.JSONObject;

/**
 * Checks a small JSON file on the user's own site for a newer build and opens the APK link in the
 * browser. The JSON looks like:
 *   {"versionCode":3,"versionName":"0.3","url":"https://.../PumpReader.apk","notes":"מה חדש"}
 */
final class Updater {
    private Updater() {}

    static final class Result {
        boolean newer;
        String versionName = "";
        String notes = "";
        String apkUrl = "";
        String error = "";
    }

    static int myVersion(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionCode;
        } catch (Exception e) { return 0; }
    }

    static String myVersionName(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Exception e) { return "?"; }
    }

    /** Network call: run off the UI thread. */
    static Result check(Context c, String url) {
        Result r = new Result();
        if (url == null || !url.startsWith("https://")) { r.error = "כתובת העדכון לא הוגדרה (E60)"; return r; }
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(15000);
            conn.setRequestProperty("Accept", "application/json");
            int code = conn.getResponseCode();
            if (code / 100 != 2) { r.error = "השרת ענה בקוד " + code + " (E61)"; return r; }
            StringBuilder sb = new StringBuilder();
            BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), "UTF-8"));
            for (String line; (line = br.readLine()) != null; ) sb.append(line);
            br.close();
            JSONObject j = new JSONObject(sb.toString());
            int remote = j.optInt("versionCode", 0);
            r.versionName = j.optString("versionName", "");
            r.notes = j.optString("notes", "");
            r.apkUrl = j.optString("url", "");
            r.newer = remote > myVersion(c);
            return r;
        } catch (Exception e) {
            r.error = "לא הצלחתי לבדוק עדכון: " + e.getMessage() + " (E62)";
            return r;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    static void open(Context c, String url) {
        try {
            c.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) { Live.log("פתיחת קישור נכשלה: " + e.getMessage()); }
    }
}
