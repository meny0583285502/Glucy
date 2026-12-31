package tk.glucodata.sukkar;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.util.DisplayMetrics;
import android.view.View;

/** Big colored circle with the value and a trend arrow (like CGM devices). */
public class SukkarHeroView extends View {
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint small = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int value;
    private int color = Color.GRAY;
    private double rate = Double.NaN;
    private boolean old, alert;
    private long pulse;

    public SukkarHeroView(Context c) {
        super(c);
        float d = c.getResources().getDisplayMetrics().density;
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(6 * d);
        ring.setColor(Color.argb(60, 255, 255, 255));
        txt.setColor(Color.parseColor("#111111"));
        txt.setTypeface(Typeface.DEFAULT_BOLD);
        txt.setTextAlign(Paint.Align.CENTER);
        small.setColor(Color.argb(190, 17, 17, 17));
        small.setTextAlign(Paint.Align.CENTER);
        small.setTextSize(15 * d);
        line.setColor(Color.parseColor("#111111"));
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
    }

    public void set(int value, int color, double rate, boolean old, boolean alert) {
        this.value = value; this.color = color; this.rate = rate; this.old = old; this.alert = alert;
        invalidate();
    }

    private int size() {
        DisplayMetrics m = getResources().getDisplayMetrics();
        return Math.round(Math.min(310 * m.density, m.widthPixels * 0.8f));
    }

    @Override protected void onMeasure(int w, int h) { int s = size(); setMeasuredDimension(s, s); }

    @Override protected void onDraw(Canvas c) {
        int s = getWidth();
        float cx = s / 2f, cy = s / 2f, r = s / 2f - 8;
        fill.setColor(color);
        fill.setAlpha(old ? 130 : 255);
        c.drawCircle(cx, cy, r, fill);
        c.drawCircle(cx, cy, r - ring.getStrokeWidth() / 2, ring);
        if (alert) {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(6); p.setColor(Color.parseColor("#ef4444"));
            c.drawCircle(cx, cy, r + 3, p);
        }
        txt.setTextSize(s * 0.335f);
        c.drawText(String.valueOf(value), cx, cy - s * 0.04f, txt);
        if (!Double.isNaN(rate)) drawArrow(c, cx, cy + s * 0.20f, s * 0.22f);
        c.drawText("מ״ג/ד״ל", cx, cy + s * 0.40f, small);
    }

    private void drawArrow(Canvas c, float cx, float cy, float sz) {
        double ab = Math.abs(rate);
        float ang; boolean dbl = false;
        if (ab < 0.5) ang = 90;
        else if (ab < 1) ang = rate > 0 ? 45 : 135;
        else if (ab < 2.5) ang = rate > 0 ? 0 : 180;
        else { ang = rate > 0 ? 0 : 180; dbl = true; }
        float k = sz / 48f;
        line.setStrokeWidth(5 * k);
        c.save();
        c.translate(cx, cy);
        c.rotate(ang);
        c.translate(-24 * k, -24 * k);
        c.drawLine(24 * k, 42 * k, 24 * k, 8 * k, line);
        c.drawLine(dbl ? 13 * k : 12 * k, dbl ? 19 * k : 20 * k, 24 * k, 8 * k, line);
        c.drawLine(24 * k, 8 * k, dbl ? 35 * k : 36 * k, dbl ? 19 * k : 20 * k, line);
        if (dbl) {
            c.drawLine(13 * k, 31 * k, 24 * k, 20 * k, line);
            c.drawLine(24 * k, 20 * k, 35 * k, 31 * k, line);
        }
        c.restore();
    }

    public static String title(double rate) {
        double ab = Math.abs(rate);
        boolean up = rate > 0;
        if (ab < 0.5) return "יציב";
        if (ab < 1) return up ? "עולה לאט" : "יורד לאט";
        if (ab < 2.5) return up ? "עולה" : "יורד";
        return up ? "עולה מהר" : "יורד מהר";
    }

    public static String agoText(long ts) {
        long m = Math.max(0, (System.currentTimeMillis() - ts) / 60000);
        if (m < 1) return "עודכן עכשיו";
        if (m == 1) return "עודכן לפני דקה";
        if (m < 60) return "עודכן לפני " + m + " דקות";
        long hh = m / 60;
        if (hh == 1) return "עודכן לפני שעה";
        if (hh < 24) return "עודכן לפני " + hh + " שעות";
        long dd = hh / 24;
        return dd == 1 ? "עודכן לפני יום" : "עודכן לפני " + dd + " ימים";
    }
}
