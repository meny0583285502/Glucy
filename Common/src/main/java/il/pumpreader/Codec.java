/* GPL-3.0. Decoders ported from OpenMinimed PythonPumpConnector and GlycemicGPT (both GPL-3.0). */
package il.pumpreader;

import java.io.IOException;
import java.util.Arrays;

/** Pure byte decoders for the pump's records. No Android dependency, so it is testable on a PC. */
final class Codec {
    private Codec() {}

    static final class Bad extends IOException {
        Bad(String m) { super(m); }
    }

    static final class Glucose {
        int mgdl;
        int offsetMin;
        double trend = Double.NaN;
        int status;
    }

    static final class Status {
        double reservoir;
        boolean reservoirAttached;
        int therapy;
        int sensorMsg;
    }

    static long u(byte[] d, int off, int n) throws Bad {
        if (off < 0 || off + n > d.length) throw new Bad("record too short");
        long v = 0;
        for (int i = 0; i < n; i++) v |= (d[off + i] & 0xFFL) << (8 * i);
        return v;
    }

    static double f16(int raw) {
        int m = raw & 0x0FFF;
        if (m >= 0x07FE && m <= 0x0802) return Double.NaN;
        int e = (raw >> 12) & 0xF;
        if (e >= 8) e -= 16;
        if (m >= 0x800) m -= 0x1000;
        return m * Math.pow(10, e);
    }

    static double f32(long raw) {
        int e = (byte) (raw >>> 24);
        int m = (int) (raw & 0xFFFFFF);
        if (m >= 0x800000) m -= 0x1000000;
        return m * Math.pow(10, e);
    }

    static int crc(byte[] d, int len) {
        int c = 0xFFFF;
        for (int i = 0; i < len; i++) {
            c ^= (d[i] & 0xFF) << 8;
            for (int b = 0; b < 8; b++) c = ((c & 0x8000) != 0 ? (c << 1) ^ 0x1021 : c << 1) & 0xFFFF;
        }
        return c;
    }

    static void checkCrc(byte[] d) throws Bad {
        if (d.length < 3 || crc(d, d.length - 2) != u(d, d.length - 2, 2)) throw new Bad("CRC mismatch");
    }

    /** CGM Feature 0x2AA8: does this pump protect glucose records with a CRC? */
    static boolean cgmUsesCrc(byte[] d) throws Bad {
        if (d.length != 6) throw new Bad("CGM feature length " + d.length);
        if (u(d, 4, 2) != 0xFFFF) checkCrc(d);
        return (u(d, 0, 3) & (1 << 12)) != 0;
    }

    static Glucose glucose(byte[] d, boolean useCrc) throws Bad {
        if (d.length < (useCrc ? 8 : 6)) throw new Bad("glucose record too short");
        if (u(d, 0, 1) != d.length) throw new Bad("glucose record size mismatch");
        int end = d.length;
        if (useCrc) {
            checkCrc(d);
            end -= 2;
        }
        byte[] r = Arrays.copyOf(d, end);
        Glucose g = new Glucose();
        int flags = (int) u(r, 1, 1);
        double v = f16((int) u(r, 2, 2));
        g.offsetMin = (int) u(r, 4, 2);
        int p = 6;
        if ((flags & 0x80) != 0) g.status = (int) u(r, p++, 1);
        if ((flags & 0x40) != 0) u(r, p++, 1);
        if ((flags & 0x20) != 0) u(r, p++, 1);
        if ((flags & 0x01) != 0) { g.trend = f16((int) u(r, p, 2)); p += 2; }
        if ((flags & 0x02) != 0) { u(r, p, 2); p += 2; }
        if (p != end) throw new Bad("glucose record trailing bytes");
        if (Double.isNaN(v)) throw new Bad("no glucose value");
        g.mgdl = (int) Math.round(v);
        // Reject, never clamp: a wrong number is worse than none.
        if (g.mgdl < 20 || g.mgdl > 500) throw new Bad("glucose out of range: " + g.mgdl);
        return g;
    }

