/* GPL-3.0. Read flow ported from OpenMinimed PythonPumpConnector and GlycemicGPT (both GPL-3.0). */
package il.pumpreader;

import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import java.io.IOException;
import java.util.Arrays;
import java.util.UUID;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.openminimed.sake.SakeServer;

/**
 * Blocking GATT client that READS from the pump. Only three fixed requests can ever be written
 * (see {@link Request}); there is no general write method, so no therapy command can be sent.
 */
final class PumpLink {
    private static final UUID CCCD = sig(0x2902);
    private static final UUID CGM = sig(0x181F);
    private static final UUID IDD = vendor(0x100);

    enum Request {
        /** "Report stored records: last record". Sent in the clear. */
        LAST_GLUCOSE(new byte[] {0x01, 0x06}),
        /** "Get insulin on board". Sent encrypted. */
        GET_IOB(new byte[] {(byte) 0xF3, 0x03});
        private final byte[] bytes;
        Request(byte[] b) { bytes = b; }
    }

    private static final class Event {
        final BluetoothGattCharacteristic ch;
        final int status;
        final byte[] value;
        Event(BluetoothGattCharacteristic c, int s, byte[] v) { ch = c; status = s; value = v; }
    }

    private final SakeServer sake;
    private final LinkedBlockingQueue<Event> done = new LinkedBlockingQueue<Event>();
    private final LinkedBlockingQueue<Event> notes = new LinkedBlockingQueue<Event>();
    private volatile BluetoothGatt gatt;
    private volatile boolean closed;
    private Boolean cgmCrc;
    private Boolean iddE2e;

    PumpLink(SakeServer sake) { this.sake = sake; }

    static UUID sig(int s) { return UUID.fromString(String.format("0000%04x-0000-1000-8000-00805f9b34fb", s)); }
    static UUID vendor(int s) { return UUID.fromString(String.format("0000%04x-0000-1000-0000-009132591325", s)); }

    void open(Context c, BluetoothDevice d) throws IOException, InterruptedException {
        gatt = d.connectGatt(c, false, cb, BluetoothDevice.TRANSPORT_LE);
        if (gatt == null) throw new IOException("connectGatt failed");
        await("connect", 25);
        StringBuilder sb = new StringBuilder();
        for (BluetoothGattService s : gatt.getServices()) sb.append(s.getUuid().toString().substring(4, 8)).append(' ');
        Live.log("שירותים במשאבה: " + sb);
    }

    void close() {
        closed = true;
        done.offer(new Event(null, -99, null));
        notes.offer(new Event(null, -99, null));
        BluetoothGatt g = gatt;
        gatt = null;
        if (g != null) {
            g.disconnect();
            g.close();
        }
    }

    private Event await(String what, int sec) throws IOException, InterruptedException {
        Event e = done.poll(sec, TimeUnit.SECONDS);
        if (e == null) {
            // A late callback could be mistaken for the next operation's answer: drop the whole link.
            close();
            throw new IOException(what + ": timeout");
        }
        if (closed) throw new IOException(what + ": link closed");
        if (e.status != 0) throw new IOException(what + ": status " + e.status);
        return e;
    }

    private BluetoothGatt live() throws IOException {
        BluetoothGatt g = gatt;
        if (g == null || closed) throw new IOException("link closed");
        return g;
    }

    private BluetoothGattCharacteristic find(UUID service, UUID ch) throws IOException {
        for (BluetoothGattService s : live().getServices()) {
            if (service != null && !s.getUuid().equals(service)) continue;
            BluetoothGattCharacteristic c = s.getCharacteristic(ch);
            if (c != null) return c;
        }
        throw new IOException("missing characteristic " + ch.toString().substring(4, 8));
    }

    private byte[] read(UUID service, UUID ch) throws IOException, InterruptedException {
        BluetoothGattCharacteristic c = find(service, ch);
        if (!live().readCharacteristic(c)) throw new IOException("read rejected");
        byte[] v = await("read " + ch.toString().substring(4, 8), 10).value;
        return v == null ? new byte[0] : v;
    }

