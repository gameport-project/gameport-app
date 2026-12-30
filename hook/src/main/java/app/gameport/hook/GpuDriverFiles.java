package app.gameport.hook;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;

/**
 * The files of the Vulkan driver a player chose for the game, in the game's private files, and the way back when a game does not start with it. The layer writes "trying" before it opens the
 * driver and removes it once the game has shown its images; a game that died in between leaves it, and this choice is then not used again. A new choice made in GamePort has another key, and
 * is tried. The choice is kept, so that a game started while GamePort cannot be reached runs as it did.
 */
public final class GpuDriverFiles {
    /** Gives the content of one of the driver's files, from GamePort. */
    public interface Source {
        InputStream open(String id, String name) throws IOException;
    }

    /** Whether a process of the game still runs. */
    public interface Processes {
        boolean alive(int pid);
        /** Whether the ended process [pid] ended badly; a game the player or the system closed says nothing against the driver. */
        default boolean crashed(int pid) { return true; }
    }

    /** What the player chose: the driver, the key of this choice, and its files as "name:sha256", the driver's library first. */
    public static final class Choice {
        public final String id;
        public final String key;
        /** The settings the driver is started with, empty for none. */
        public final String debug;
        /** What the games' layer does for this driver, empty for nothing. */
        public final String quirks;
        public final String[] files;

        public Choice(String id, String key, String debug, String quirks, String[] files) {
            this.quirks = quirks;
            this.id = id;
            this.key = key;
            this.debug = debug;
            this.files = files;
        }
    }

    private static final String KEPT = "choice";
    /** The folder of the two helper libraries, beside the drivers'. */
    private static final String HOOKS = "hooks";

    private final File folder;

    public GpuDriverFiles(File folder) {
        this.folder = folder;
    }

    public File hooks() {
        return new File(folder, HOOKS);
    }

    /** Keeps the choice GamePort just gave; null for the device's own driver. */
    public void keep(Choice choice) throws IOException {
        File kept = new File(folder, KEPT);
        if (choice == null) {
            kept.delete();
            return;
        }
        StringBuilder text = new StringBuilder(choice.id).append('\n').append(choice.key).append('\n').append(choice.debug).append('\n').append(choice.quirks).append('\n');
        for (String file : choice.files) text.append(file).append('\n');
        write(kept, text.toString());
    }

    /** The choice GamePort gave last, null when it was the device's own driver. */
    public Choice kept() {
        List<String> lines = lines(new File(folder, KEPT));
        if (lines.size() < 5) return null;
        return new Choice(lines.get(0), lines.get(1), lines.get(2), lines.get(3), lines.subList(4, lines.size()).toArray(new String[0]));
    }

    /**
     * Whether [choice] failed to start the game before, the last start included: then the device's driver is used. What the last run said it used is taken away, so that what is read
     * next is of this run.
     */
    public boolean failed(Choice choice, int ownPid, Processes processes) throws IOException {
        new File(folder, "used").delete();
        File trying = new File(folder, "trying");
        List<String> tried = lines(trying);
        if (!tried.isEmpty()) {
            String[] parts = tried.get(0).split(" ");
            int pid = parts.length == 2 ? number(parts[1]) : 0;
            // Another process of the game that is starting now is not a failure.
            if (pid == ownPid || !processes.alive(pid)) {
                if (pid == ownPid || processes.crashed(pid)) write(new File(folder, "failed"), parts[0] + "\n");
                trying.delete();
            }
        }
        List<String> failed = lines(new File(folder, "failed"));
        return !failed.isEmpty() && failed.get(0).equals(choice.key);
    }

    /** Places the files of [choice], each checked against its checksum, and returns the driver's library. */
    public File place(Choice choice, Source source) throws IOException {
        File driver = null;
        for (String file : choice.files) {
            int colon = file.lastIndexOf(':');
            String name = colon < 0 ? "" : file.substring(0, colon);
            if (!name.matches("[A-Za-z0-9_][A-Za-z0-9_.\\-]*") || !choice.id.matches("[a-z0-9][a-z0-9.\\-]*")) throw new IOException("not a driver file: " + file);
            String sha256 = file.substring(colon + 1);
            File target = new File(driver == null ? new File(folder, choice.id) : hooks(), name);
            if (driver == null) driver = target;
            if (target.isFile() && sha256.equals(sha256(target))) continue;
            File parent = target.getParentFile();
            if (!parent.isDirectory() && !parent.mkdirs()) throw new IOException("cannot make " + parent.getName());
            File part = new File(parent, name + ".part");
            part.delete();
            try (InputStream in = source.open(choice.id, name); OutputStream out = new FileOutputStream(part)) {
                if (in == null) throw new IOException("GamePort did not give " + name);
                byte[] buffer = new byte[64 * 1024];
                for (int read = in.read(buffer); read >= 0; read = in.read(buffer)) out.write(buffer, 0, read);
            }
            if (!sha256.equals(sha256(part))) {
                part.delete();
                throw new IOException("the checksum of " + name + " is not the expected one");
            }
            part.setReadOnly();
            if (!part.renameTo(target)) throw new IOException("cannot place " + name);
        }
        if (driver == null) throw new IOException("no driver file");
        return driver;
    }

    /** What the layer wrote of the driver the game renders with, empty before it did. */
    public String used() {
        StringBuilder text = new StringBuilder();
        for (String line : lines(new File(folder, "used"))) text.append(line).append('\n');
        return text.toString();
    }

    private static int number(String text) {
        try {
            return Integer.parseInt(text.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static List<String> lines(File file) {
        List<String> lines = new ArrayList<>();
        if (!file.isFile()) return lines;
        try (BufferedReader in = new BufferedReader(new InputStreamReader(new FileInputStream(file), "UTF-8"))) {
            for (String line = in.readLine(); line != null; line = in.readLine()) lines.add(line);
        } catch (IOException e) {
            lines.clear();
        }
        return lines;
    }

    private void write(File file, String text) throws IOException {
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("cannot make the driver folder");
        try (Writer out = new OutputStreamWriter(new FileOutputStream(file), "UTF-8")) {
            out.write(text);
        }
    }

    static String sha256(File file) throws IOException {
        try (InputStream in = new FileInputStream(file)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[64 * 1024];
            for (int read = in.read(buffer); read >= 0; read = in.read(buffer)) digest.update(buffer, 0, read);
            StringBuilder hex = new StringBuilder();
            for (byte b : digest.digest()) hex.append(String.format("%02x", b & 0xff));
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
    }
}
