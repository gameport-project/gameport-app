package app.gameport.hook;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

import java.io.IOException;
import org.junit.Test;

public class AgainTest {
    private int asked;

    private String ask(final Exception... failures) throws IOException {
        return Again.once(new Again.Ask<String>() {
            @Override public String ask() throws IOException {
                Exception failure = asked < failures.length ? failures[asked] : null;
                asked++;
                if (failure instanceof IOException) throw (IOException) failure;
                if (failure != null) throw (RuntimeException) failure;
                return "answer";
            }
        });
    }

    private static GamePortGone gone() {
        return new GamePortGone("stopped", null);
    }

    @Test
    public void anAnswerIsNotAskedForAgain() throws IOException {
        assertEquals("answer", ask());
        assertEquals(1, asked);
    }

    @Test
    public void aCutQuestionIsAskedOnceMore() throws IOException {
        assertEquals("answer", ask(gone()));
        assertEquals(2, asked);
    }

    @Test
    public void aFileWhoseOpeningWasCutToo() throws IOException {
        assertEquals("answer", ask(new IOException("opening", gone())));
        assertEquals(2, asked);
    }

    @Test
    public void onceOnly() throws IOException {
        try {
            ask(gone(), gone());
            fail("the second one counts");
        } catch (GamePortGone expected) {
            assertEquals(2, asked);
        }
    }

    @Test
    public void aRefusalIsNotAskedAgain() throws IOException {
        try {
            ask(new SecurityException("no"));
            fail("refused");
        } catch (SecurityException expected) {
            assertEquals(1, asked);
        }
    }
}
