package tk.glucodata.sukkar;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.PowerManager;
import android.app.NotificationChannel;
import android.content.pm.ServiceInfo;
import org.json.JSONArray;
import tk.glucodata.R;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashMap;
import java.util.Map;

public class SukkarAlertService extends Service {
    private static final long POLL_MS = 60000;
    private static final long REFRESH_CFG_MS = 10 * 60000;
    private HandlerThread thread;
    private Handler h;
    private PowerManager.WakeLock wake;
    private volatile boolean running;
    private int high = 250, low = 60;
    private long cfgAt = 0;
    private JSONArray devices = new JSONArray();
    private final Map<Integer, Long> lastAlertAt = new HashMap<Integer, Long>();
    private final Map<Integer, String> lastAlertKind = new HashMap<Integer, String>();
    private final Map<Integer, Long> lastStaleAt = new HashMap<Integer, Long>();
    private String shown = "סוכרפון פעיל";

    static void start(Context c) {
        try {
            Intent i = new Intent(c, SukkarAlertService.class);
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                Context.class.getMethod("startForegroundService", Intent.class).invoke(c, i);
            } else c.startService(i);
        } catch (Exception e) {}
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        thread = new HandlerThread("sukkar-poll");
        thread.start();
        h = new Handler(thread.getLooper());
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "sukkarphone:poll");
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            nm.createNotificationChannel(new NotificationChannel("sukkar_ongoing", "סוכרפון - ערך אחרון", NotificationManager.IMPORTANCE_LOW));
            NotificationChannel ch = new NotificationChannel("sukkar_alert", "סוכרפון - התראות סוכר", NotificationManager.IMPORTANCE_HIGH);
            ch.enableVibration(true);
            nm.createNotificationChannel(ch);
        }
        if (Build.VERSION.SDK_INT >= 34) startForeground(7001, ongoing(shown), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(7001, ongoing(shown));
    }

    @Override public int onStartCommand(Intent i, int f, int id) {
        if (!running) {
            running = true;
            h.post(loop);
        }
        return START_STICKY;
    }

    @Override public void onDestroy() {
        running = false;
        h.removeCallbacksAndMessages(null);
        thread.quit();
        super.onDestroy();
    }

    private final Runnable loop = new Runnable() {
        @Override public void run() {
            if (!running) return;
            try {
                wake.acquire(30000);
                String phone = SukkarPrefs.phone(SukkarAlertService.this);
                if (phone.length() == 0) { stopSelf(); return; }
                poll(phone);
            } catch (Exception e) {
            } finally {
                try { if (wake.isHeld()) wake.release(); } catch (Exception e) {}
                if (running) h.postDelayed(this, POLL_MS);
            }
        }
    };

    private void poll(String phone) throws Exception {
        long now = System.currentTimeMillis();
        if (now - cfgAt > REFRESH_CFG_MS || devices.length() == 0) {
            try {
                JSONObject a = new JSONObject(get("/alert-settings?phone=" + phone));
                high = a.optInt("high", 250);
                low = a.optInt("low", 60);
                JSONObject d = new JSONObject(get("/devices?phone=" + phone));
                JSONArray arr = d.optJSONArray("devices");
                if (arr != null) devices = arr;
                cfgAt = now;
            } catch (Exception e) { if (devices.length() == 0) return; }
        }
        StringBuilder text = new StringBuilder();
        for (int k = 0; k < devices.length(); k++) {
            JSONObject dev = devices.optJSONObject(k);
            if (dev == null || dev.optBoolean("paused")) continue;
            int idx = dev.optInt("idx", k);
            String label = dev.optString("label", "");
            try {
                JSONObject r = new JSONObject(get("/data?phone=" + phone + "&dev=" + idx));
                JSONArray rd = r.optJSONArray("readings");
                if (rd == null || rd.length() == 0) continue;
                JSONObject cur = rd.getJSONObject(0);
                int v = (int) Math.round(cur.optDouble("value", 0));
                String ago = cur.optString("ago", "");
                if (text.length() > 0) text.append("  |  ");
                if (devices.length() > 1 && label.length() > 0) text.append(label).append(": ");
                text.append(v).append(" · ").append(ago);
                long ts = cur.optLong("ts", 0);
                check(idx, label, v, ago, ts, now);
            } catch (Exception e) {}
        }
        if (text.length() > 0 && !text.toString().equals(shown)) {
            shown = text.toString();
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            nm.notify(7001, ongoing(shown));
        }
    }

    private void check(int idx, String label, int v, String ago, long ts, long now) {
        if (!SukkarPrefs.alerts(this)) return;
        if (SukkarPrefs.snoozed(this)) return; // user snoozed alerts
        String who = label.length() > 0 ? " (" + label + ")" : "";
        if (ts > 0 && now - ts > 25 * 60000L) {
            // One notice per outage: nothing more until a fresh reading arrives (no sensor connected must not nag).
            Long ls = lastStaleAt.get(idx);
            if (ls == null) {
                lastStaleAt.put(idx, now);
                alert(7100 + idx, "אין מדידה חדשה" + who, "המדידה האחרונה: " + v + " " + ago, false);
            }
            return;
        }
        lastStaleAt.remove(idx);
        String kind = v <= low ? "low" : (v >= high ? "high" : "ok");
        if (kind.equals("ok")) { lastAlertKind.remove(idx); return; }
        Long last = lastAlertAt.get(idx);
        String prev = lastAlertKind.get(idx);
        long gap = (v < 55) ? 5 * 60000L : 15 * 60000L;
        if (prev != null && prev.equals(kind) && last != null && now - last < gap) return;
        lastAlertAt.put(idx, now);
        lastAlertKind.put(idx, kind);
        String title = (kind.equals("low") ? "סוכר נמוך: " : "סוכר גבוה: ") + v + who;
        alert(7010 + idx, title, ago, true);
    }

    private void alert(int id, String title, String text, boolean loud) {
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, "sukkar_alert") : new Notification.Builder(this);
        b.setSmallIcon(R.drawable.sukkar_stat)
            .setContentTitle(title).setContentText(text)
            .setAutoCancel(true)
            .setContentIntent(open());
        if (loud) {
            b.setPriority(Notification.PRIORITY_MAX);
            b.setDefaults(Notification.DEFAULT_ALL);
            b.setVibrate(new long[]{0, 600, 300, 600, 300, 600});
        } else {
            b.setPriority(Notification.PRIORITY_DEFAULT);
            b.setDefaults(Notification.DEFAULT_SOUND);
        }
        ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(id, b.build());
    }

    private PendingIntent open() {
        return PendingIntent.getActivity(this, 0, new Intent(this, SukkarParentsActivity.class), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private Notification ongoing(String text) {
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, "sukkar_ongoing") : new Notification.Builder(this);
        b.setSmallIcon(R.drawable.sukkar_stat)
            .setContentTitle("סוכרפון")
            .setContentText(text)
            .setOngoing(true)
            .setPriority(Notification.PRIORITY_LOW)
            .setContentIntent(open());
        return b.build();
    }

    private String get(String path) throws Exception {
        try {
            return get(SukkarPrefs.BASE, path);
        } catch (Exception first) {
            return get(SukkarPrefs.ALT, path);
        }
    }

    private String get(String base, String path) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(base + path).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(25000);
        c.setRequestProperty("User-Agent", "SukkarphoneApp/1.0");
        try {
            InputStream in = c.getInputStream();
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
            return o.toString("UTF-8");
        } finally { c.disconnect(); }
    }
}
