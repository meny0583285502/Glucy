package tk.glucodata.sukkar;

import android.content.Context;
import android.graphics.Color;

/** Colors of the Sukkarphone site, dark (default) or light, remembered on the device. */
final class SukkarTheme {
    static boolean light;
    static int BG, CARD, MUTED, TEXT, LINE, ACCENT, BTN2, ON;
    private SukkarTheme() {}

    static void load(Context c) {
        light = "light".equals(SukkarPrefs.str(c, "theme"));
        if (light) {
            BG = Color.parseColor("#f1f4f9"); CARD = Color.WHITE; MUTED = Color.parseColor("#6b7280"); TEXT = Color.parseColor("#1f2937");
            LINE = Color.parseColor("#d6dce8"); ACCENT = Color.parseColor("#16a34a"); BTN2 = Color.parseColor("#e5e9f2"); ON = Color.WHITE;
        } else {
            BG = Color.parseColor("#1e1e2e"); CARD = Color.parseColor("#2a2a3e"); MUTED = Color.parseColor("#9090a8"); TEXT = Color.parseColor("#e0e0f0");
            LINE = Color.parseColor("#44445c"); ACCENT = Color.parseColor("#4ade80"); BTN2 = Color.parseColor("#4a4a6a"); ON = Color.parseColor("#1e1e2e");
        }
    }

    static void toggle(Context c) { SukkarPrefs.putStr(c, "theme", light ? "dark" : "light"); }
}
