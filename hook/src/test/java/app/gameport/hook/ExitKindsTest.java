package app.gameport.hook;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ExitKindsTest {
    @Test
    public void onlyCrashesAreCrashes() {
        assertTrue(ExitKinds.crashed(4, 0));
        assertTrue(ExitKinds.crashed(5, 11));
        assertTrue(ExitKinds.crashed(2, 11));
        // Killed (menu of the system, memory), asked by the player, stopped by itself, not responding.
        assertFalse(ExitKinds.crashed(2, 9));
        for (int reason : new int[] {1, 3, 6, 10, 11}) assertFalse(ExitKinds.crashed(reason, 0));
    }
}
