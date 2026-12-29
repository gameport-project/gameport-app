package app.gameport.hook;

/** GamePort was stopped while a call of the game was with it: nothing is known of what became of the call. The next one starts GamePort again. */
final class GamePortGone extends IllegalStateException {
    GamePortGone(String message, Throwable cause) {
        super(message, cause);
    }
}
