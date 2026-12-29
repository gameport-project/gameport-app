package app.gameport.hook;

import java.io.ByteArrayOutputStream;

/**
 * Android's tombstone (the protobuf of a native crash) without the pieces of memory it holds, for a run that had the session of the Steam account in its memory: what remains says where the game
 * stopped. Only the fields named here are kept (their numbers are those of Android's `tombstone.proto`): no copy of the memory, no register, no line of the log, none of the
 * free data a process adds to its crash (the crash details). A trace that cannot be read
 * through is given up whole.
 */
public final class TombstoneFilter {
    private static final int SIGNAL = 10, THREADS = 16, LOG_BUFFERS = 18, CRASH_DETAILS = 21;
    private static final int LAST_KNOWN = 22;

    private TombstoneFilter() {}

    /** The tombstone without memory, or null when [bytes] cannot be read as one. */
    public static byte[] withoutMemory(byte[] bytes) {
        try {
            return message(bytes, Kind.TOMBSTONE);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private enum Kind { TOMBSTONE, SIGNAL, THREAD_ENTRY, THREAD }

    private static boolean keeps(Kind kind, int field) {
        switch (kind) {
            case TOMBSTONE: return field <= LAST_KNOWN && field != LOG_BUFFERS && field != CRASH_DETAILS;
            // Up to the fault address: after it comes the memory around it.
            case SIGNAL: return field <= 9;
            // The number of the thread, then the thread.
            case THREAD_ENTRY: return field <= 2;
            // Its number, its name, its call stack and what is said of it: not its registers (3) nor its memory (5).
            default: return field == 1 || field == 2 || field == 4 || field == 7 || field == 9;
        }
    }

    private static byte[] message(byte[] data, Kind kind) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(data.length);
        int[] at = {0};
        while (at[0] < data.length) {
            long key = varint(data, at);
            int field = (int) (key >>> 3), wire = (int) (key & 7);
            if (field == 0) throw new IllegalArgumentException("not a tombstone");
            byte[] value = null;
            long number = 0;
            int from = at[0];
            if (wire == 0) {
                number = varint(data, at);
            } else if (wire == 1) {
                at[0] += 8;
            } else if (wire == 5) {
                at[0] += 4;
            } else if (wire == 2) {
                long length = varint(data, at);
                if (length < 0 || length > data.length - at[0]) throw new IllegalArgumentException("cut");
                value = java.util.Arrays.copyOfRange(data, at[0], at[0] + (int) length);
                at[0] += (int) length;
            } else {
                throw new IllegalArgumentException("not a tombstone");
            }
            if (at[0] > data.length) throw new IllegalArgumentException("cut");
            if (!keeps(kind, field)) continue;
            write(out, key);
            if (wire == 0) {
                write(out, number);
            } else if (wire == 2) {
                if (kind == Kind.TOMBSTONE && field == SIGNAL) value = message(value, Kind.SIGNAL);
                else if (kind == Kind.TOMBSTONE && field == THREADS) value = message(value, Kind.THREAD_ENTRY);
                else if (kind == Kind.THREAD_ENTRY && field == 2) value = message(value, Kind.THREAD);
                write(out, value.length);
                out.write(value, 0, value.length);
            } else {
                out.write(data, from, at[0] - from);
            }
        }
        return out.toByteArray();
    }

    private static long varint(byte[] data, int[] at) {
        long result = 0;
        for (int shift = 0; shift < 64; shift += 7) {
            if (at[0] >= data.length) throw new IllegalArgumentException("cut");
            byte b = data[at[0]++];
            result |= (long) (b & 0x7f) << shift;
            if ((b & 0x80) == 0) return result;
        }
        throw new IllegalArgumentException("not a number");
    }

    private static void write(ByteArrayOutputStream out, long value) {
        while ((value & ~0x7fL) != 0) {
            out.write((int) ((value & 0x7f) | 0x80));
            value >>>= 7;
        }
        out.write((int) value);
    }
}
