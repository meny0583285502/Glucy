package org.openminimed.sake.crypto;

import java.util.Arrays;

/** AES-128 CMAC (RFC 4493). Replaces the upstream BouncyCastle version so the APK has no dependencies. */
public final class AesCmac {
    public static final int BLOCK_SIZE = 16;
    private final byte[] key;
    private final int macLen;
    private byte[] data = new byte[0];

    public AesCmac(byte[] key, int macLen) {
        if (key == null || key.length != BLOCK_SIZE) throw new IllegalArgumentException("AES-128 key required");
        if (macLen < 1 || macLen > BLOCK_SIZE) throw new IllegalArgumentException("macLen");
        this.key = key.clone();
        this.macLen = macLen;
    }

    public AesCmac update(byte[] more) {
        int old = data.length;
        data = Arrays.copyOf(data, old + more.length);
        System.arraycopy(more, 0, data, old, more.length);
        return this;
    }

    public byte[] digest() {
        byte[] k = dbl(AesEcb.encryptBlock(key, new byte[BLOCK_SIZE]));
        int blocks = Math.max(1, (data.length + BLOCK_SIZE - 1) / BLOCK_SIZE);
        byte[] last = new byte[BLOCK_SIZE];
        int off = (blocks - 1) * BLOCK_SIZE;
        int rem = data.length - off;
        System.arraycopy(data, off, last, 0, rem);
        if (rem < BLOCK_SIZE) {
            last[rem] = (byte) 0x80;
            k = dbl(k);
        }
        byte[] x = new byte[BLOCK_SIZE];
        for (int b = 0; b < blocks; b++) {
            for (int i = 0; i < BLOCK_SIZE; i++) {
                x[i] ^= b == blocks - 1 ? (byte) (last[i] ^ k[i]) : data[b * BLOCK_SIZE + i];
            }
            x = AesEcb.encryptBlock(key, x);
        }
        data = new byte[0];
        return Arrays.copyOf(x, macLen);
    }

    public boolean verify(byte[] expected) {
        byte[] actual = digest();
        if (expected.length != actual.length) return false;
        int diff = 0;
        for (int i = 0; i < actual.length; i++) diff |= actual[i] ^ expected[i];
        return diff == 0;
    }

    private static byte[] dbl(byte[] in) {
        byte[] out = new byte[BLOCK_SIZE];
        for (int i = 0; i < BLOCK_SIZE; i++) {
            int next = i + 1 < BLOCK_SIZE ? (in[i + 1] & 0xFF) >> 7 : 0;
            out[i] = (byte) (((in[i] & 0xFF) << 1) | next);
        }
        if ((in[0] & 0x80) != 0) out[BLOCK_SIZE - 1] ^= (byte) 0x87;
        return out;
    }
}
