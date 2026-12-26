package app.gameport.hook;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class KeptLinesTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    private static String voice(int n) {
        return "12-26 10:00:00.000  100  200 I GPSteam : voice: in 5.0 s, microphone loudest " + n + ", average 3";
    }

    private static String other(int n) {
        return "12-26 10:00:00.000  100  200 I Unity   : line " + n + ".";
    }

    private static int count(String text, String part) {
        int found = 0;
        for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + 1)) found++;
        return found;
    }

    @Test public void theLatestVoiceLinesStayAndPushNothingOut() {
        KeptLines kept = new KeptLines(2, 3);
        for (int i = 0; i < 5; i++) kept.add(other(i));
        for (int i = 0; i < 5_000; i++) kept.add(voice(i));
        assertEquals(other(0) + "\n" + other(1) + "\n", kept.startText());
        String end = kept.endText();
        for (int i = 2; i < 5; i++) assertTrue(end.contains(other(i)));
        assertEquals(KeptLines.VOICE_LINES, count(end, "voice:"));
        assertTrue(end.endsWith(voice(4_999) + "\n"));
        assertFalse(end.contains(voice(5_000 - KeptLines.VOICE_LINES - 1) + "\n"));
    }

    @Test public void aGameThatLogsALotDoesNotPushThemOut() {
        KeptLines kept = new KeptLines(2, 3);
        kept.add(voice(1));
        for (int i = 0; i < 10_000; i++) kept.add(other(i));
        kept.add(voice(2));
        assertEquals(voice(1) + "\n" + other(0) + "\n" + other(1) + "\n", kept.startText());
        assertEquals(other(9_997) + "\n" + other(9_998) + "\n" + other(9_999) + "\n" + voice(2) + "\n", kept.endText());
    }

    @Test public void theOrderIsTheOneOfTheLogAndNothingComesTwice() {
        KeptLines kept = new KeptLines(2, 10);
        kept.add(other(0));
        kept.add(voice(0));
        assertEquals(other(0) + "\n" + voice(0) + "\n", kept.startText());
        assertEquals("", kept.endText());
        kept.add(other(1));
        kept.add(voice(1));
        kept.add(other(2));
        assertEquals(other(0) + "\n" + voice(0) + "\n" + other(1) + "\n", kept.startText());
        assertEquals(voice(1) + "\n" + other(2) + "\n", kept.endText());
    }

    @Test public void theLogOnDiskKeepsTheLatestVoiceLinesWithinTheirBound() {
        File place = folder.getRoot();
        LogKeeper run = new LogKeeper(place);
        run.add(other(1));
        for (int i = 0; i < 50_000; i++) run.add(voice(i));
        run.add(other(2));
        File[] files = place.listFiles();
        long size = 0;
        for (File file : files) size += file.length();
        assertTrue("" + size, size < 2 * LogKeeper.VOICE_BYTES + 1_000);
        String left = new LogKeeper(place).previous();
        assertTrue(left.startsWith(other(1) + "\n" + other(2) + "\n"));
        assertTrue(left.contains(voice(49_999) + "\n"));
        assertTrue(count(left, "voice:") >= LogKeeper.VOICE_BYTES / 100);
        assertFalse(left.contains(voice(0) + "\n"));
    }

    @Test public void aRunWithoutVoiceIsHandedOverAsBefore() {
        LogKeeper run = new LogKeeper(folder.getRoot());
        run.add(other(1));
        assertEquals(other(1) + "\n", new LogKeeper(folder.getRoot()).previous());
    }
}
