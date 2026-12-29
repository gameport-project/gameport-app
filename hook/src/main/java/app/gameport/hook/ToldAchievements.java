package app.gameport.hook;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Which achievements of the game's record GamePort was told of, kept from one run to the next: one unlocked just before the game or GamePort was stopped is told at the next occasion instead
 * of being taken for an old one. What is in the record the first time it is looked at is taken as known, since nothing says when or for whom it was unlocked, and so is what comes
 * from the Steam account: only what the game was seen to unlock is ever told.
 */
final class ToldAchievements {
    private static final String HEAD = "told 1 ";
    private static final String END = "end";

    private final File file;
    /** The account the game plays with: a record of another one says nothing here. */
    private final String owner;
    /** Known without being written down: what GamePort put in the game when it was patched. */
    private final Set<String> given = new HashSet<>();
    private final Set<String> told = new LinkedHashSet<>();
    private final Set<String> left = new HashSet<>();
    private boolean begun;

    ToldAchievements(File file, String owner, Collection<String> given) {
        this.file = file;
        this.owner = owner == null ? "" : owner.trim();
        this.given.addAll(given);
    }

    synchronized boolean begun() {
        return begun;
    }

    /** [record]: what the record holds as this run finds it, before the game or GamePort adds anything. */
    synchronized void begin(Collection<String> record) {
        if (begun) return;
        begun = true;
        Set<String> kept = read();
        if (kept == null) {
            told.addAll(record);
            write();
            return;
        }
        told.addAll(kept);
        for (String name : record) if (!told.contains(name) && !given.contains(name)) left.add(name);
    }

    /** These are not to be told: GamePort told them, or was told. Written down before it returns. */
    synchronized void known(Collection<String> names) {
        if (told.addAll(names) && begun) write();
        left.removeAll(names);
    }

    /** What of [record] GamePort has not been told. */
    synchronized List<String> untold(Collection<String> record) {
        List<String> names = new ArrayList<>();
        if (!begun) return names;
        for (String name : record) if (!told.contains(name) && !given.contains(name)) names.add(name);
        return names;
    }

    /** True for one unlocked in an earlier run, whose telling was cut. */
    synchronized boolean isLeft(String name) {
        return left.contains(name);
    }

    /** Null when there is nothing to go by: no file, a broken one, or one of another account. */
    private Set<String> read() {
        try {
            if (!file.isFile()) return null;
            List<String> lines = new ArrayList<>(Arrays.asList(new String(Files.readAllBytes(file.toPath()), "UTF-8").split("\n")));
            if (lines.size() < 2 || !lines.get(0).equals(HEAD + owner) || !lines.get(lines.size() - 1).equals(END)) return null;
            Set<String> names = new LinkedHashSet<>();
            for (String line : lines.subList(1, lines.size() - 1)) names.add(URLDecoder.decode(line, "UTF-8"));
            return names;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private void write() {
        try {
            StringBuilder text = new StringBuilder(HEAD).append(owner).append('\n');
            for (String name : told) text.append(URLEncoder.encode(name, "UTF-8")).append('\n');
            text.append(END);
            File parent = file.getParentFile();
            if (parent != null) parent.mkdirs();
            File part = new File(file.getPath() + ".part");
            try (FileOutputStream out = new FileOutputStream(part)) {
                out.write(text.toString().getBytes("UTF-8"));
            }
            if (!part.renameTo(file)) part.delete();
        } catch (IOException e) {
            // Kept for this run only: at worst GamePort is told again of what it already sent, which changes nothing on Steam.
        }
    }
}
