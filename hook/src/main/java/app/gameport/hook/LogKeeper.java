package app.gameport.hook;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Keeps the game's own system log on disk while it runs, in the game's own folder, so that a game ended at once by the system (no word to GamePort, no time to send anything) still leaves
 * its log: the run that follows hands it over. Nothing is cut where it matters: the first part of the run is kept in full in one file that stops growing when it is full, and the latest
 * part in two files taken in turn, so the end of the run (what came just before it stopped) is always there. A short run, the ones that fail at once, is whole.
 *
 * The voice lines of the Steam stand-in, which never stop coming, have two files of their own taken in turn, so that a long run does not fill the others with them.
 *
 * What the run before left is handed over once and then deleted; each run starts from empty files, so nothing piles up (one game never holds more than about 1.9 megabytes here).
 *
 * Nothing here may ever disturb the game: every step is guarded, and a failure is silent.
 */
final class LogKeeper {
    private static final long HEAD_BYTES = 800_000;
    private static final long TAIL_BYTES = 400_000;
    /** More than half an hour of voice lines in the two files together. */
    static final long VOICE_BYTES = 120_000;
    private static final int PREVIOUS_CHARS = 2_100_000;

    private final File head;
    private final File tailA;
    private final File tailB;
    private final File voiceA;
    private final File voiceB;
    private final File carried;
    private final Object lock = new Object();
    private FileOutputStream headOut;
    private FileOutputStream tailOut;
    private FileOutputStream voiceOut;
    private boolean writingA = true;
    private boolean voiceInA = true;
    private long voiceWritten;
    private long headWritten;
    private long tailWritten;
    private boolean headFull;
    private volatile String previous = "";

    LogKeeper(File folder) {
        folder.mkdirs();
        head = new File(folder, "logcat-head.txt");
        tailA = new File(folder, "logcat-tail-a.txt");
        tailB = new File(folder, "logcat-tail-b.txt");
        voiceA = new File(folder, "logcat-voice-a.txt");
        voiceB = new File(folder, "logcat-voice-b.txt");
        carried = new File(folder, "logcat-prev.txt");
        previous = takeOverTheRunBefore();
        try {
            headOut = new FileOutputStream(head, false);
            tailOut = new FileOutputStream(tailA, false);
            voiceOut = new FileOutputStream(voiceA, false);
        } catch (Throwable ignored) {
            // No file: the log still goes to GamePort from memory.
        }
    }

    /** What the run before kept (start, then the end in the order it was written), added after what an earlier run left that was never handed over. */
    private String takeOverTheRunBefore() {
        try {
            String text = read(carried) + read(head);
            String voice = readInOrder(voiceA, voiceB);
            if (!voice.isEmpty()) text += "\n----- (the latest lines about the voice) -----\n" + voice;
            String ends = readInOrder(tailA, tailB);
            if (!ends.isEmpty()) text += "\n----- (the middle of a long run is not kept) -----\n" + ends;
            head.delete();
            tailA.delete();
            tailB.delete();
            voiceA.delete();
            voiceB.delete();
            if (text.trim().isEmpty()) return "";
            if (text.length() > PREVIOUS_CHARS) text = text.substring(text.length() - PREVIOUS_CHARS);
            write(carried, text);
            return text;
        } catch (Throwable t) {
            return "";
        }
    }

    /** Two files taken in turn: the one written last is the newest, the other one holds the part before it. */
    private static String readInOrder(File a, File b) {
        return a.lastModified() <= b.lastModified() ? read(a) + read(b) : read(b) + read(a);
    }

    /** What the run before left, not handed over yet, or empty. */
    String previous() {
        return previous;
    }

    /** GamePort took it: it is not kept any more, and not sent again. */
    void previousHandedOver() {
        previous = "";
        try {
            carried.delete();
        } catch (Throwable ignored) {
            // kept for the next try
        }
    }

    /** One line of the game's log, as it was read. */
    void add(String line) {
        try {
            byte[] bytes = (line + "\n").getBytes(StandardCharsets.UTF_8);
            synchronized (lock) {
                if (StreamDigest.isVoice(line)) {
                    if (voiceOut == null) return;
                    voiceOut.write(bytes);
                    voiceWritten += bytes.length;
                    if (voiceWritten >= VOICE_BYTES) {
                        voiceOut.close();
                        voiceInA = !voiceInA;
                        voiceOut = new FileOutputStream(voiceInA ? voiceA : voiceB, false);
                        voiceWritten = 0;
                    }
                    return;
                }
                if (!headFull && headOut != null) {
                    headOut.write(bytes);
                    headWritten += bytes.length;
                    if (headWritten >= HEAD_BYTES) {
                        headFull = true;
                        headOut.close();
                        headOut = null;
                    }
                    return;
                }
                if (tailOut == null) return;
                tailOut.write(bytes);
                tailWritten += bytes.length;
                if (tailWritten >= TAIL_BYTES) {
                    // Turn to the other file, which starts again from empty.
                    tailOut.close();
                    writingA = !writingA;
                    tailOut = new FileOutputStream(writingA ? tailA : tailB, false);
                    tailWritten = 0;
                }
            }
        } catch (Throwable ignored) {
            // The log is lost for the next run, nothing more.
        }
    }

    private static String read(File f) {
        try {
            if (!f.isFile()) return "";
            byte[] data = new byte[(int) Math.min(f.length(), 3_000_000)];
            try (FileInputStream in = new FileInputStream(f)) {
                int total = 0;
                int n;
                while (total < data.length && (n = in.read(data, total, data.length - total)) > 0) total += n;
                return new String(data, 0, total, StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            return "";
        }
    }

    private static void write(File f, String text) throws IOException {
        try (FileOutputStream out = new FileOutputStream(f, false)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        }
    }
}
