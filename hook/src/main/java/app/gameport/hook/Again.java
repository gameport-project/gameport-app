package app.gameport.hook;

import java.io.IOException;

/**
 * A question to GamePort asked a second time when GamePort was stopped while it was with it (a headset does it to free memory during a game): the second one starts it again. Once
 * only, and never for a question GamePort answered, whatever the answer.
 */
final class Again {
    private Again() {}

    interface Ask<T> {
        T ask() throws IOException;
    }

    static <T> T once(Ask<T> ask) throws IOException {
        try {
            return ask.ask();
        } catch (IOException | RuntimeException e) {
            if (!wentAway(e)) throw e;
        }
        return ask.ask();
    }

    static boolean wentAway(Throwable thrown) {
        for (Throwable t = thrown; t != null; t = t.getCause()) if (t instanceof GamePortGone) return true;
        return false;
    }
}
