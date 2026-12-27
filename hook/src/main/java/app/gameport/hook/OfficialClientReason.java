package app.gameport.hook;

import java.io.IOException;

/** Why Valve's own Steam client is not used by the game, in the words given to GamePort (OfficialClientProblem there reads them). */
public final class OfficialClientReason {
    /** GamePort does not have the file: it says itself whether it is on its way or could not be downloaded. */
    public static final String NO_FILE = "no_file";
    public static final String NOT_STARTED = "not_started";
    public static final String REFUSED = "refused";
    public static final String NO_ANSWER = "no_answer";

    // What says nothing of the client itself.
    public static final String LATE = "late";
    public static final String NOT_LISTED = "not_listed";
    public static final String NO_SESSION = "no_session";
    public static final String STORAGE = "storage";
    /** The game was prepared for another account than the one GamePort is signed in with. */
    public static final String OTHER_ACCOUNT = "other_account";

    /** Something that keeps the client from being started, and its reason. */
    static final class Problem extends IOException {
        final String reason;

        Problem(String reason, String message) {
            super(message);
            this.reason = reason;
        }
    }

    private OfficialClientReason() {}

    /**
     * The reason the stand-in gives as a number (Failure in gp_duo.cpp): 0 when the client was never handed over, because the game had stopped waiting. The stand-in itself tells a silence
     * that says something from a game that did not wait long enough.
     */
    public static String of(int failure) {
        switch (failure) {
            case 1: return NOT_STARTED;
            case 2: return REFUSED;
            case 3: return NO_ANSWER;
            case 5: return NOT_LISTED;
            case 6: return OTHER_ACCOUNT;
            default: return LATE;
        }
    }
}
