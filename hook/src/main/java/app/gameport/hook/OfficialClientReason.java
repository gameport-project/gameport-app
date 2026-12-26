package app.gameport.hook;

import java.io.IOException;

/** Why Valve's own Steam client does not answer the game, in the words given to GamePort (OfficialClientProblem there reads them). */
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

    /**
     * How long the client must have stayed silent after it was started for that to say something of it. A game waits 15 s from the announcement of the client (GAME_WAITS_SECONDS in
     * gp_steam_host.cpp), and its start takes a part of them: with the whole 15 s, a game that calls Steam at launch could never be counted.
     */
    static final long SILENCE_MS = 10_000;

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
     * The reason the stand-in gives as a number (Failure in gp_steam_host.cpp): 0 when the client was never handed over, because the game had stopped waiting. [waitedMs] is the time since the
     * client was started: a silence shorter than {@link #SILENCE_MS} may only be a slow network, and says nothing.
     */
    public static String of(int failure, long waitedMs) {
        switch (failure) {
            case 1: return NOT_STARTED;
            case 2: return REFUSED;
            case 3: return waitedMs >= SILENCE_MS ? NO_ANSWER : LATE;
            case 5: return NOT_LISTED;
            default: return LATE;
        }
    }
}
