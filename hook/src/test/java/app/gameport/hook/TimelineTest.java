package app.gameport.hook;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TimelineTest {
    @Test
    public void linesCarrySecondsSinceTheStart() {
        Timeline t = new Timeline(1_000, 10);
        t.add(1_500, "paused", "UnityPlayerActivity");
        String text = t.add(13_250, "network", "available wifi validated");
        assertTrue(text, text.startsWith("+0.50 paused UnityPlayerActivity\n+12.25 network available wifi validated"));
    }

    @Test
    public void onlyTheLatestAreKept() {
        Timeline t = new Timeline(0, 3);
        for (int i = 0; i < 5; i++) t.add(i * 1000L, "e" + i, "");
        String text = t.text();
        assertTrue(text, text.startsWith("(2 older event(s) left out)"));
        assertEquals(4, text.split("\n").length);
        assertTrue(text, text.contains("e4") && !text.contains("e1"));
    }
}
