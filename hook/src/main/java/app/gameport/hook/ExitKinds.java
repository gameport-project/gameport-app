package app.gameport.hook;

/** What the system's reason for the end of a process (Android's {@code ApplicationExitInfo}, 11 and later) says. */
public final class ExitKinds {
    private static final int SIGNALED = 2, CRASH = 4, CRASH_NATIVE = 5;

    private ExitKinds() {}

    /** Whether the process crashed: not when it was closed, stopped by the player or the system, or ran out of memory. */
    public static boolean crashed(int reason, int status) {
        // Horizon reports some native crashes as "signaled" with the fault signal as status.
        return reason == CRASH || reason == CRASH_NATIVE || (reason == SIGNALED && (status == 4 || status == 6 || status == 7 || status == 8 || status == 11));
    }
}
