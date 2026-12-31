package tk.glucodata.sukkar;

import android.content.Context;
import android.content.SharedPreferences;

/** Sukkarphone settings: app mode (sensor / remote) and the followed phone number. */
public final class SukkarPrefs {
    public static final String BASE = "https://libre2.meny85502.workers.dev";
    public static final String ALT = "https://sukar.morgi.net";

    public static boolean isOurHost(String host) {
        if (host == null) return false;
        return host.equals(android.net.Uri.parse(BASE).getHost()) || host.equals(android.net.Uri.parse(ALT).getHost());
    }
    public static final String MODE_SENSOR = "sensor";
    public static final String MODE_REMOTE = "remote";
    private static SharedPreferences sp(Context c) { return c.getSharedPreferences("sukkarphone", Context.MODE_PRIVATE); }
    public static String str(Context c, String k) { return sp(c).getString(k, ""); }
    public static void putStr(Context c, String k, String v) { sp(c).edit().putString(k, v).apply(); }
    public static String mode(Context c) { return sp(c).getString("mode", ""); }
    public static void setMode(Context c, String m) { sp(c).edit().putString("mode", m).apply(); }
    public static String phone(Context c) { return sp(c).getString("phone", ""); }
    public static void setPhone(Context c, String p) { sp(c).edit().putString("phone", p).apply(); }
    public static boolean alerts(Context c) { return sp(c).getBoolean("alerts", true); }
    public static long snoozeUntil(Context c) { return sp(c).getLong("snoozeUntil", 0L); }
    public static void setSnoozeUntil(Context c, long t) { sp(c).edit().putLong("snoozeUntil", t).apply(); }
    public static boolean snoozed(Context c) { return snoozeUntil(c) > System.currentTimeMillis(); }
    public static boolean askedBattery(Context c) { return sp(c).getBoolean("askedBattery", false); }
    public static void setAskedBattery(Context c) { sp(c).edit().putBoolean("askedBattery", true).apply(); }
    public static boolean sensorSetupDone(Context c) { return sp(c).getBoolean("sensorSetupDone", false); }
    public static void setSensorSetupDone(Context c, boolean v) { sp(c).edit().putBoolean("sensorSetupDone", v).apply(); }
    public static void setPendingUpload(Context c, String url, String secret) { sp(c).edit().putString("pendingUrl", url).putString("pendingSecret", secret).apply(); }
    public static String pendingUrl(Context c) { return sp(c).getString("pendingUrl", ""); }
    public static String pendingSecret(Context c) { return sp(c).getString("pendingSecret", ""); }
    public static void clearPendingUpload(Context c) { sp(c).edit().remove("pendingUrl").remove("pendingSecret").apply(); }
    private SukkarPrefs() {}
}
