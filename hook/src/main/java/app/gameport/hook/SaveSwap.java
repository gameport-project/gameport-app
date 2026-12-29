package app.gameport.hook;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;

/**
 * Puts a whole set of downloaded saves in the place of the ones of the device, or none of them. The files are first gathered in a folder of GamePort's own, then what is about to be done is
 * written down, then done: a process that ends in the middle leaves a note, and the next start finishes the work before anything reads the saves. When a file cannot be put in place, or the
 * downloaded files are not whole any more, what was done is undone; when even that fails (a full storage), the note is kept and it is tried again at the next start. A file that is neither the old save nor the new one was written by the game since: nothing is touched then.
 */
final class SaveSwap {
    /** What a file of a save being written is called; never a save (see {@link LocalScanner}). */
    static final String PART = ".gpdl";

    private static final String REDO = "redo";
    private static final String UNDO = "undo";
    private static final String END = "end";
    /** The content of a file that is not there. */
    private static final String NONE = "";

    private static final class Step {
        File target;
        /** The SHA-1 of what was there and of what is to be there, [NONE] for no file. */
        String before;
        String wanted;
        long beforeTime;
        long wantedTime;
        File backup;
        /** The downloaded file, null for a removal. */
        File staged;
    }

    private final File folder;
    private final File note;
    private final List<Step> steps = new ArrayList<>();
    /** Called before each change on the storage; a test ends the process there. */
    Runnable moment = new Runnable() {
        @Override public void run() { }
    };

    SaveSwap(File folder) {
        this.folder = folder;
        this.note = new File(folder, "swap");
    }

    /** True while a note says that saves are still to be put right. */
    boolean pending() {
        return note.isFile();
    }

    /** An empty folder for the files of a new download. Never over one that is still to be put right: its note and its files are what does it. */
    void prepare() throws IOException {
        if (pending()) throw new IOException("an earlier download of saves is still to be put right, at the next start");
        clear();
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("no folder for the download");
    }

    /** Where the file number [index] of the download goes. */
    File staged(int index) {
        return new File(folder, "file" + index);
    }

    /** [staged] is to be in the place of [target], whose present content goes to [backup]. */
    void replace(File target, File staged, String wanted, long time, File backup) throws IOException {
        add(target, staged, wanted, time, backup);
    }

    /** [target] is to be gone, its content kept in [backup]. */
    void remove(File target, File backup) throws IOException {
        add(target, null, NONE, 0L, backup);
    }

    private void add(File target, File staged, String wanted, long time, File backup) throws IOException {
        Step step = new Step();
        step.target = target;
        step.staged = staged;
        step.wanted = wanted;
        step.wantedTime = time;
        step.before = content(target);
        step.beforeTime = target.lastModified();
        step.backup = free(backup, step.before);
        steps.add(step);
    }

    /** A backup never takes the place of another one. */
    private static File free(File backup, String content) throws IOException {
        File free = backup;
        for (int i = 2; free.exists() && !content(free).equals(content); i++) free = new File(backup.getPath() + "." + i);
        return free;
    }

    /** Does it all. When it fails, the saves are as they were, and the exception says why; when they could not be put back, it says that too. */
    void run() throws IOException {
        try {
            write(REDO);
            for (Step step : steps) apply(step);
        } catch (IOException | RuntimeException e) {
            if (undo()) throw e;
            throw new IOException((pending() ? "the saves could not be put back as they were, it is tried again at the next start" : "the saves could not all be put back, the earlier ones are in the backup folder")
                    + " (" + e.getMessage() + ")", e);
        } catch (Error e) {
            undo();
            throw e;
        }
        clear();
    }

    /**
     * Finishes what a process that ended in the middle left, before anything reads the saves. Returns a line for the log, null when there was nothing to finish.
     */
    String recover() {
        String state;
        try {
            state = read();
        } catch (IOException e) {
            return "the note of a download of saves that was cut could not be read, it is read again at the next start: " + e;
        }
        if (state == null) {
            // Not written down: the download had not come to its end, and no save was touched.
            clear();
            return null;
        }
        try {
            for (Step step : steps) new File(step.target.getPath() + PART).delete();
            for (Step step : steps) {
                String now = content(step.target);
                if (!now.equals(step.before) && !now.equals(step.wanted)) {
                    clear();
                    return "a download of saves was cut, and the game wrote its saves since: they are left as they are, the earlier ones are in the backup folder";
                }
            }
            if (REDO.equals(state) && whole()) {
                for (Step step : steps) apply(step);
                clear();
                return "a download of saves that was cut is finished (" + steps.size() + " file(s))";
            }
        } catch (IOException e) {
            // Undone below.
        }
        if (undo()) return "a download of saves that was cut is undone: the saves are as they were";
        return pending() ? "a download of saves that was cut could not be undone yet, it is tried again at the next start: the earlier ones are in the backup folder"
                : "a download of saves that was cut could not be undone: the earlier ones are in the backup folder";
    }

    private boolean whole() throws IOException {
        for (Step step : steps) if (step.staged != null && !content(step.staged).equals(step.wanted)) return false;
        return true;
    }

