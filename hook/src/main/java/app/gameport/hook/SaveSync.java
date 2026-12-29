package app.gameport.hook;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Syncs a game's saves with Steam Cloud through GamePort. It never overwrites a save without
 * keeping the old one: files it replaces or deletes are first moved to a timestamped backup folder.
 */
final class SaveSync {
    interface Log {
        void info(String message);
    }

    private final SaveRoots roots;
    private final File backupRoot;
    /** Where a download is gathered before any save is touched. In the backup folder, which is never read as saves. */
    private final File incoming;
    private final GamePortLink link;
    private final Log log;
    private final long conflictWaitMs;
    // How the saves were the last time they were all sent (or found identical to the cloud), the last time GamePort was told what they are,
    // and the last look. A save is sent when it differs from the first, once it has stopped changing.
    private String lastSyncedSignature = "";
    /** When this process began: what the game wrote after it is what tells where it keeps its saves. */
    private final long startedAt = System.currentTimeMillis();
    private String lastReportedSignature = "";
    private String lastScannedSignature = "";
    private String stableSignature = "";
    private String attemptedSignature = "";
    private String blockedSignature = "";
    private long attemptedAt;
    // The folders to look at, known after a sync began once.
    private List<SaveRule> knownRules;

    SaveSync(File root, File backupRoot, GamePortLink link, Log log, long conflictWaitMs) {
        this(new SaveRoots(root), backupRoot, link, log, conflictWaitMs);
    }

    SaveSync(SaveRoots roots, File backupRoot, GamePortLink link, Log log, long conflictWaitMs) {
        this.roots = roots;
        this.backupRoot = backupRoot;
        this.incoming = new File(backupRoot, ".incoming");
        this.link = link;
        this.log = log;
        this.conflictWaitMs = conflictWaitMs;
    }

    /** Before the game reads its saves: bring the cloud's newer files down, or ask about a conflict. */
    synchronized void syncAtLaunch() {
        run(true);
    }

    /** While playing or on exit: send local changes up. Never downloads, so it cannot disturb a running game. */
    synchronized void uploadIfChanged() {
        run(false);
    }

    /**
     * The same, looking at Steam Cloud to the end even when nothing changed since the last send: GamePort is about to remove this copy and needs to know what Steam holds of it, which
     * only a whole look tells.
     */
    synchronized void uploadAndLook() {
        alwaysLook = true;
        try {
            run(false);
        } finally {
            alwaysLook = false;
        }
    }

    private boolean alwaysLook;

    /**
     * GamePort's errand in the game's process. [running]: the game is being played or left open, so it sends its own saves, once they have stopped changing (see [poll]): a GamePort
     * that was just started again knows nothing of it, and sending here could take a save being written.
     */
    void errand(boolean look, boolean running) {
        if (look) uploadAndLook();
        else if (!running) uploadIfChanged();
    }

    /** How long before a send that did not go through is tried again while the game is played. */
    static final long RETRY_AFTER_MS = 60_000;

    /**
     * Looks at the saves without asking Steam anything and tells GamePort what they are, so what it shows is true. True when something
     * differs from what was last sent.
     */
    synchronized boolean reportLocal() {
        if (knownRules == null) return false;
        try {
            // Where the game really writes may not be where Steam says: it is looked at, and what is seen is used from then on.
            String learnt = roots.observe(knownRules, startedAt);
            if (learnt != null) log.info(learnt);
            List<LocalFile> files = new LocalScanner(roots).scan(knownRules);
            lastScannedSignature = signature(files);
            if (!lastScannedSignature.equals(lastReportedSignature)) {
                try {
                    link.observe(files);
                    lastReportedSignature = lastScannedSignature;
                } catch (IOException e) {
                    // Told at the next look. What is to be sent is still to be sent.
                    log.info("could not tell GamePort what the saves are: " + e);
                }
            }
        } catch (IOException e) {
            log.info("could not look at the saves: " + e);
            return false;
        }
        return !lastScannedSignature.equals(lastSyncedSignature);
    }

    /**
     * Called every few seconds while the game runs. A save is sent while the game is played, not only when it ends: it goes once it has
     * stayed the same for a whole look, so a file still being written is left alone, and again after a minute if it did not go through.
     */
    synchronized void poll(long now) {
        if (knownRules == null) {
            // No sync has been able to begin yet (no connection at launch): try again now and then.
            if (now - attemptedAt >= RETRY_AFTER_MS) {
                attemptedAt = now;
                run(false);
            }
            return;
        }
        if (!reportLocal()) {
            stableSignature = "";
            return;
        }
        String signature = lastScannedSignature;
        if (signature.equals(blockedSignature)) return;
        if (!signature.equals(stableSignature)) {
            stableSignature = signature;
            return;
        }
        if (signature.equals(attemptedSignature) && now - attemptedAt < RETRY_AFTER_MS) return;
        attemptedSignature = signature;
        attemptedAt = now;
        run(false);
    }

