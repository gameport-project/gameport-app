package app.gameport.hook;

import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Valve's own Steam client next to GamePort's stand-in, for a game that has it on: the lobbies of Steam and its network need it, and it answers nothing else. The stand-in loads it,
 * signs it in with the player's account and hands it those calls (gp_duo.cpp). When it is not ready for the game's first call to a lobby or to the network, the stand-in answers these too, for
 * the whole run. GamePort alone tells Steam that the game is played, and gives its tickets as without the client.
 *
 * The session of the account is asked from GamePort at each start, last, and handed over in memory. The client itself keeps what it wants in its folder, which is private to the game, is
 * left out of the device's backups, and is deleted once the player turned the option off.
 */
final class SteamHost {
    private static final String TAG = "GPHook";

    /** The stand-in was told of the client: only then are its functions called. */
    private static volatile boolean announced;

    private SteamHost() {}

    private static native void expect();
    private static native void giveUp(String why);
    private static native void start(String folder, String home, String certificates, String token, String account, long steamId, int appId);
    /** Waits until it is known whether the client is ready for the game: true when it is. */
    private static native boolean outcome();
    /** Why it is not, as a number (see {@link OfficialClientReason#of}). */
    private static native int failure();
    /** What Steam answered when it refused the session, else 0. */
    private static native int refusal();
    /** Leaves the lobbies the game is in. */
    private static native void leaveLobbies();
    /** Leaves the lobbies and signs the client out. Waits for it at most that long. */
    private static native void leave(int mostMs);

    /** The last screen of the game is closed: nobody is left in its lobbies, even while the process stays. */
    static void closed() {
        try {
            if (announced) leaveLobbies();
        } catch (Throwable t) {
            Log.w(TAG, "official Steam client: the lobbies could not be left", t);
        }
    }

    /** The process is ending. A process that is killed says nothing: Steam closes its session when the connection falls. */
    static void end(int mostMs) {
        try {
            if (announced) leave(mostMs);
        } catch (Throwable t) {
            Log.w(TAG, "official Steam client: it could not be signed out", t);
        }
    }

    private static File root(Context context) {
        return new File(context.getNoBackupFilesDir(), "steam-client");
    }

    /** The option is off: nothing of the client stays, the account's session least of all. */
    static void forget(Context context) {
        File root = root(context);
        if (!root.exists()) return;
        mark(context, System.currentTimeMillis());
        delete(root);
    }

