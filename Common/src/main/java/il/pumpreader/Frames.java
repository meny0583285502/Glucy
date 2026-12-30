package il.pumpreader;

import java.io.ByteArrayOutputStream;

/** Joins decrypted fragments: 20-byte fragments continue, a shorter one ends the frame. */
final class Frames {
    private final ByteArrayOutputStream buf = new ByteArrayOutputStream();

    byte[] offer(byte[] part) throws Codec.Bad {
        if (part.length == 0) return null;
        buf.write(part, 0, part.length);
        if (buf.size() > 512) throw new Codec.Bad("frame too long");
        return part.length < 20 ? flush() : null;
    }

    byte[] flush() {
        if (buf.size() == 0) return null;
        byte[] r = buf.toByteArray();
        buf.reset();
        return r;
    }
}