    /**
     * The last look before the game goes (it left the screen, or is ending): GamePort is told what the saves are and they are sent if they
     * were not. True when nothing is left to send.
     */
    synchronized boolean flush() {
        if (knownRules != null && !reportLocal()) return true;
        run(false);
        return knownRules != null && !reportLocal();
    }

    private void run(boolean launch) {
        finishCutDownload();
        currentBackup = null;
        // GamePort may want more than one look at Steam Cloud (the Windows saves, then the Android ones). Each is a whole sync of its own.
        int pass = 0;
        boolean again = true;
        while (true) {
            int result = runPass(launch, pass);
            if (result == NEXT) {
                pass++;
            } else if (result == CUT && again) {
                // GamePort was stopped in the middle, most likely. The call starts it again, and the look is made afresh from what Steam holds now: nothing of the cut one is
                // carried over, so a save that changed on Steam meanwhile is seen as such. Once only: the end of a game waits for this.
                again = false;
                log.info("the sync was cut, tried once more");
            } else {
                return;
            }
        }
    }

    private boolean lookedForCutDownload;

    /** A process that ended while it put downloaded saves in place left it half done: finished (or undone) before anything looks at the saves. Once in a run. */
    private void finishCutDownload() {
        // One that could not be done stays for the next start: the game may be running by now.
        if (lookedForCutDownload) return;
        lookedForCutDownload = true;
        String done = new SaveSwap(incoming).recover();
        if (done != null) log.info(done);
    }

    private static final int FAILED = 0;
    private static final int NEXT = 1;
    private static final int DONE = 2;
    /** The look did not come to an answer: GamePort was stopped while it was made. */
    private static final int CUT = 3;

    /** One look at Steam Cloud. */
    private int runPass(boolean launch, int pass) {
        try {
            GamePortLink.Begin begin = link.begin(launch, pass);
            if (!"READY".equals(begin.status)) {
                log.info("sync skipped: " + begin.status);
                return FAILED;
            }
            knownRules = begin.rules;
            LocalScanner scanner = new LocalScanner(roots);
            List<LocalFile> files = scanner.scan(begin.rules);
            String signature = signature(files);
            if (!launch && !alwaysLook && pass == 0 && signature.equals(lastSyncedSignature)) return DONE;

            GamePortLink.Plan plan = link.plan(files, null);
            log.info("plan: " + plan.action);
            if ("CONFLICT".equals(plan.action)) {
                if (!launch) {
                    // Both sides changed: the player decides at the next start, not while playing, and it is not asked again for the same saves.
                    blockedSignature = signature;
                    return FAILED;
                }
                plan = resolveConflict(scanner, begin.rules);
                if (plan == null) return FAILED;
            }
            if ("DOWNLOAD".equals(plan.action)) {
                if (!launch) return FAILED;
                applyDownload(plan, scanner, begin.rules);
            } else if ("UPLOAD".equals(plan.action)) {
                // A send that did not go through leaves the saves as not sent, so it is tried again.
                if (!applyUpload(plan)) return FAILED;
            }
            if (begin.more) return NEXT;
            lastSyncedSignature = signature(scanner.scan(begin.rules));
            return DONE;
        } catch (Exception e) {
            log.info("sync failed: " + e);
            // Only a GamePort that was stopped is worth another try at once: a file that does not match or that Steam does not give would be downloaded twice.
            if (!Again.wentAway(e)) return FAILED;
            // A GamePort that was started again does not know what it was last told.
            lastReportedSignature = "";
            return CUT;
        } finally {
            link.end();
        }
    }

    /**
     * Moves every save of this device, in either place the game may keep them, to the backup folder: nothing is removed for good, and nothing is
     * asked of Steam. Asked by GamePort, with the game not running. Returns how many files were put aside.
     */
    synchronized int putLocalSavesAside(List<SaveRule> rules) throws IOException {
        finishCutDownload();
        List<LocalFile> files = new LocalScanner(roots).scan(rules);
        int moved = 0;
        currentBackup = null;
        for (LocalFile file : files) {
            File here = roots.resolve(file.rel);
            if (here.exists()) {
                moveToBackup(here, file.rel);
                moved++;
            }
            File there = roots.counterpart(file.rel);
            if (there != null && there.exists()) moveToBackup(there, file.rel + ".other-place");
        }
        // What the sync last agreed on no longer holds: the next look at the saves starts afresh.
        lastSyncedSignature = "";
        lastScannedSignature = "";
        lastReportedSignature = "";
        // Nor does a download left to be finished: it would bring back what was just put aside.
        new SaveSwap(incoming).clear();
        log.info("put " + moved + " save file(s) of this device aside in the backup folder");
        return moved;
    }

