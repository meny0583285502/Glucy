package tk.glucodata;

import android.app.Activity;
import android.widget.Toast;
import tk.glucodata.sukkar.SukkarPrefs;

/** Applies an upload address chosen in the Sukkarphone start flow to the native Nightscout uploader. */
public final class SukkarSetup {
    private SukkarSetup() {}

    public static void applyPending(final Activity act) {
        try {
            String url = SukkarPrefs.pendingUrl(act);
            if (url.length() == 0) return;
            Natives.setNightUploader(url, SukkarPrefs.pendingSecret(act), true, false);
            Natives.setpostTreatments(true);
            SukkarPrefs.clearPendingUpload(act);
            Toast.makeText(act, "ההעלאה הוגדרה", Toast.LENGTH_LONG).show();
        } catch (Throwable t) {
            // never block the app because of this
        }
    }
}
