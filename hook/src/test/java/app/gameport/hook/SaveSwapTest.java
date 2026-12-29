package app.gameport.hook;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class SaveSwapTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    private static final String OLD = "a=old a b=- c=old c";
    private static final String NEW = "a=new a b=new b c=-";

    private File saves;
    private File backups;
    private File incoming;

    /** The process ends: nothing after it runs, not even what puts things right. */
    private static final class Ended extends Error { }

    private static final class EndsAt implements Runnable {
        private int left;
        EndsAt(int left) { this.left = left; }
        @Override public void run() { if (left-- <= 0) throw new Ended(); }
    }

    @Before
    public void setUp() throws IOException {
        fresh();
    }

    private void fresh() throws IOException {
        File root = temp.newFolder();
        saves = new File(root, "saves");
        backups = new File(root, "backups");
        incoming = new File(backups, ".incoming");
        write(new File(saves, "a"), "old a");
        write(new File(saves, "c"), "old c");
        new File(saves, "a").setLastModified(1_000L);
    }

    private static void write(File file, String text) throws IOException {
        file.getParentFile().mkdirs();
        Files.write(file.toPath(), text.getBytes("UTF-8"));
    }

    private String one(String name) throws IOException {
        File file = new File(saves, name);
        return name + "=" + (file.isFile() ? new String(Files.readAllBytes(file.toPath()), "UTF-8") : "-");
    }

    private String state() throws IOException {
        return one("a") + " " + one("b") + " " + one("c");
    }

    /** a is replaced, b is new, c goes. */
    private SaveSwap swap() throws IOException {
        SaveSwap swap = new SaveSwap(incoming);
        swap.prepare();
        write(swap.staged(0), "new a");
        write(swap.staged(1), "new b");
        swap.replace(new File(saves, "a"), swap.staged(0), LocalScanner.sha1(swap.staged(0)), 5_000L, new File(backups, "day/a"));
        swap.replace(new File(saves, "b"), swap.staged(1), LocalScanner.sha1(swap.staged(1)), 6_000L, new File(backups, "day/b"));
        swap.remove(new File(saves, "c"), new File(backups, "day/c"));
        return swap;
    }

    private void nothingLeftOver() {
        assertFalse(incoming.exists());
        for (File file : saves.listFiles()) assertFalse(file.getName(), file.getName().endsWith(SaveSwap.PART));
    }

    /** Runs the swap with an end of the process at its change number [at]; false when it came to its end before. */
    private boolean endedAt(int at) throws IOException {
        SaveSwap swap = swap();
        swap.moment = new EndsAt(at);
        try {
            swap.run();
            return false;
        } catch (Ended e) {
            return true;
        }
    }

    @Test
    public void wholeAndWithTheDatesOfSteam() throws IOException {
        swap().run();
        assertEquals(NEW, state());
        assertEquals(5_000L, new File(saves, "a").lastModified());
        assertEquals("old a", new String(Files.readAllBytes(new File(backups, "day/a").toPath()), "UTF-8"));
        assertEquals("old c", new String(Files.readAllBytes(new File(backups, "day/c").toPath()), "UTF-8"));
        nothingLeftOver();
        assertNull(new SaveSwap(incoming).recover());
    }

    @Test
    public void aProcessThatEndsAtAnyMomentIsFinishedAtTheNextStart() throws IOException {
        int cuts = 0;
        for (int at = 0; endedAt(at); at++, fresh()) {
            cuts++;
            new SaveSwap(incoming).recover();
            // Before the note, no save was touched and there is nothing to finish.
            assertEquals("cut at " + at, at == 0 ? OLD : NEW, state());
            nothingLeftOver();
            assertNull(new SaveSwap(incoming).recover());
        }
        assertTrue("each change is cut: " + cuts, cuts >= 7);
    }

    @Test
    public void theNextStartCanBeCutTooAtAnyMoment() throws IOException {
        for (int at = 1; endedAt(at); at++, fresh()) {
            for (int again = 0; again < 20; again++) {
                SaveSwap next = new SaveSwap(incoming);
                next.moment = new EndsAt(again);
                try {
                    next.recover();
                    break;
                } catch (Ended e) {
                    // One more start.
                }
            }
            new SaveSwap(incoming).recover();
            assertEquals("cut at " + at, NEW, state());
            nothingLeftOver();
        }
    }

    @Test
    public void aFileThatCannotBePlacedPutsEverythingBack() throws IOException {
        SaveSwap swap = swap();
        File notAFolder = new File(saves, "b/x");
        write(new File(saves, "b"), "a file");
        swap.replace(notAFolder, swap.staged(1), LocalScanner.sha1(swap.staged(1)), 0L, new File(backups, "day/x"));
        new File(saves, "b").delete();
        // Between the plan and the work, a file takes the place of the folder.
        try {
            swap.run();
            fail("it cannot be placed");
        } catch (IOException expected) {
            // As it should.
        }
        assertEquals(OLD, state());
        assertEquals("the date too", 1_000L, new File(saves, "a").lastModified());
        nothingLeftOver();
    }

    @Test
    public void savesThatCannotBePutBackAreKeptForTheNextStart() throws IOException {
        SaveSwap swap = swap();
        // As on a full storage: from the second new file on, nothing can be written among the saves.
        swap.moment = new Runnable() {
            private int moments;
            @Override public void run() { if (moments++ == 3) assertTrue(saves.setWritable(false)); }
        };
        try {
            swap.run();
            fail("it cannot be placed");
        } catch (IOException expected) {
            assertTrue(expected.getMessage(), expected.getMessage().contains("next start"));
        } finally {
            saves.setWritable(true);
        }
        assertTrue(swap.pending());
        assertEquals("a=new a b=- c=old c", state());
        try {
            new SaveSwap(incoming).prepare();
            fail("nothing is written over what is still to be put right");
        } catch (IOException expected) {
            // As it should.
        }
        new SaveSwap(incoming).recover();
        assertEquals(OLD, state());
        nothingLeftOver();
    }

    @Test
    public void aDownloadThatIsNotWholeAnyMoreIsUndone() throws IOException {
        for (int at = 1; at < 6; at++, fresh()) {
            endedAt(at);
            write(new File(incoming, "file1"), "broken");
            new SaveSwap(incoming).recover();
            String state = state();
            assertEquals("cut at " + at, OLD, state);
            nothingLeftOver();
        }
    }

    @Test
    public void whatTheGameWroteSinceIsLeftAlone() throws IOException {
        for (int at = 1; at < 6; at++, fresh()) {
            endedAt(at);
            write(new File(saves, "a"), "played");
            String before = state();
            new SaveSwap(incoming).recover();
            assertEquals("cut at " + at, before, state());
            nothingLeftOver();
        }
    }

    @Test
    public void aBackupNeverReplacesAnother() throws IOException {
        write(new File(backups, "day/a"), "older");
        swap().run();
        assertEquals("older", new String(Files.readAllBytes(new File(backups, "day/a").toPath()), "UTF-8"));
        assertEquals("old a", new String(Files.readAllBytes(new File(backups, "day/a.2").toPath()), "UTF-8"));
    }

    @Test
    public void aBrokenNoteTouchesNothing() throws IOException {
        for (String note : new String[] {"", "redo\n", "redo\nx\nend\n", "later\nend\n"}) {
            write(new File(incoming, "swap"), note);
            assertNull(new SaveSwap(incoming).recover());
            assertEquals(OLD, state());
            nothingLeftOver();
        }
    }
}
