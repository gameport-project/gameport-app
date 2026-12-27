package app.gameport.hook;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TicketEventsTest {
    @Test
    public void firstTicketHasNoPrevious() {
        TicketEvents events = new TicketEvents();
        String line = events.line("web", "7", "mygame-service", 10_000, 120, "ok", new byte[] {1, 2, 3});
        assertTrue(line, line.contains("kind=web") && line.contains("identity=mygame-service") && line.contains("bytes=3") && line.contains("sinceLastMs=-"));
    }

    @Test
    public void sameTicketAgainIsSaidToBeReused() {
        TicketEvents events = new TicketEvents();
        events.line("session", "1", "", 1_000, 50, "ok", new byte[] {9, 9});
        String line = events.line("session", "2", "", 31_000, 40, "ok", new byte[] {9, 9});
        assertTrue(line, line.contains("sinceLastMs=30000") && line.contains("sameAsLast=yes"));
    }

    @Test
    public void noneIsCountedAndIdentityOfAnotherServiceIsApart() {
        TicketEvents events = new TicketEvents();
        events.line("web", "1", "a", 1_000, 50, "ok", new byte[] {1});
        String other = events.line("web", "2", "b", 2_000, 50, "none", null);
        assertTrue(other, other.contains("bytes=0") && other.contains("sinceLastMs=-"));
    }

    @Test
    public void theTicketNeverAppears() {
        String line = new TicketEvents().line("session", "x y;z", "a b", 1, 1, "ok", "SECRETVALUE".getBytes());
        assertFalse(line, line.contains("SECRETVALUE"));
        assertTrue(line, line.contains("request=x_y_z") && line.contains("identity=a_b"));
    }
}
