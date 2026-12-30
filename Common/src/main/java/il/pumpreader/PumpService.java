/* GPL-3.0. Pairing flow ported from OpenMinimed JavaPumpConnector and GlycemicGPT (both GPL-3.0). */
package il.pumpreader;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattServer;
import android.bluetooth.BluetoothGattServerCallback;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.le.AdvertiseCallback;
import android.bluetooth.le.AdvertiseData;
import android.bluetooth.le.AdvertiseSettings;
import android.bluetooth.le.BluetoothLeAdvertiser;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.ParcelUuid;
import android.os.PowerManager;
import android.os.SystemClock;
import java.nio.charset.Charset;
import java.util.Arrays;
import java.util.UUID;
import org.openminimed.sake.Constants;
import org.openminimed.sake.SakeServer;

/** Makes the tablet discoverable as "Mobile 000001", lets the pump connect, then polls it read-only. */
public class PumpService extends Service {
    static final String PAIR = "pair";
    static final String RESUME = "resume";
    static final String STOP = "stop";
    static final String NAME = "Mobile 000001";
    private static final long POLL_MS = 120_000;
    private static final UUID CCCD = PumpLink.sig(0x2902);
    private static final UUID SAKE_CHAR = PumpLink.vendor(0xFE82);

    private HandlerThread thread;
    private Handler h;
    private PowerManager.WakeLock wake;
    private BluetoothManager bm;
    private BluetoothLeAdvertiser adv;
    private AdvertiseCallback advCb;
    private BluetoothGattServer server;
    private volatile BluetoothGattCharacteristic sakeChar;
    private volatile BluetoothDevice peer;
    private boolean firstPair;
    private int lastConnectBond;
    private boolean reconnectTried;
    private boolean subscribed;
    private boolean finished;
    private SakeServer sake;
    private volatile Poller poller;
    private Uploader uploader;

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        thread = new HandlerThread("pump-ble");
        thread.start();
        h = new Handler(thread.getLooper());
        bm = (BluetoothManager) getSystemService(BLUETOOTH_SERVICE);
        uploader = new Uploader(this);
        wake = ((PowerManager) getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "pumpreader:poll");
        wake.acquire();
        if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(btState, new IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED), Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(btState, new IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED));
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            android.app.NotificationManager nm = (android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            nm.createNotificationChannel(new android.app.NotificationChannel("pumpreader", "קורא משאבה", android.app.NotificationManager.IMPORTANCE_LOW));
        }
        Notification n = (android.os.Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, "pumpreader") : new Notification.Builder(this))
                .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
                .setContentTitle("קורא משאבה פעיל")
                .setContentText("קריאה בלבד. ההתראות הן במשאבה.")
                .setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), android.os.Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0))
                .setOngoing(true).build();
        if (android.os.Build.VERSION.SDK_INT >= 29) startForeground(1, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
        else startForeground(1, n);
        Live.running = true;
    }

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("settings", MODE_PRIVATE); }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        final String a = i == null || i.getAction() == null ? RESUME : i.getAction();
        if (STOP.equals(a)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        h.post(new Runnable() { @Override public void run() {
            firstPair = PAIR.equals(a) || !prefs(PumpService.this).getBoolean("paired", false);
            reconnectTried = false;
            teardown();
            begin();
        }});
        return START_STICKY;
    }

    @Override public void onDestroy() {
        Live.running = false;
        Live.connected = false;
        unregisterReceiver(btState);
        h.removeCallbacksAndMessages(null);
        h.post(new Runnable() { @Override public void run() {
            teardown();
            Live.status = "לא פעיל";
            thread.quitSafely();
        }});
        uploader.close();
        if (wake.isHeld()) wake.release();
        super.onDestroy();
    }

    private final BroadcastReceiver btState = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            final int s = i.getIntExtra(BluetoothAdapter.EXTRA_STATE, 0);
            h.post(new Runnable() { @Override public void run() {
                if (s == BluetoothAdapter.STATE_ON) begin();
                else if (s == BluetoothAdapter.STATE_OFF) {
                    teardown();
                    say("הבלוטוס כבוי. הפעל אותו");
                }
            }});
        }
    };

    private void say(String s) {
        Live.status = s;
        Live.log(s);
    }

    // ---- everything below runs on the "pump-ble" thread, except where noted ----

    private void begin() {
        BluetoothAdapter ad = bm == null ? null : bm.getAdapter();
        if (ad == null || !ad.isEnabled()) { say("הבלוטוס כבוי. הפעל אותו (E01)"); return; }
        if (server != null) return;
        adv = ad.getBluetoothLeAdvertiser();
        if (adv == null) { say("הטאבלט לא תומך בשידור BLE (E02)"); return; }
        fresh();
        server = bm.openGattServer(this, serverCb);
        if (server == null) { say("לא ניתן לפתוח שרת בלוטוס (E03)"); return; }
        server.addService(infoService());
    }

    private void fresh() {
        sake = new SakeServer(Constants.KEYDB_PUMP_EXTRACTED);
        subscribed = false;
        finished = false;
    }

    private void teardown() {
        stopPolling();
        stopAdvertising();
        BluetoothGattServer s = server;
        BluetoothDevice p = peer;
        server = null;
        peer = null;
        if (s != null) {
            if (p != null) s.cancelConnection(p);
            s.close();
        }
    }

    private void stopPolling() {
        Live.connected = false;
        Poller p = poller;
        poller = null;
        if (p != null) p.quit();
    }

    private void stopAdvertising() {
        if (adv != null && advCb != null) {
            try { adv.stopAdvertising(advCb); } catch (RuntimeException e) { Live.log("stop advertising: " + e); }
        }
        advCb = null;
    }

    private void advertise() {
        stopAdvertising();
        AdvertiseSettings st = new AdvertiseSettings.Builder()
                .setAdvertiseMode(firstPair ? AdvertiseSettings.ADVERTISE_MODE_BALANCED : AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
                .setConnectable(true).setTimeout(0)
                .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM).build();
        byte[] name = NAME.getBytes(Charset.forName("US-ASCII"));
        byte[] md = new byte[name.length + 2];
        System.arraycopy(name, 0, md, 1, name.length);
        AdvertiseData data = new AdvertiseData.Builder()
                .addManufacturerData(0x01F9, md)
                .addServiceUuid(new ParcelUuid(PumpLink.sig(firstPair ? 0xFE82 : 0xFE81)))
                .setIncludeTxPowerLevel(true).build();
        advCb = new AdvertiseCallback() {
            @Override public void onStartSuccess(AdvertiseSettings s) {
                say(firstPair ? "מוכן לצימוד. במשאבה בחר: " + NAME : "ממתין שהמשאבה תתחבר מחדש");
            }
            @Override public void onStartFailure(int code) {
                say(code == ADVERTISE_FAILED_FEATURE_UNSUPPORTED
                        ? "הטאבלט לא תומך בשידור BLE (E02)"
                        : "השידור נכשל, קוד " + code + " (E04)");
            }
        };
        adv.startAdvertising(st, data, advCb);
    }

    private BluetoothGattService infoService() {
        BluetoothGattService s = new BluetoothGattService(PumpLink.vendor(0x0900), BluetoothGattService.SERVICE_TYPE_PRIMARY);
        Charset c = Charset.forName("US-ASCII");
        add(s, 0x2A29, "PumpReader".getBytes(c));
        add(s, 0x2A24, "Mobile".getBytes(c));
        add(s, 0x2A25, NAME.getBytes(c));
        add(s, 0x2A27, "0".getBytes(c));
        add(s, 0x2A26, "0".getBytes(c));
        add(s, 0x2A28, "0".getBytes(c));
        add(s, 0x2A23, new byte[8]);
        add(s, 0x2A50, new byte[7]);
        add(s, 0x2A2A, new byte[0]);
        return s;
    }

    private static void add(BluetoothGattService s, int id, byte[] v) {
        BluetoothGattCharacteristic c = new BluetoothGattCharacteristic(PumpLink.sig(id),
                BluetoothGattCharacteristic.PROPERTY_READ, BluetoothGattCharacteristic.PERMISSION_READ);
        c.setValue(v);
        s.addCharacteristic(c);
    }

    private BluetoothGattService sakeService() {
        BluetoothGattService s = new BluetoothGattService(PumpLink.sig(0xFE82), BluetoothGattService.SERVICE_TYPE_PRIMARY);
        BluetoothGattCharacteristic c = new BluetoothGattCharacteristic(SAKE_CHAR,
                BluetoothGattCharacteristic.PROPERTY_NOTIFY | BluetoothGattCharacteristic.PROPERTY_WRITE,
                BluetoothGattCharacteristic.PERMISSION_WRITE_ENCRYPTED);
        c.addDescriptor(new BluetoothGattDescriptor(CCCD,
                BluetoothGattDescriptor.PERMISSION_READ_ENCRYPTED | BluetoothGattDescriptor.PERMISSION_WRITE_ENCRYPTED));
        s.addCharacteristic(c);
        sakeChar = c;
        return s;
    }

    private void send(byte[] v) {
        BluetoothGattServer s = server;
        BluetoothDevice p = peer;
        if (s == null || p == null) return;
        sakeChar.setValue(v);
        if (!s.notifyCharacteristicChanged(p, sakeChar, false)) Live.log("הודעת אימות לא נשלחה");
    }

    private void onSubscribed() {
        if (subscribed) return;
        if (!finished && sake.getStage() != 0) fresh();
        subscribed = true;
        say("המשאבה התחברה, מתבצע אימות");
        send(new byte[20]);
        h.removeCallbacks(authTimeout);
        h.postDelayed(authTimeout, 30_000);
    }

    private final Runnable authTimeout = new Runnable() {
        @Override public void run() {
            if (!finished && peer != null) {
                teardown();
                say("האימות לא הושלם בזמן. לחץ שוב על צימוד (E10)");
            }
        }
    };

    private void onSakeWrite(byte[] v) {
        if (finished) return;
        try {
            int stage = sake.getStage();
            byte[] out = sake.handshake(v);
            Live.log("אימות: שלב " + stage + " עבר");
            if (out != null) { send(out); return; }
        } catch (Exception e) {
            h.removeCallbacks(authTimeout);
            teardown();
            say("האימות נכשל: " + e.getMessage() + " (E11)");
            return;
        }
        finished = true;
        firstPair = false;
        h.removeCallbacks(authTimeout);
        prefs(this).edit().putBoolean("paired", true).apply();
        say("מחובר למשאבה, קורא נתונים");
        Live.connected = true;
        poller = new Poller(peer, sake);
        poller.start();
    }

    /** Callbacks arrive on a binder thread and hop onto our thread. */
    private final BluetoothGattServerCallback serverCb = new BluetoothGattServerCallback() {
        @Override public void onServiceAdded(final int status, final BluetoothGattService s) {
            h.post(new Runnable() { @Override public void run() {
                if (server == null) return;
                if (status != 0) say("רישום שירות בלוטוס נכשל: " + status + " (E05)");
                else if (s.getUuid().equals(PumpLink.vendor(0x0900))) server.addService(sakeService());
                else advertise();
            }});
        }
        @Override public void onConnectionStateChange(final BluetoothDevice d, final int status, final int state) {
            h.post(new Runnable() { @Override public void run() {
                if (server == null) return;
                if (state == BluetoothProfile.STATE_CONNECTED) {
                    // The GATT server also reports unrelated devices (headphones, watches); only one that
                    // subscribes to our SAKE characteristic is the pump. See onDescriptorWriteRequest.
                    lastConnectBond = d.getBondState();
                    Live.log("מכשיר BLE התחבר (bond " + lastConnectBond + ")");
                } else if (state == BluetoothProfile.STATE_DISCONNECTED && d.equals(peer)) {
                    peer = null;
                    h.removeCallbacks(authTimeout);
                    stopPolling();
                    fresh();
                    say("המשאבה התנתקה, קוד " + status + " (E12)");
                    advertise();
                } else if (state == BluetoothProfile.STATE_DISCONNECTED && peer == null) {
                    Live.log("התנתק לפני אימות (status " + status + ", bond " + d.getBondState() + ")");
                    // The pump connected already bonded (12) but left before auth. It may be looking for a
                    // reconnect advertisement (0xFE81), not a first-pair one (0xFE82). Switch once and retry.
                    if (firstPair && lastConnectBond == 12 && !reconnectTried) {
                        reconnectTried = true;
                        firstPair = false;
                        say("המשאבה כבר מצומדת. עובר למצב חיבור חוזר");
                    }
                    if (advCb != null) advertise();
                }
            }});
        }
        @Override public void onCharacteristicReadRequest(BluetoothDevice d, int id, int off, BluetoothGattCharacteristic c) {
            reply(d, id, off, c.getValue());
        }
        @Override public void onDescriptorReadRequest(BluetoothDevice d, int id, int off, BluetoothGattDescriptor c) {
            reply(d, id, off, c.getValue() == null ? new byte[2] : c.getValue());
        }
        @Override public void onCharacteristicWriteRequest(final BluetoothDevice d, int id, BluetoothGattCharacteristic c,
                boolean prep, boolean need, int off, byte[] v) {
            final byte[] copy = v.clone();
            if (need) respond(d, id, 0, off, v);
            if (SAKE_CHAR.equals(c.getUuid())) {
                h.post(new Runnable() { @Override public void run() { if (d.equals(peer)) onSakeWrite(copy); }});
            }
        }
        @Override public void onDescriptorWriteRequest(final BluetoothDevice d, int id, BluetoothGattDescriptor c,
                boolean prep, boolean need, int off, byte[] v) {
            c.setValue(v);
            if (need) respond(d, id, 0, off, v);
            if (!SAKE_CHAR.equals(c.getCharacteristic().getUuid()) || v.length < 1) return;
            final boolean on = (v[0] & 1) != 0;
            h.post(new Runnable() { @Override public void run() {
                if (server == null) return;
                if (!on) { subscribed = false; return; }
                if (peer == null) {
                    peer = d;
                    stopAdvertising();
                }
                if (d.equals(peer)) onSubscribed();
            }});
        }
    };

    private void reply(BluetoothDevice d, int id, int off, byte[] v) {
        if (v == null) v = new byte[0];
        if (off > v.length) respond(d, id, 7, off, new byte[0]);
        else respond(d, id, 0, off, Arrays.copyOfRange(v, off, v.length));
    }

    private void respond(BluetoothDevice d, int id, int status, int off, byte[] v) {
        BluetoothGattServer s = server;
        if (s != null) s.sendResponse(d, id, status, off, v);
    }

    /** Reads the pump every two minutes on its own thread until the pump disconnects. */
    private final class Poller extends Thread {
        private final BluetoothDevice dev;
        private final SakeServer sess;
        private volatile boolean quit;
        private volatile PumpLink link;

        Poller(BluetoothDevice d, SakeServer s) { super("pump-poll"); dev = d; sess = s; }

        void quit() {
            quit = true;
            interrupt();
            PumpLink l = link;
            if (l != null) l.close();
        }

        @Override public void run() {
            int fails = 0;
            while (!quit) {
                try {
                    if (link == null) {
                        PumpLink l = new PumpLink(sess);
                        link = l;
                        if (quit) { l.close(); return; }
                        l.open(PumpService.this, dev);
                    }
                    fails = poll() ? 0 : fails + 1;
                } catch (InterruptedException e) {
                    return;
                } catch (Exception e) {
                    fails++;
                    Live.log("קריאה נכשלה: " + e.getMessage());
                }
                if (quit) return;
                if (fails > 0) {
                    PumpLink l = link;
                    link = null;
                    if (l != null) l.close();
                    Live.status = "מחובר, אבל הקריאה נכשלה. מנסה שוב";
                } else {
                    Live.status = "מחובר למשאבה";
                }
                try { Thread.sleep(fails > 0 && fails < 4 ? 15_000 : POLL_MS); } catch (InterruptedException e) { return; }
            }
        }

        /** @return true if the glucose and pump status were both read. */
        private boolean poll() throws InterruptedException {
            boolean ok = true;
            boolean fresh = false;
            Codec.Status st = null;
            try {
                st = link.status();
                Live.pump = st;
                Live.pumpReadAt = SystemClock.elapsedRealtime();
            } catch (java.io.IOException e) { ok = false; Live.log("מצב משאבה: " + e.getMessage() + " (E40)"); }
            try {
                Codec.Glucose g = link.glucose();
                long now = SystemClock.elapsedRealtime();
                long at = ANCHOR.observe(g.offsetMin, now);
                Codec.Glucose prev = Live.glucose;
                Live.glucose = g;
                Live.measuredAt = at;
                boolean isNew = prev == null || prev.offsetMin != g.offsetMin;
                if (isNew) Live.glucoseReadAt = now;
                fresh = isNew;
                if (isNew) Live.log("סוכר " + g.mgdl + " (דקה " + g.offsetMin + " לחיישן)");
                boolean usable = st != null && !Codec.sensorBlocksGlucose(st.sensorMsg);
                // Upload only values whose measurement time is known and recent.
                if (isNew && usable && at != TimeAnchor.UNKNOWN && now - at < 15 * 60_000L) {
                    uploader.glucose(g, System.currentTimeMillis() - (now - at));
                }
            } catch (java.io.IOException e) { ok = false; Live.log("סוכר: " + e.getMessage() + " (E30)"); }
            try {
                Live.iob = link.iob();
                Live.iobReadAt = SystemClock.elapsedRealtime();
            } catch (java.io.IOException e) { Live.log("אינסולין פעיל: " + e.getMessage() + " (E41)"); }
            try { Live.battery = link.battery(); }
            catch (java.io.IOException e) { Live.battery = -1; Live.log("סוללה: " + e.getMessage() + " (E42)"); }
            if (st != null && fresh) uploader.pump(st, Live.old(Live.iobReadAt, 3) ? Double.NaN : Live.iob, Live.battery);
            return ok;
        }
    }

    private static final TimeAnchor ANCHOR = new TimeAnchor();
}