    /** Can be done again when it was already done, wholly or in part. */
    private void apply(Step step) throws IOException {
        String now = content(step.target);
        if (now.equals(step.wanted)) {
            // The date Steam holds, so that it is not taken for what the game wrote.
            if (step.staged != null && step.wantedTime > 0) step.target.setLastModified(step.wantedTime);
            return;
        }
        if (!now.equals(step.before)) throw new IOException("the save changed meanwhile: " + step.target.getName());
        // The copy first, then the new file in one move: the place is never empty.
        if (!now.equals(NONE) && !content(step.backup).equals(now)) place(step.target, step.backup, step.beforeTime);
        if (step.staged != null) {
            place(step.staged, step.target, step.wantedTime);
        } else {
            moment.run();
            if (!step.target.delete()) throw new IOException("could not remove " + step.target.getName());
        }
    }

    /** False when a save could not be put back. The note stays when another try can do it (a storage that refuses to write), not when the earlier save is nowhere to be found. */
    private boolean undo() {
        boolean done = true;
        boolean later = false;
        try {
            write(UNDO);
        } catch (IOException e) {
            // Undone all the same: only an end of the process now would leave it to be finished as before.
        }
        for (Step step : steps) {
            try {
                String now = content(step.target);
                // What is neither the old save nor the new one is the game's.
                if (now.equals(step.before) || !now.equals(step.wanted)) continue;
                if (step.before.equals(NONE)) {
                    moment.run();
                    if (!step.target.delete()) {
                        done = false;
                        later = true;
                    }
                } else if (content(step.backup).equals(step.before)) {
                    place(step.backup, step.target, step.beforeTime);
                } else {
                    done = false;
                }
            } catch (IOException e) {
                done = false;
                later = true;
            }
        }
        // What the game writes meanwhile is not touched by another try (see [recover]).
        if (!later) clear();
        return done;
    }

    /** A whole copy of [from] at [to], in one move once written. */
    private void place(File from, File to, long time) throws IOException {
        File parent = to.getParentFile();
        if (parent != null) parent.mkdirs();
        File part = new File(to.getPath() + PART);
        try {
            try (InputStream in = new FileInputStream(from); FileOutputStream out = new FileOutputStream(part)) {
                byte[] buffer = new byte[16 * 1024];
                int read;
                while ((read = in.read(buffer)) >= 0) out.write(buffer, 0, read);
                out.getFD().sync();
            }
            if (time > 0) part.setLastModified(time);
            moment.run();
            if (!part.renameTo(to)) throw new IOException("could not place " + to.getName());
        } catch (IOException e) {
            part.delete();
            throw e;
        }
        // Some storages give a file the time of its move.
        if (time > 0 && to.lastModified() != time) to.setLastModified(time);
    }

    private static String content(File file) throws IOException {
        return file.isFile() ? LocalScanner.sha1(file) : NONE;
    }

    private void write(String state) throws IOException {
        StringBuilder text = new StringBuilder(state).append('\n');
        for (Step step : steps) {
            text.append(encode(step.target.getPath())).append('\t').append(step.before).append('\t').append(step.wanted).append('\t').append(step.beforeTime).append('\t')
                    .append(step.wantedTime).append('\t').append(encode(step.backup.getPath())).append('\t').append(step.staged == null ? "" : step.staged.getName()).append('\n');
        }
        text.append(END).append('\n');
        moment.run();
        File part = new File(note.getPath() + PART);
        try (FileOutputStream out = new FileOutputStream(part)) {
            out.write(text.toString().getBytes("UTF-8"));
            out.getFD().sync();
        }
        if (!part.renameTo(note)) throw new IOException("the note of the download could not be written");
    }

    /** Fills [steps] from the note; null when there is none, or not a whole one. */
    private String read() throws IOException {
        steps.clear();
        if (!note.isFile()) return null;
        try (BufferedReader in = new BufferedReader(new InputStreamReader(new FileInputStream(note), "UTF-8"))) {
            String state = in.readLine();
            if (!REDO.equals(state) && !UNDO.equals(state)) return null;
            String line;
            while ((line = in.readLine()) != null) {
                if (END.equals(line)) return state;
                String[] p = line.split("\t", -1);
                Step step = new Step();
                step.target = new File(URLDecoder.decode(p[0], "UTF-8"));
                step.before = p[1];
                step.wanted = p[2];
                step.beforeTime = Long.parseLong(p[3]);
                step.wantedTime = Long.parseLong(p[4]);
                step.backup = new File(URLDecoder.decode(p[5], "UTF-8"));
                step.staged = p[6].isEmpty() ? null : new File(folder, p[6]);
                steps.add(step);
            }
        } catch (RuntimeException e) {
            // Not a note of this version.
        }
        steps.clear();
        return null;
    }

    private static String encode(String text) throws IOException {
        return URLEncoder.encode(text, "UTF-8");
    }

    /** The note goes first: without it, what is left of the folder is only a download that was not used. */
    void clear() {
        moment.run();
        note.delete();
        File[] files = folder.listFiles();
        if (files != null) for (File file : files) file.delete();
        folder.delete();
    }
}
