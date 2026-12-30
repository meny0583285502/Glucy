package il.pumpreader;

import android.content.Context;
import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Optional HTTPS upload in Nightscout format. Does nothing until an address is saved. */
final class Uploader {
    private final Context ctx;
    private final ScheduledExecutorService ex = Executors.newSingleThreadScheduledExecutor();
    private final ArrayDeque<JSONObject> waiting = new ArrayDeque<JSONObject>();

    Uploader(Context c) {
        ctx = c;
        ex.scheduleWithFixedDelay(new Runnable() { @Override public void run() {
            try { flush(); } catch (Throwable t) { Live.log("העלאה: " + t); }
        }}, 60, 60, TimeUnit.SECONDS);
    }

    void close() { ex.shutdownNow(); }


    private String url() { return PumpService.prefs(ctx).getString("url", ""); }

    static String iso(long t) {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(new Date(t));
    }

    void glucose(final Codec.Glucose g, final long when) {
        ex.execute(new Runnable() { @Override public void run() {
            if (url().isEmpty()) return;
            try {
                waiting.add(new JSONObject().put("type", "sgv").put("sgv", g.mgdl).put("date", when)
                        .put("dateString", iso(when)).put("direction", Codec.direction(g.trend)).put("device", "pump-reader-780g"));
                while (waiting.size() > 600) waiting.removeFirst();
            } catch (JSONException e) { Live.log("JSON: " + e); }
            flush();
        }});
    }

    void pump(final Codec.Status s, final double iob, final int battery) {
        ex.execute(new Runnable() { @Override public void run() {
            if (url().isEmpty()) return;
            try {
                String now = iso(System.currentTimeMillis());
                JSONObject p = new JSONObject().put("clock", now).put("reservoir", s.reservoir);
                if (battery > 0) p.put("battery", new JSONObject().put("percent", battery));
                if (!Double.isNaN(iob)) p.put("iob", new JSONObject().put("iob", iob).put("timestamp", now));
                String text = Codec.sensorText(s.sensorMsg);
                p.put("status", new JSONObject().put("status", text.isEmpty() ? "normal" : text));
                post("/api/v1/devicestatus", new JSONArray().put(new JSONObject()
                        .put("device", "pump-reader-780g").put("created_at", now).put("pump", p)));
            } catch (Exception e) { Live.log("העלאת מצב משאבה: " + e.getMessage()); }
        }});
    }

    private void flush() {
        if (waiting.isEmpty() || url().isEmpty()) return;
        try {
            post("/api/v1/entries", new JSONArray(waiting));
            waiting.clear();
            Live.upload = "הועלה לשרת ב-" + new SimpleDateFormat("HH:mm", Locale.US).format(new Date());
        } catch (IOException e) {
            Live.upload = "העלאה נכשלה (E50): " + e.getMessage() + " · ממתינים: " + waiting.size();
        }
    }

    /** Reads one entry back with the saved password. Network call: not for the UI thread. */
    static String test(Context ctx) {
        try {
            int code = request(ctx, "/api/v1/entries.json?count=1", null);
            if (code == 401 || code == 403) return "השרת ענה, אבל הסיסמה לא נכונה.";
            if (code / 100 == 2) return "החיבור לשרת תקין. הנתונים יעלו כשהמשאבה תתחבר.";
            return "השרת ענה בקוד " + code + ". בדוק את הכתובת.";
        } catch (Exception e) {
            return "לא הצלחתי להגיע לשרת: " + e.getMessage();
        }
    }

    private void post(String path, JSONArray body) throws IOException {
        int code = request(ctx, path, body);
        if (code / 100 != 2) throw new IOException(code == 401 || code == 403 ? "סיסמה שגויה" : "קוד " + code);
    }

    private static int request(Context ctx, String path, JSONArray body) throws IOException {
        String base = PumpService.prefs(ctx).getString("url", "");
        if (!base.startsWith("https://")) throw new IOException("הכתובת חייבת להתחיל ב-https");
        HttpURLConnection c = (HttpURLConnection) new URL(base + path).openConnection();
        try {
            c.setInstanceFollowRedirects(false); // never carry the secret to another address
            c.setConnectTimeout(15_000);
            c.setReadTimeout(20_000);
            c.setRequestProperty("api-secret", sha1(PumpService.prefs(ctx).getString("secret", "")));
            c.setRequestProperty("Accept", "application/json");
            if (body != null) {
                c.setRequestMethod("POST");
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                OutputStream o = c.getOutputStream();
                o.write(body.toString().getBytes("UTF-8"));
                o.close();
            }
            return c.getResponseCode();
        } finally {
            c.disconnect();
        }
    }

    static String sha1(String s) throws IOException {
        try {
            return Codec.hex(MessageDigest.getInstance("SHA-1").digest(s.getBytes("UTF-8")));
        } catch (java.security.NoSuchAlgorithmException e) { throw new IOException(e); }
    }
}
