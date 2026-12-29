package app.gameport.hook;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class ToldAchievementsTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    private File file;

    @Before
    public void setUp() {
        file = new File(temp.getRoot(), "gameport/told");
    }

    /** A new run of the game, whose record holds [record] as it starts. */
    private ToldAchievements run(String owner, String... record) {
        ToldAchievements told = new ToldAchievements(file, owner, Arrays.asList("GIVEN"));
        told.begin(Arrays.asList(record));
        return told;
    }

    private static final List<String> NOTHING = Collections.emptyList();

    @Test
    public void whatIsThereTheFirstTimeIsKnown() {
        assertEquals(NOTHING, run("1", "A", "B").untold(Arrays.asList("A", "B")));
        assertEquals("and stays so", NOTHING, run("1", "A", "B").untold(Arrays.asList("A", "B")));
    }

    @Test
    public void oneUnlockedAndNeverTakenIsToldAtTheNextStart() {
        ToldAchievements first = run("1", "A");
        assertEquals(Arrays.asList("B"), first.untold(Arrays.asList("A", "B")));
        assertFalse("of this run", first.isLeft("B"));
        // GamePort did not answer, and the game ended.
        ToldAchievements second = run("1", "A", "B");
        assertEquals(Arrays.asList("B"), second.untold(Arrays.asList("A", "B")));
        assertTrue(second.isLeft("B"));
        second.known(Arrays.asList("B"));
        assertEquals("told once", NOTHING, run("1", "A", "B").untold(Arrays.asList("A", "B")));
    }

    @Test
    public void aGameWithNoRecordYetTellsItsFirstOneEvenIfTheRunIsCut() {
        run("1");
        assertEquals(Arrays.asList("A"), run("1", "A").untold(Arrays.asList("A")));
    }

    @Test
    public void whatCameFromTheAccountOrThePatchIsNeverToldBack() {
        ToldAchievements first = run("1", "A");
        first.known(Arrays.asList("STEAM"));
        assertEquals(NOTHING, first.untold(Arrays.asList("A", "STEAM", "GIVEN")));
        assertEquals("nor if the run was cut right then", NOTHING, run("1", "A", "STEAM", "GIVEN").untold(Arrays.asList("A", "STEAM", "GIVEN")));
    }

    @Test
    public void theRecordOfAnotherAccountSaysNothing() {
        run("1", "A");
        assertEquals(NOTHING, run("2", "A", "B").untold(Arrays.asList("A", "B")));
    }

    @Test
    public void aBrokenFileIsAFirstTime() throws IOException {
        for (String text : new String[] {"", "told 1 1", "told 1 1\nA\n", "something else\nend"}) {
            file.getParentFile().mkdirs();
            Files.write(file.toPath(), text.getBytes("UTF-8"));
            assertEquals(NOTHING, run("1", "A", "B").untold(Arrays.asList("A", "B")));
        }
    }

    @Test
    public void nothingIsToldBeforeTheRecordWasRead() {
        assertEquals(NOTHING, new ToldAchievements(file, "1", NOTHING).untold(Arrays.asList("A")));
    }

    @Test
    public void anyNameIsKept() {
        run("1").known(Arrays.asList("with space", "a\nb", "é%"));
        assertEquals(NOTHING, run("1", "with space", "a\nb", "é%").untold(Arrays.asList("with space", "a\nb", "é%")));
    }
}
