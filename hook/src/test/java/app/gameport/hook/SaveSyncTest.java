package app.gameport.hook;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class SaveSyncTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    private File root;
    private File backups;
    private FakeLink link;

    @Before
    public void setUp() throws IOException {
        root = temp.newFolder("root");
        backups = temp.newFolder("backups");
        link = new FakeLink();
    }

    private SaveSync sync() {
        return new SaveSync(root, backups, link, new SaveSync.Log() {
            @Override public void info(String message) {}
        }, 2_000);
    }

    private void write(String rel, String content) throws IOException {
        File file = new File(root, rel);
        file.getParentFile().mkdirs();
        Files.write(file.toPath(), content.getBytes("UTF-8"));
    }

    private String read(String rel) throws IOException {
        return new String(Files.readAllBytes(new File(root, rel).toPath()), "UTF-8");
    }

    private static String sha1(String content) throws IOException {
        File f = File.createTempFile("sha", ".tmp");
        try {
            Files.write(f.toPath(), content.getBytes("UTF-8"));
            return LocalScanner.sha1(f);
        } finally {
            f.delete();
        }
    }

    @Test
    public void looksToTheEndWhenAskedEvenIfNothingChanged() throws IOException {
        write("g/a.sav", "mine");
        SaveSync sync = sync();
        sync.syncAtLaunch();
        link.planCalls = 0;

        sync.uploadIfChanged();
        assertEquals("nothing changed: no need to compare", 0, link.planCalls);
        sync.uploadAndLook();
        assertEquals(1, link.planCalls);
        // Only for that time.
        sync.uploadIfChanged();
        assertEquals(1, link.planCalls);
    }

    @Test
    public void downloadsCloudFilesBeforeTheGameStartsAndTellsGamePort() throws IOException {
        link.plan = new GamePortLink.Plan("DOWNLOAD", Arrays.asList(new GamePortLink.Download("cloud/a", "g/Slot_0/a.sav", sha1("cloud save"), 5_000L)),
                Collections.<String>emptyList(), Collections.<String>emptyList());
        link.cloudContent.put("cloud/a", "cloud save");

        sync().syncAtLaunch();

        assertEquals("cloud save", read("g/Slot_0/a.sav"));
        assertEquals(5_000L, new File(root, "g/Slot_0/a.sav").lastModified());
        assertTrue(link.acknowledged);
        assertTrue(link.ended);
    }

    @Test
    public void keepsTheOldLocalFileInABackupWhenTheCloudReplacesIt() throws IOException {
        write("g/a.sav", "local save");
        link.plan = new GamePortLink.Plan("DOWNLOAD", Arrays.asList(new GamePortLink.Download("cloud/a", "g/a.sav", sha1("cloud save"), 0L)),
                Collections.<String>emptyList(), Collections.<String>emptyList());
        link.cloudContent.put("cloud/a", "cloud save");

        sync().syncAtLaunch();

        assertEquals("cloud save", read("g/a.sav"));
        File backupDay = backups.listFiles()[0];
        assertEquals("local save", new String(Files.readAllBytes(new File(backupDay, "g/a.sav").toPath()), "UTF-8"));
    }

    @Test
    public void refusesACorruptDownloadAndKeepsTheLocalSave() throws IOException {
        write("g/a.sav", "local save");
        link.plan = new GamePortLink.Plan("DOWNLOAD", Arrays.asList(new GamePortLink.Download("cloud/a", "g/a.sav", sha1("expected"), 0L)),
                Collections.<String>emptyList(), Collections.<String>emptyList());
        link.cloudContent.put("cloud/a", "something else");

        sync().syncAtLaunch();

        assertEquals("local save", read("g/a.sav"));
        assertFalse(new File(root, "g/a.sav.gpdl").exists());
    }

    @Test
    public void aConflictAnsweredWithCloudBacksUpEverythingThenDownloads() throws IOException {
        write("g/a.sav", "local save");
        link.plan = new GamePortLink.Plan("CONFLICT", Collections.<GamePortLink.Download>emptyList(), Collections.<String>emptyList(), Collections.<String>emptyList());
        link.forcedPlans.put("cloud", new GamePortLink.Plan("DOWNLOAD", Arrays.asList(new GamePortLink.Download("cloud/a", "g/a.sav", sha1("cloud save"), 0L)),
                Collections.<String>emptyList(), Collections.<String>emptyList()));
        link.cloudContent.put("cloud/a", "cloud save");
        link.choice = "CLOUD";

        sync().syncAtLaunch();

        assertTrue(link.conflictShown);
        assertEquals("cloud save", read("g/a.sav"));
        File backupDay = backups.listFiles()[0];
        assertEquals("local save", new String(Files.readAllBytes(new File(backupDay, "g/a.sav").toPath()), "UTF-8"));
    }

    @Test
    public void aConflictWithoutAnAnswerLeavesEverythingAlone() throws IOException {
        write("g/a.sav", "local save");
        link.plan = new GamePortLink.Plan("CONFLICT", Collections.<GamePortLink.Download>emptyList(), Collections.<String>emptyList(), Collections.<String>emptyList());
        link.choice = "PENDING";

        sync().syncAtLaunch();

        assertEquals("local save", read("g/a.sav"));
        assertFalse(link.acknowledged);
    }

    @Test
    public void aConflictPostponedByThePlayerLeavesEverythingAlone() throws IOException {
        write("g/a.sav", "local save");
        link.plan = new GamePortLink.Plan("CONFLICT", Collections.<GamePortLink.Download>emptyList(), Collections.<String>emptyList(), Collections.<String>emptyList());
        link.choice = "LATER";

        long started = System.currentTimeMillis();
        sync().syncAtLaunch();

        assertEquals("local save", read("g/a.sav"));
        assertTrue("did not wait for the timeout", System.currentTimeMillis() - started < 1_500);
    }

    @Test
    public void ignoresItsOwnBackupFolderWhenScanning() throws IOException {
        write("g/a.sav", "real save");
        write("g/gameport-backup/20260101-000000/a.sav", "an old backup");
        write("g/gameport/notes.sav", "shim data");

        java.util.List<LocalFile> files = new LocalScanner(root).scan(java.util.Arrays.asList(new SaveRule("g", "*.sav", true)));

        assertEquals(1, files.size());
        assertEquals("g/a.sav", files.get(0).rel);
    }

    @Test
    public void backupPathsDropTheGamesOwnFolder() {
        assertEquals("Slot_0/a.es3", SaveSync.shortPath("Android/data/de.erthu.ancientdungeonfull/files/Slot_0/a.es3"));
        assertEquals("other/place/a.sav", SaveSync.shortPath("other/place/a.sav"));
    }

    @Test
    public void uploadsLocalChangesWhilePlaying() throws IOException {
        write("g/a.sav", "new progress");
        link.plan = new GamePortLink.Plan("UPLOAD", Collections.<GamePortLink.Download>emptyList(), Collections.<String>emptyList(), Arrays.asList("g/a.sav"));

        sync().uploadIfChanged();

        assertEquals("new progress", link.pushed.get("g/a.sav"));
        assertTrue(link.committed);
    }

    @Test
    public void neverDownloadsWhileTheGameIsRunning() throws IOException {
        link.plan = new GamePortLink.Plan("DOWNLOAD", Arrays.asList(new GamePortLink.Download("cloud/a", "g/a.sav", sha1("cloud save"), 0L)),
                Collections.<String>emptyList(), Collections.<String>emptyList());
        link.cloudContent.put("cloud/a", "cloud save");

        sync().uploadIfChanged();

        assertFalse(new File(root, "g/a.sav").exists());
    }

    @Test
    public void doesNotBotherGamePortWhenNothingChangedSinceTheLastSync() throws IOException {
        write("g/a.sav", "same");
        link.plan = new GamePortLink.Plan("NONE", Collections.<GamePortLink.Download>emptyList(), Collections.<String>emptyList(), Collections.<String>emptyList());
        SaveSync sync = sync();

        sync.syncAtLaunch();
        int callsAfterLaunch = link.planCalls;
        sync.uploadIfChanged();

        assertEquals(callsAfterLaunch, link.planCalls);
    }

    @Test
    public void skipsWhenGamePortIsOffline() throws IOException {
        link.status = "OFFLINE";
        write("g/a.sav", "local");

        sync().syncAtLaunch();

        assertEquals(0, link.planCalls);
        assertEquals("local", read("g/a.sav"));
    }

    private GamePortLink.Plan upload(String rel) {
        return new GamePortLink.Plan("UPLOAD", Collections.<GamePortLink.Download>emptyList(), Collections.<String>emptyList(), Arrays.asList(rel));
    }

    @Test
    public void aSaveIsSentWhileTheGameRunsOnceItHasStoppedChanging() throws IOException {
        SaveSync sync = sync();
        link.plan = new GamePortLink.Plan("NONE", Collections.<GamePortLink.Download>emptyList(), Collections.<String>emptyList(), Collections.<String>emptyList());
        sync.syncAtLaunch();
        write("g/a.sav", "progress");
        link.plan = upload("g/a.sav");

        sync.poll(1_000);
        assertFalse("a file that may still be written is not sent at the first look", link.committed);
        sync.poll(5_000);
        assertEquals("progress", link.pushed.get("g/a.sav"));
        assertTrue(link.committed);
    }

    @Test
    public void aSaveStillChangingIsNotSent() throws IOException {
        SaveSync sync = sync();
        sync.syncAtLaunch();
        write("g/a.sav", "one");
        link.plan = upload("g/a.sav");
        sync.poll(1_000);
        write("g/a.sav", "two, longer");
        sync.poll(5_000);
        assertFalse(link.committed);
        sync.poll(9_000);
        assertEquals("two, longer", link.pushed.get("g/a.sav"));
    }

    @Test
    public void whatIsNotSentIsNotMistakenForSentAndIsTriedAgainAfterAWhile() throws IOException {
        SaveSync sync = sync();
        sync.syncAtLaunch();
        write("g/a.sav", "progress");
        link.plan = upload("g/a.sav");
        link.commitResult = false;
        sync.poll(1_000);
        sync.poll(5_000);
        assertTrue(link.committed);
        link.committed = false;
        sync.poll(9_000);
        assertFalse("not tried again at once", link.committed);
        link.commitResult = true;
        sync.poll(5_000 + SaveSync.RETRY_AFTER_MS);
        assertTrue(link.committed);
    }

    @Test
    public void gamePortIsToldWhatTheSavesAreEvenWhenNothingCanBeSent() throws IOException {
        SaveSync sync = sync();
        sync.syncAtLaunch();
        write("g/a.sav", "progress");
        link.plan = new GamePortLink.Plan("NONE", Collections.<GamePortLink.Download>emptyList(), Collections.<String>emptyList(), Collections.<String>emptyList());
        link.status = "OFFLINE";
        int before = link.observed;
        assertTrue(sync.reportLocal());
        assertEquals(before + 1, link.observed);
        sync.reportLocal();
        assertEquals("the same saves are not told twice", before + 1, link.observed);
    }

    @Test
    public void theLastLookBeforeTheGameGoesSendsWhatWasNot() throws IOException {
        SaveSync sync = sync();
        sync.syncAtLaunch();
        write("g/a.sav", "last progress");
        link.plan = upload("g/a.sav");

        assertTrue(sync.flush());
        assertEquals("last progress", link.pushed.get("g/a.sav"));
    }

    @Test
    public void aGameWhoseSyncCouldNotBeginIsLookedAtAgainLater() throws IOException {
        SaveSync sync = sync();
        link.status = "OFFLINE";
        sync.syncAtLaunch();
        link.status = "READY";
        write("g/a.sav", "progress");
        link.plan = upload("g/a.sav");

        sync.poll(SaveSync.RETRY_AFTER_MS);

        assertTrue(link.committed);
    }

    @Test
    public void everyLookAtSteamCloudIsAWholeSyncOfItsOwn() throws IOException {
        link.passes = 2;

        sync().syncAtLaunch();

        assertEquals(Arrays.asList("launch0", "launch1"), link.begun);
        assertEquals(2, link.planCalls);
    }

    @Test
    public void aSyncWithOneLookAsksOnce() throws IOException {
        sync().syncAtLaunch();

        assertEquals(Arrays.asList("launch0"), link.begun);
    }

    @Test
    public void aLookThatFailsStopsTheNextOnesAndLeavesTheSavesToBeSentAgain() throws IOException {
        write("g/a.sav", "mine");
        link.passes = 2;
        link.failingPass = 1;
        SaveSync sync = sync();

        sync.syncAtLaunch();
        // The look at the second place did not go through: the saves still count as not sent, so a later look tries again.
        link.failingPass = -1;
        link.begun.clear();
        sync.uploadIfChanged();

        assertEquals(Arrays.asList("play0", "play1"), link.begun);
    }

    @Test
    public void whileThePlaceIsUnknownDownloadedSavesAreWrittenInBothPlaces() throws IOException {
        File shared = temp.newFolder("shared2");
        File internal = temp.newFolder("internal2");
        SaveRoots roots = new SaveRoots(shared, internal, "com.Studio.Game", new File(internal, "place"));
        link.ruleDir = "@internal/com.studio.game/files/saves";
        link.plan = new GamePortLink.Plan("DOWNLOAD",
                Arrays.asList(new GamePortLink.Download("cloud/a", "@internal/com.studio.game/files/saves/a.sav", sha1("cloud save"), 5_000L)),
                Collections.<String>emptyList(), Collections.<String>emptyList());
        link.cloudContent.put("cloud/a", "cloud save");

        new SaveSync(roots, backups, link, new SaveSync.Log() {
            @Override public void info(String message) {}
        }, 2_000).syncAtLaunch();

        File inShared = new File(shared, "Android/data/com.Studio.Game/files/saves/a.sav");
        File inPrivate = new File(internal, "com.Studio.Game/files/saves/a.sav");
        assertEquals("cloud save", new String(Files.readAllBytes(inShared.toPath()), "UTF-8"));
        assertEquals("cloud save", new String(Files.readAllBytes(inPrivate.toPath()), "UTF-8"));
        // The copies carry the date Steam holds, not the time of the download: they are not taken for what the game wrote.
        assertEquals(5_000L, inShared.lastModified());
        assertEquals(5_000L, inPrivate.lastModified());
    }

    @Test
    public void savesPutAsideGoToTheBackupFolderAndNothingIsAskedOfSteam() throws IOException {
        write("g/a.sav", "mine");
        write("g/b.sav", "other");

        int moved = sync().putLocalSavesAside(Arrays.asList(new SaveRule("g", "*.sav", true)));

        assertEquals(2, moved);
        assertFalse(new File(root, "g/a.sav").exists());
        assertFalse(new File(root, "g/b.sav").exists());
        File backupDay = backups.listFiles()[0];
        assertEquals("mine", new String(Files.readAllBytes(new File(backupDay, "g/a.sav").toPath()), "UTF-8"));
        // The link was not used at all: no sync began, nothing was sent.
        assertTrue(link.begun.isEmpty());
        assertFalse(link.committed);
    }

    @Test
    public void putAsideAlsoMovesTheCopyInTheOtherPlace() throws IOException {
        File shared = temp.newFolder("shared3");
        File internal = temp.newFolder("internal3");
        SaveRoots roots = new SaveRoots(shared, internal, "com.Studio.Game", new File(internal, "place"));
        File inShared = new File(shared, "Android/data/com.Studio.Game/files/saves/a.sav");
        File inPrivate = new File(internal, "com.Studio.Game/files/saves/a.sav");
        inShared.getParentFile().mkdirs();
        inPrivate.getParentFile().mkdirs();
        Files.write(inShared.toPath(), "x".getBytes("UTF-8"));
        Files.write(inPrivate.toPath(), "x".getBytes("UTF-8"));

        new SaveSync(roots, backups, link, new SaveSync.Log() {
            @Override public void info(String message) {}
        }, 2_000).putLocalSavesAside(Arrays.asList(new SaveRule("@internal/com.studio.game/files/saves", "*", true)));

        assertFalse(inShared.exists());
        assertFalse(inPrivate.exists());
    }

    private GamePortLink.Plan twoFiles() throws IOException {
        link.cloudContent.put("cloud/a", "cloud a");
        link.cloudContent.put("cloud/b", "cloud b");
        return new GamePortLink.Plan("DOWNLOAD", Arrays.asList(new GamePortLink.Download("cloud/a", "g/a.sav", sha1("cloud a"), 5_000L), new GamePortLink.Download("cloud/b", "g/b.sav", sha1("cloud b"), 5_000L)),
                Collections.<String>emptyList(), Collections.<String>emptyList());
    }

    @Test
    public void aSendingCutAtAnyCallIsMadeAgainOnce() throws IOException {
        // begin, plan, push, commit
        for (int at = 0; at < 4; at++) {
            link = new FakeLink();
            write("g/a.sav", "progress");
            link.plan = upload("g/a.sav");
            link.cutAt = at;
            sync().uploadIfChanged();
            assertTrue("cut at " + at, link.committed);
            assertEquals("a whole new look", at + 1 + 4, link.calls);
        }
    }

    @Test
    public void aSendingCutTwiceIsLeftForLater() throws IOException {
        write("g/a.sav", "progress");
        link.plan = upload("g/a.sav");
        link.cutAt = 0;
        link.cuts = 2;
        SaveSync sync = sync();
        sync.uploadIfChanged();
        assertFalse(link.committed);
        assertEquals(2, link.calls);
        sync.uploadIfChanged();
        assertTrue("still to be sent", link.committed);
    }

    @Test
    public void aSendingSteamRefusedIsNotMadeAgainAtOnce() throws IOException {
        write("g/a.sav", "progress");
        link.plan = upload("g/a.sav");
        link.commitResult = false;
        sync().uploadIfChanged();
        assertEquals(1, link.planCalls);
    }

    @Test
    public void theLastLookSendsEvenWhenGamePortIsStoppedWhileItIsToldOfTheSaves() throws IOException {
        SaveSync sync = sync();
        sync.syncAtLaunch();
        write("g/a.sav", "last progress");
        link.plan = upload("g/a.sav");
        link.cutAt = link.calls;
        assertTrue(sync.flush());
        assertEquals("last progress", link.pushed.get("g/a.sav"));
    }

    @Test
    public void aGamePortStartedAgainIsToldTheSavesAgain() throws IOException {
        SaveSync sync = sync();
        sync.syncAtLaunch();
        write("g/a.sav", "progress");
        link.plan = upload("g/a.sav");
        sync.reportLocal();
        link.cutAt = link.calls;
        link.cuts = 2;
        sync.uploadIfChanged();
        int before = link.observed;
        sync.reportLocal();
        assertEquals(before + 1, link.observed);
    }

    @Test
    public void aDownloadCutAtAnyCallEndsWhole() throws IOException {
        // begin, plan, fetch, fetch, acknowledge
        for (int at = 0; at < 5; at++) {
            link = new FakeLink();
            write("g/a.sav", "old a");
            write("g/b.sav", "old b");
            link.plan = twoFiles();
            link.cutAt = at;
            sync().syncAtLaunch();
            assertEquals("cut at " + at, "cloud a", read("g/a.sav"));
            assertEquals("cut at " + at, "cloud b", read("g/b.sav"));
            assertTrue(link.acknowledged);
        }
    }

    @Test
    public void aDownloadThatNeverComesWholeTouchesNoSave() throws IOException {
        write("g/a.sav", "old a");
        write("g/b.sav", "old b");
        link.plan = twoFiles();
        link.cloudContent.put("cloud/b", "not that one");
        sync().syncAtLaunch();
        assertEquals("old a", read("g/a.sav"));
        assertEquals("old b", read("g/b.sav"));
        assertEquals("no trace of it", 0, backups.listFiles().length);
        assertEquals("not downloaded a second time", 1, link.planCalls);
    }

    @Test
    public void aFileSteamDoesNotGiveIsNotAskedForTwice() throws IOException {
        link.plan = twoFiles();
        link.fetchFails = true;
        sync().syncAtLaunch();
        assertEquals(1, link.planCalls);
    }

    @Test
    public void anErrandInARunningGameSendsNothing() throws IOException {
        write("g/a.sav", "being written");
        link.plan = upload("g/a.sav");
        sync().errand(false, true);
        assertEquals(0, link.calls);
        sync().errand(false, false);
        assertTrue(link.committed);
    }

    @Test
    public void aDownloadLeftHalfDoneIsFinishedBeforeAnythingIsSaidToGamePort() throws IOException {
        write("g/a.sav", "old a");
        SaveSwap cut = new SaveSwap(new File(backups, ".incoming"));
        cut.prepare();
        Files.write(cut.staged(0).toPath(), "cloud a".getBytes("UTF-8"));
        cut.replace(new File(root, "g/a.sav"), cut.staged(0), sha1("cloud a"), 5_000L, new File(backups, "day/g/a.sav"));
        cut.moment = new Runnable() {
            private int left = 2;
            @Override public void run() { if (left-- <= 0) throw new Error("the process ends"); }
        };
        try { cut.run(); } catch (Error ended) { /* the process is gone */ }
        assertEquals("old a", read("g/a.sav"));

        // Even without a connection.
        link.status = "OFFLINE";
        sync().syncAtLaunch();
        assertEquals("cloud a", read("g/a.sav"));
    }

    @Test
    public void aConflictCutWhileThePlayerIsAskedIsAskedAgainAndNothingIsChosenForThem() throws IOException {
        write("g/a.sav", "local save");
        link.plan = new GamePortLink.Plan("CONFLICT", Collections.<GamePortLink.Download>emptyList(), Collections.<String>emptyList(), Collections.<String>emptyList());
        link.choice = "LATER";
        link.cutAt = 2;
        sync().syncAtLaunch();
        assertEquals(2, link.planCalls);
        assertEquals("local save", read("g/a.sav"));
        assertFalse(link.committed);
        assertFalse(link.acknowledged);
    }

    @Test
    public void aFileLeftByAnEarlierVersionIsNotASave() throws IOException {
        write("g/a.sav", "real save");
        write("g/a.sav.gpdl", "half of one");
        assertEquals(1, new LocalScanner(root).scan(Arrays.asList(new SaveRule("g", "*", true))).size());
    }

    private final class FakeLink implements GamePortLink {
        String status = "READY";
        Plan plan = new Plan("NONE", Collections.<Download>emptyList(), Collections.<String>emptyList(), Collections.<String>emptyList());
        Map<String, Plan> forcedPlans = new HashMap<>();
        Map<String, String> cloudContent = new HashMap<>();
        Map<String, String> pushed = new HashMap<>();
        String choice = "PENDING";
        boolean acknowledged, committed, ended, conflictShown, commitResult = true;
        int planCalls, observed;
        /** How many looks at Steam Cloud a sync makes, and the pass that fails (-1 for none). */
        int passes = 1, failingPass = -1;
        /** The folder of the rule the fake link hands out. */
        String ruleDir = "g";
        final List<String> begun = new ArrayList<>();

        /** The call to GamePort (from 0) during which it is stopped, and how many in a row are; none by default. */
        int cutAt = -1, cuts = 1, calls;
        private void call() throws IOException {
            int number = calls++;
            if (cutAt >= 0 && number >= cutAt && number < cutAt + cuts) throw new IOException("cut", new GamePortGone("stopped", null));
        }

        @Override public Begin begin(boolean launch, int pass) throws IOException { call();
            begun.add((launch ? "launch" : "play") + pass);
            if (pass == failingPass) return new Begin("OFFLINE", new ArrayList<SaveRule>());
            return new Begin(status, new ArrayList<>(Arrays.asList(new SaveRule(ruleDir, "*.sav", true))), pass < passes - 1);
        }
        @Override public Plan plan(List<LocalFile> files, String force) throws IOException { call();
            planCalls++;
            return force != null && forcedPlans.containsKey(force) ? forcedPlans.get(force) : plan;
        }
        @Override public String conflictChoice() throws IOException { call(); return choice; }
        @Override public void showConflict() { conflictShown = true; }
        boolean fetchFails;
        @Override public InputStream fetch(String cloudName) throws IOException { call();
            if (fetchFails) throw new java.io.FileNotFoundException("cloud file unavailable");
            return new ByteArrayInputStream(cloudContent.get(cloudName).getBytes("UTF-8"));
        }
        @Override public OutputStream push(final String rel) throws IOException { call();
            return new ByteArrayOutputStream() {
                @Override public void close() throws IOException {
                    super.close();
                    pushed.put(rel, new String(toByteArray(), "UTF-8"));
                }
            };
        }
        @Override public boolean acknowledge(List<LocalFile> files) throws IOException { call(); acknowledged = true; return true; }
        @Override public boolean observe(List<LocalFile> files) throws IOException { call(); observed++; return true; }
        @Override public boolean commit() throws IOException { call(); committed = true; return commitResult; }
        @Override public void end() { ended = true; }
    }
}