    /** Asks the player and waits; returns the plan for the side they chose, or null if they did not answer. */
    private GamePortLink.Plan resolveConflict(LocalScanner scanner, List<SaveRule> rules) throws IOException {
        link.showConflict();
        long deadline = System.currentTimeMillis() + conflictWaitMs;
        while (System.currentTimeMillis() < deadline) {
            String choice = link.conflictChoice();
            if ("LOCAL".equals(choice)) return link.plan(scanner.scan(rules), "local");
            if ("LATER".equals(choice)) {
                log.info("the player will decide later; saves left as they are");
                return null;
            }
            if ("CLOUD".equals(choice)) {
                backUpLocal(scanner.scan(rules));
                return link.plan(scanner.scan(rules), "cloud");
            }
            try {
                Thread.sleep(300);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return null;
            }
        }
        log.info("no answer to the conflict; saves left as they are");
        return null;
    }

    /** The whole download first, away from the saves, then all of it in place, or nothing (see {@link SaveSwap}). */
    private void applyDownload(GamePortLink.Plan plan, LocalScanner scanner, List<SaveRule> rules) throws IOException {
        SaveSwap swap = new SaveSwap(incoming);
        swap.prepare();
        try {
            for (int i = 0; i < plan.downloads.size(); i++) {
                GamePortLink.Download download = plan.downloads.get(i);
                File staged = swap.staged(i);
                try (InputStream in = link.fetch(download.cloudName); OutputStream out = new FileOutputStream(staged)) {
                    copy(in, out);
                }
                if (!LocalScanner.sha1(staged).equals(download.sha1)) throw new IOException("downloaded file does not match: " + download.rel);
                swap.replace(roots.resolve(download.rel), staged, download.sha1, download.timestamp, backupOf(download.rel));
                // While it is not known where the game looks for its saves, they are put in both places: it finds them either way.
                // What is in the second place is a save of the game too (it may be the one it really writes): it is put aside before the cloud's replaces it.
                File other = roots.alternate(download.rel);
                if (other != null) swap.replace(other, staged, download.sha1, download.timestamp, backupOf(download.rel + ".other-place"));
            }
            for (String rel : plan.deleteLocal) {
                swap.remove(roots.resolve(rel), backupOf(rel));
                File other = roots.alternate(rel);
                if (other != null) swap.remove(other, backupOf(rel + ".other-place"));
            }
        } catch (IOException | RuntimeException e) {
            // No save was touched.
            swap.clear();
            throw e;
        }
        swap.run();
        link.acknowledge(scanner.scan(rules));
        log.info("downloaded " + plan.downloads.size() + " file(s), removed " + plan.deleteLocal.size());
    }

    private File backupOf(String rel) {
        return new File(backupDir(), shortPath(rel));
    }

    private boolean applyUpload(GamePortLink.Plan plan) throws IOException {
        for (String rel : plan.uploads) {
            try (InputStream in = new java.io.FileInputStream(roots.resolve(rel)); OutputStream out = link.push(rel)) {
                copy(in, out);
            }
        }
        boolean committed = link.commit();
        log.info("uploaded " + plan.uploads.size() + " file(s): " + (committed ? "ok" : "FAILED"));
        return committed;
    }

    /** Copies every current save aside before the cloud version replaces them. */
    private void backUpLocal(List<LocalFile> files) throws IOException {
        for (LocalFile file : files) {
            File source = roots.resolve(file.rel);
            File copy = new File(backupDir(), shortPath(file.rel));
            if (copy.getParentFile() != null) copy.getParentFile().mkdirs();
            try (InputStream in = new java.io.FileInputStream(source); OutputStream out = new FileOutputStream(copy)) {
                copy(in, out);
            }
        }
    }

    private void moveToBackup(File file, String rel) throws IOException {
        File destination = new File(backupDir(), shortPath(rel));
        if (destination.getParentFile() != null) destination.getParentFile().mkdirs();
        if (!file.renameTo(destination)) {
            try (InputStream in = new java.io.FileInputStream(file); OutputStream out = new FileOutputStream(destination)) {
                copy(in, out);
            }
            file.delete();
        }
    }

    /** A game's own folder is the same in every backup, so it is left out of the path. */
    static String shortPath(String rel) {
        return rel.replaceFirst("^Android/data/[^/]+/files/", "");
    }

    private File currentBackup;

    private File backupDir() {
        if (currentBackup == null) {
            currentBackup = new File(backupRoot, new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date()));
        }
        return currentBackup;
    }

    private static String signature(List<LocalFile> files) {
        StringBuilder builder = new StringBuilder();
        for (LocalFile file : files) builder.append(file.encode()).append('\n');
        return builder.toString();
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buffer = new byte[16 * 1024];
        int read;
        while ((read = in.read(buffer)) >= 0) out.write(buffer, 0, read);
    }
}
