package app.gameport.hook;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import org.junit.Test;

public class TombstoneFilterTest {
    private static byte[] varint(long value) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        while ((value & ~0x7fL) != 0) {
            out.write((int) ((value & 0x7f) | 0x80));
            value >>>= 7;
        }
        out.write((int) value);
        return out.toByteArray();
    }

    private static byte[] join(byte[]... parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] part : parts) out.write(part, 0, part.length);
        return out.toByteArray();
    }

    private static byte[] number(int field, long value) {
        return join(varint((long) field << 3), varint(value));
    }

    private static byte[] bytes(int field, byte[] body) {
        return join(varint(((long) field << 3) | 2), varint(body.length), body);
    }

    private static byte[] text(int field, String value) {
        return bytes(field, value.getBytes(StandardCharsets.UTF_8));
    }

    private static byte[] tombstone(boolean withMemory) {
        byte[] thread = join(number(1, 9), text(2, "GameThread"), bytes(4, text(6, "/lib/libgame.so")),
                withMemory ? bytes(3, text(1, "SECRETREG")) : new byte[0], withMemory ? bytes(5, text(3, "SECRETMEMORY")) : new byte[0]);
        byte[] signal = join(number(1, 11), number(9, 16), withMemory ? bytes(10, text(3, "SECRETAROUND")) : new byte[0]);
        return join(number(6, 9), bytes(10, signal), bytes(16, join(number(1, 9), bytes(2, thread))), withMemory ? bytes(18, text(1, "SECRETLOG")) : new byte[0], withMemory ? bytes(21, text(2, "SECRETDETAIL")) : new byte[0]);
    }

    @Test
    public void memoryRegistersAndLogAreTakenOut() {
        byte[] kept = TombstoneFilter.withoutMemory(tombstone(true));
        assertArrayEquals(tombstone(false), kept);
        String text = new String(kept, StandardCharsets.UTF_8);
        assertFalse(text.contains("SECRET"));
        assertTrue(text.contains("libgame.so"));
    }

    @Test
    public void whatCannotBeReadThroughIsGivenUpWhole() {
        byte[] whole = tombstone(true);
        assertNull(TombstoneFilter.withoutMemory(java.util.Arrays.copyOf(whole, whole.length - 3)));
        assertNull(TombstoneFilter.withoutMemory(new byte[] {(byte) 0xff}));
    }
}