    static boolean iddUsesE2e(byte[] d) throws Bad {
        if (d.length < 8) throw new Bad("IDD features too short");
        return (u(d, 5, 3) & 1) != 0;
    }

    private static byte[] body(byte[] d, boolean e2e) throws Bad {
        if (!e2e) return d;
        checkCrc(d);
        return Arrays.copyOf(d, d.length - 3);
    }

    static Status status(byte[] raw, boolean e2e) throws Bad {
        byte[] d = body(raw, e2e);
        if (d.length != 9) throw new Bad("status length " + d.length);
        Status s = new Status();
        s.therapy = (int) u(d, 0, 1);
        s.reservoir = f32(u(d, 2, 4));
        s.reservoirAttached = (u(d, 6, 1) & 1) != 0;
        s.sensorMsg = (int) u(d, 8, 1);
        if (!(s.reservoir >= 0 && s.reservoir <= 300)) throw new Bad("reservoir out of range");
        return s;
    }

    static double iob(byte[] raw, boolean e2e) throws Bad {
        byte[] d = body(raw, e2e);
        if (u(d, 0, 2) != 0x03FC) throw new Bad("IOB wrong opcode");
        int flags = (int) u(d, 2, 1);
        double v = f32(u(d, 3, 4));
        int len = 7 + ((flags & 1) != 0 ? 2 : 0) + ((flags & 2) != 0 ? 4 : 0);
        if (d.length != len) throw new Bad("IOB length " + d.length);
        if (!(v >= 0 && v <= 100)) throw new Bad("IOB out of range");
        return v;
    }

    static String direction(double t) {
        if (Double.isNaN(t)) return "NONE";
        double a = Math.abs(t);
        if (a < 1) return "Flat";
        String s = t > 0 ? "Up" : "Down";
        return a >= 3 ? "Double" + s : a >= 2 ? "Single" + s : "FortyFive" + s;
    }

    static String arrow(double t) {
        String d = direction(t);
        if (d.equals("Flat")) return "\u2192";
        if (d.equals("FortyFiveUp")) return "\u2197";
        if (d.equals("SingleUp")) return "\u2191";
        if (d.equals("DoubleUp")) return "\u2191\u2191";
        if (d.equals("FortyFiveDown")) return "\u2198";
        if (d.equals("SingleDown")) return "\u2193";
        if (d.equals("DoubleDown")) return "\u2193\u2193";
        return "";
    }

    static String sensorText(int m) {
        switch (m) {
            case 0x00: case 0x0C: return "";
            case 0x01: return "ממתין לכיול";
            case 0x02: return "לא לכייל כעת";
            case 0x03: return "נדרש כיול";
            case 0x04: return "מכייל";
            case 0x05: return "מחפש אות מהחיישן";
            case 0x06: return "אין אות מהחיישן";
            case 0x07: return "יש להחליף חיישן";
            case 0x08: case 0x0D: return "החיישן בחימום";
            case 0x09: return "הסוכר מתחת לטווח המדידה – בדוק במשאבה";
            case 0x0A: return "הסוכר מעל לטווח המדידה – בדוק במשאבה";
            case 0x0B: return "סוללת המשדר ריקה";
            case 0x0E: return "אין חיישן מצומד";
            default: return "הודעת חיישן לא מוכרת (" + m + ")";
        }
    }

    /** States in which the last stored glucose must not be shown as current. */
    static boolean sensorBlocksGlucose(int m) {
        return !(m == 0x00 || m == 0x0C || m == 0x01 || m == 0x02 || m == 0x03);
    }

    static String hex(byte[] d) {
        StringBuilder s = new StringBuilder();
        for (byte b : d) s.append(String.format("%02x", b & 0xFF));
        return s.toString();
    }
}
