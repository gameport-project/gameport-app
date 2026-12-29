package app.gameport.hook;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class LobbyEventsTest {
    @Test
    public void theLinesOfTheHookAndTheStandInAreKept() {
        assertTrue(LobbyEvents.is("12-30 10:00:00.000  1  2 I GPSteam : official Steam client: signed in, 3.1 s after the game's start"));
        assertTrue(LobbyEvents.is("12-30 10:00:00.000  1  2 I GPSteam : Steam lobbies and network: GamePort's own answers for this run, chosen 1.0 s after the game's start"));
        assertTrue(LobbyEvents.is("12-30 10:00:00.000  1  2 I GPSteam : Steam online: list of lobbies: 3"));
        assertTrue(LobbyEvents.is("12-30 10:00:00.000  1  2 I GPHook  : official Steam client: asked for this run"));
    }

    @Test
    public void whatAGameWritesIsNot() {
        assertFalse(LobbyEvents.is("12-30 10:00:00.000  1  2 I Unity   : official Steam client of the player"));
        assertFalse(LobbyEvents.is("12-30 10:00:00.000  1  2 I GPSteam : Steam_UGC::GetNumSubscribedItems"));
    }
}