    private void listen(BluetoothGattCharacteristic c, boolean on) throws IOException, InterruptedException {
        BluetoothGatt g = live();
        BluetoothGattDescriptor d = c.getDescriptor(CCCD);
        if (d == null) throw new IOException("no CCCD");
        g.setCharacteristicNotification(c, on);
        boolean ind = (c.getProperties() & BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0;
        d.setValue(!on ? BluetoothGattDescriptor.DISABLE_NOTIFICATION_VALUE
                : ind ? BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
                : BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
        if (!g.writeDescriptor(d)) throw new IOException("subscribe rejected");
        await("subscribe", 10);
    }

    private void ask(BluetoothGattCharacteristic c, Request r) throws IOException, InterruptedException {
        byte[] v = r == Request.GET_IOB ? sake.session().serverCrypt().encrypt(r.bytes) : r.bytes;
        c.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);
        c.setValue(v);
        if (!live().writeCharacteristic(c)) throw new IOException("request rejected");
        await("request", 10);
    }

    private Event note(long deadline) throws IOException, InterruptedException {
        Event e = notes.poll(Math.max(1, deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
        if (e == null) throw new IOException("no answer from pump");
        if (closed) throw new IOException("link closed");
        return e;
    }

    private byte[] decrypt(byte[] v) throws IOException {
        try {
            return sake.session().clientCrypt().decrypt(v);
        } catch (Exception e) {
            throw new IOException("decrypt failed: " + e.getMessage());
        }
    }

    Codec.Glucose glucose() throws IOException, InterruptedException {
        if (cgmCrc == null) cgmCrc = Codec.cgmUsesCrc(read(CGM, sig(0x2AA8)));
        BluetoothGattCharacteristic data = find(CGM, sig(0x2AA7));
        BluetoothGattCharacteristic racp = find(CGM, sig(0x2A52));
        notes.clear();
        byte[] record = null;
        try {
            listen(data, true);
            listen(racp, true);
            ask(racp, Request.LAST_GLUCOSE);
            Frames f = new Frames();
            long deadline = System.nanoTime() + 20_000_000_000L;
            while (true) {
                Event e = note(deadline);
                if (e.ch == data) {
                    byte[] whole = f.offer(decrypt(e.value));
                    if (whole != null) record = whole;
                } else if (e.ch == racp) {
                    if (!Arrays.equals(e.value, new byte[] {6, 0, 1, 1})) {
                        throw new IOException("המשאבה ענתה " + Codec.hex(e.value) + " (E33)");
                    }
                    byte[] rest = f.flush();
                    if (record == null) record = rest;
                    break;
                }
            }
        } finally {
            quiet(data);
            quiet(racp);
        }
        if (record == null) throw new IOException("no glucose record");
        try {
            return Codec.glucose(record, cgmCrc);
        } catch (Codec.Bad b) {
            Live.log("רשומת סוכר שנדחתה (E31): " + Codec.hex(record));
            throw b;
        }
    }

    private void quiet(BluetoothGattCharacteristic c) throws InterruptedException {
        if (closed) return;
        try {
            listen(c, false);
        } catch (IOException e) {
            Live.log("unsubscribe: " + e.getMessage());
        }
    }

    private boolean e2e() throws IOException, InterruptedException {
        if (iddE2e == null) iddE2e = Codec.iddUsesE2e(decrypt(read(IDD, vendor(0x104))));
        return iddE2e;
    }

    Codec.Status status() throws IOException, InterruptedException {
        boolean e = e2e();
        return Codec.status(decrypt(read(IDD, vendor(0x102))), e);
    }

    double iob() throws IOException, InterruptedException {
        boolean e2e = e2e();
        BluetoothGattCharacteristic c = find(IDD, vendor(0x105));
        notes.clear();
        try {
            listen(c, true);
            ask(c, Request.GET_IOB);
            Frames f = new Frames();
            long deadline = System.nanoTime() + 15_000_000_000L;
            while (true) {
                Event e = note(deadline);
                if (e.ch != c) continue;
                byte[] whole = f.offer(decrypt(e.value));
                if (whole != null) return Codec.iob(whole, e2e);
            }
        } finally {
            quiet(c);
        }
    }

    int battery() throws IOException, InterruptedException {
        byte[] v = read(null, sig(0x2A19));
        int p = v.length == 0 ? 0 : v[0] & 0xFF;
        if (p < 1 || p > 100) throw new IOException("battery value " + p);
        return p;
    }

    private final BluetoothGattCallback cb = new BluetoothGattCallback() {
        @Override public void onConnectionStateChange(BluetoothGatt g, int status, int state) {
            if (state == BluetoothProfile.STATE_CONNECTED && status == 0) {
                if (!g.discoverServices()) done.offer(new Event(null, -1, null));
            } else {
                done.offer(new Event(null, status == 0 ? -2 : status, null));
                if (state == BluetoothProfile.STATE_DISCONNECTED) {
                    closed = true;
                    notes.offer(new Event(null, -99, null));
                }
            }
        }
        @Override public void onServicesDiscovered(BluetoothGatt g, int status) { done.offer(new Event(null, status, null)); }
        @Override public void onCharacteristicRead(BluetoothGatt g, BluetoothGattCharacteristic c, int status) {
            byte[] v = c.getValue();
            done.offer(new Event(c, status, v == null ? null : v.clone()));
        }
        @Override public void onCharacteristicWrite(BluetoothGatt g, BluetoothGattCharacteristic c, int status) { done.offer(new Event(c, status, null)); }
        @Override public void onDescriptorWrite(BluetoothGatt g, BluetoothGattDescriptor d, int status) { done.offer(new Event(null, status, null)); }
        @Override public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c) {
            byte[] v = c.getValue();
            if (v != null) notes.offer(new Event(c, 0, v.clone()));
        }
    };
}
