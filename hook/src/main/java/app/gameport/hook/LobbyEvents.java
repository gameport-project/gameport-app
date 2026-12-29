package app.gameport.hook;

/**
 * The lines of a run that tell what became of Valve's Steam client and of the calls to the lobbies and the network, as the hook and the stand-in write them: kept apart for a problem report,
 * so that a long log does not lose them. They hold results, states, counts and times, never anything of the account.
 */
public final class LobbyEvents {
    private static final String[] TAGS = {" GPHook ", " GPSteam"};
    private static final String[] MARKS = {"official Steam client", "Steam lobbies", "Steam online:"};

    private LobbyEvents() {}

    public static boolean is(String line) {
        boolean ours = false;
        for (String tag : TAGS) ours |= line.contains(tag);
        if (!ours) return false;
        for (String mark : MARKS) if (line.contains(mark)) return true;
        return false;
    }
}
