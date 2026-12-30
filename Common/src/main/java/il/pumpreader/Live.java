package il.pumpreader;

import android.os.SystemClock;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Locale;

/** Latest values shared between the service and the screen. */
final class Live {
    private Live() {}

    static volatile boolean running;
    static volatile boolean connected;
    static volatile String status = "לא פעיל";
    static volatile String upload = "";
    static volatile Codec.Glucose glucose;
    /** elapsedRealtime of the measurement, or TimeAnchor.UNKNOWN. */
    static volatile long measuredAt = TimeAnchor.UNKNOWN;
    /** When this record was first seen (not refreshed while the pump repeats the same record). */
    static volatile long glucoseReadAt;
    static volatile Codec.Status pump;
    static volatile long pumpReadAt;
    static volatile double iob = Double.NaN;
    static volatile long iobReadAt;
    static volatile int battery = -1;

    private static final ArrayDeque<String> LOG = new ArrayDeque<String>();

    static void log(String s) {
        String line = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date()) + "  " + s;
        android.util.Log.i("PumpReader", s);
        synchronized (LOG) {
            LOG.addFirst(line);
            while (LOG.size() > 400) LOG.removeLast();
        }
    }

    static String logText() {
        StringBuilder b = new StringBuilder();
        synchronized (LOG) {
            for (String s : LOG) b.append(s).append('\n');
        }
        return b.toString();
    }

    static boolean old(long at, int minutes) {
        return at <= 0 || SystemClock.elapsedRealtime() - at > minutes * 60_000L;
    }
}