    /** Remembers until when runs of the game could hold the session (see {@link #couldHoldSession}). */
    private static void mark(Context context, long until) {
        try (FileOutputStream out = new FileOutputStream(new File(context.getNoBackupFilesDir(), "steam-client-until"))) {
            out.write(Long.toString(until).getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        } catch (IOException e) {
            Log.w(TAG, "could not note the use of the official Steam client", e);
        }
    }

    /** Whether the run that ended at [time] could hold the session of the account in its memory: what the system wrote of its crash then stays out of the reports. */
    static boolean couldHoldSession(Context context, long time) {
        File mark = new File(context.getNoBackupFilesDir(), "steam-client-until");
        if (!mark.exists()) return false;
        try {
            return time <= Long.parseLong(new String(java.nio.file.Files.readAllBytes(mark.toPath()), java.nio.charset.StandardCharsets.US_ASCII).trim());
        } catch (IOException | NumberFormatException e) {
            return true;
        }
    }

    /** Announces the client to the stand-in at once, then prepares it aside. */
    static void begin(final Context context, final android.os.IBinder life) {
        try {
            System.loadLibrary("steamclient");
            expect();
            announced = true;
            mark(context, Long.MAX_VALUE);
        } catch (Throwable t) {
            Log.w(TAG, "official Steam client: the stand-in of this game cannot run it", t);
            Thread teller = new Thread(new Runnable() {
                @Override public void run() { tell(context, false, OfficialClientReason.NOT_STARTED, 0); }
            }, "gameport-steam-client");
            teller.setDaemon(true);
            teller.start();
            return;
        }
        final long asked = android.os.SystemClock.elapsedRealtime();
        Log.i(TAG, "official Steam client: asked for this run");
        Thread worker = new Thread(new Runnable() {
            @Override public void run() {
                boolean official = false;
                String reason = OfficialClientReason.NOT_STARTED;
                int result = 0;
                try {
                    prepare(context, life);
                    official = outcome();
                    if (!official) {
                        reason = OfficialClientReason.of(failure());
                        result = refusal();
                    }
                } catch (Throwable t) {
                    if (t instanceof OfficialClientReason.Problem) reason = ((OfficialClientReason.Problem) t).reason;
                    // The message only: nothing of what GamePort answered.
                    giveUp(t.getClass().getSimpleName() + ": " + t.getMessage());
                }
                Log.i(TAG, "official Steam client: " + (official ? "ready for the lobbies and the network of this game" : "not used (" + reason + (result != 0 ? ", result " + result : "") + ")")
                        + ", " + (android.os.SystemClock.elapsedRealtime() - asked) + " ms after it was asked");
                tell(context, official, reason, result);
            }
        }, "gameport-steam-client");
        worker.setDaemon(true);
        worker.start();
    }

    /** Tells GamePort whether the client is ready for the game, and why when it is not. */
    private static void tell(Context context, boolean official, String reason, int result) {
        try {
            Bundle told = new Bundle();
            told.putBoolean("on", official);
            if (!official) {
                told.putString("reason", reason);
                told.putInt("result", result);
            }
            Calls.call(context, Owner.cloud(context), "official_client_state", context.getPackageName(), told);
        } catch (Throwable t) {
            Log.w(TAG, "GamePort could not be told whether the official Steam client is used", t);
        }
    }

    private static void prepare(final Context context, android.os.IBinder life) throws IOException {
        File root = root(context);
        File home = new File(root, "home");
        File library = new File(new File(root, OfficialClientBuild.SHA256.substring(0, 12)), OfficialClientBuild.LIBRARY);
        // What the client kept of the last session: it is given a session at each start.
        delete(new File(home, "Steam/config"));
        if (!home.isDirectory() && !home.mkdirs()) throw new OfficialClientReason.Problem(OfficialClientReason.STORAGE, "no folder for the client");
        if (!CheckedCopy.is(library, OfficialClientBuild.SHA256, OfficialClientBuild.SIZE)) {
            delete(library.getParentFile());
            final Uri from = Owner.cloud(context).buildUpon().appendPath("steam_client").appendQueryParameter("pkg", context.getPackageName())
                    .appendQueryParameter("sha256", OfficialClientBuild.SHA256).build();
            ParcelFileDescriptor file = null;
            try {
                file = Again.once(new Again.Ask<ParcelFileDescriptor>() {
                    @Override public ParcelFileDescriptor ask() throws IOException { return Calls.openFile(context, from, "r"); }
                });
            } catch (IOException e) {
                // Told below, like no answer: GamePort does not have it, or went away.
            }
            if (file == null) throw new OfficialClientReason.Problem(OfficialClientReason.NO_FILE, "GamePort does not have the client yet");
            try (InputStream in = new ParcelFileDescriptor.AutoCloseInputStream(file)) {
                CheckedCopy.write(in, library, OfficialClientBuild.SHA256, OfficialClientBuild.SIZE);
            } catch (IOException e) {
                // GamePort checked its own file: what goes wrong here is the space or the storage of the device.
                throw new OfficialClientReason.Problem(OfficialClientReason.STORAGE, "the client could not be copied: " + e.getMessage());
            }
        }
        File certificates = new File(root, "certificates.pem");
        OfficialClientCertificates.write(certificates, new File("/apex/com.android.conscrypt/cacerts"), new File("/system/etc/security/cacerts"));

        // With the witness of life of the game, so that GamePort knows when the process ends right after the client started.
        Bundle asked = new Bundle();
        asked.putBinder("life", life);
        putExits(context, asked);
        Bundle session = null;
        try {
            // Asked twice when GamePort is stopped meanwhile: without a session there is no playing together for the whole run.
            session = Calls.callAgain(context, Owner.cloud(context), "official_client", context.getPackageName(), asked);
        } catch (RuntimeException e) {
            // GamePort went away twice: told below, like no answer.
        }
        String token = session == null ? null : session.getString("token");
        if (token == null || token.isEmpty()) throw new OfficialClientReason.Problem(OfficialClientReason.NO_SESSION, "GamePort gave no session" + (session == null ? "" : " (" + session.getString("why") + ")"));
        Log.i(TAG, "official Steam client: its file and the session are there, starting it");
        start(library.getParent(), home.getPath(), certificates.getPath(), token, session.getString("account"), session.getLong("steamId"), session.getInt("appId"));
    }

    /** How the last processes of the game ended, so that GamePort tells a crash of the run before from a game that was closed. Before Android 11 nothing says it. */
    private static void putExits(Context context, Bundle asked) {
        if (android.os.Build.VERSION.SDK_INT < 30) return;
        try {
            android.app.ActivityManager manager = (android.app.ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            java.util.List<android.app.ApplicationExitInfo> exits = manager.getHistoricalProcessExitReasons(context.getPackageName(), 0, 5);
            int[] pids = new int[exits.size()];
            long[] times = new long[exits.size()];
            boolean[] crashed = new boolean[exits.size()];
            for (int i = 0; i < pids.length; i++) {
                android.app.ApplicationExitInfo exit = exits.get(i);
                pids[i] = exit.getPid();
                times[i] = exit.getTimestamp();
                crashed[i] = ExitKinds.crashed(exit.getReason(), exit.getStatus());
            }
            asked.putIntArray("exitPids", pids);
            asked.putLongArray("exitTimes", times);
            asked.putBooleanArray("exitCrashed", crashed);
        } catch (Throwable t) {
            Log.w(TAG, "how the last runs ended could not be read", t);
        }
    }

    private static void delete(File file) {
        // A link is removed, never followed.
        File[] inside = java.nio.file.Files.isSymbolicLink(file.toPath()) ? null : file.listFiles();
        if (inside != null) for (File one : inside) delete(one);
        file.delete();
    }
}
