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
 * Valve's own Steam client inside the game, in place of GamePort's stand-in, for a game whose player turned it on: real lobbies and the list of servers need it. The stand-in loads it, signs
 * it in with the player's account, and passes it the game's calls. Whatever goes wrong before the game's first call, the stand-in answers as usual.
 *
 * The session of the account is asked from GamePort at each start, last, and handed over in memory. The client itself keeps what it wants in its folder, which is private to the game, is
 * left out of the device's backups, and is deleted once the player turned the option off.
 */
final class SteamHost {
    private static final String TAG = "GPHook";

    /** True until it is known who answers the game, and GamePort knows it too. */
    private static volatile boolean pending;

    private SteamHost() {}

    /** Whether the official client is on its way or answers the game: GamePort is told so at each sign of life. */
    private static volatile boolean tellsSteam;

    static boolean tellsSteam() {
        return tellsSteam;
    }

    static boolean pending() {
        return pending;
    }

    private static native void expect();
    private static native void giveUp(String why);
    private static native void start(String folder, String home, String certificates, String token, String account, long steamId, int appId);
    /** Waits until it is known who answers the game: true when it is the official client. */
    private static native boolean outcome();
    /** Why it is not, as a number (see {@link OfficialClientReason#of}). */
    private static native int failure();
    /** What Steam answered when it refused the session, else 0. */
    private static native int refusal();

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

    /** Announces the client to the stand-in at once, then prepares it aside. [otherwise] runs when the stand-in answers in the end. */
    static void begin(final Context context, final android.os.IBinder life, final Runnable otherwise) {
        try {
            System.loadLibrary("steamclient");
            expect();
            pending = true;
            tellsSteam = true;
            mark(context, Long.MAX_VALUE);
        } catch (Throwable t) {
            Log.w(TAG, "official Steam client: the stand-in of this game cannot run it", t);
            Thread teller = new Thread(new Runnable() {
                @Override public void run() { tell(context, false, OfficialClientReason.NOT_STARTED, 0); }
            }, "gameport-steam-client");
            teller.setDaemon(true);
            teller.start();
            otherwise.run();
            return;
        }
        Thread worker = new Thread(new Runnable() {
            @Override public void run() {
                boolean official = false;
                String reason = OfficialClientReason.NOT_STARTED;
                int result = 0;
                try {
                    prepare(context, life);
                    long started = android.os.SystemClock.elapsedRealtime();
                    official = outcome();
                    if (!official) {
                        reason = OfficialClientReason.of(failure(), android.os.SystemClock.elapsedRealtime() - started);
                        result = refusal();
                    }
                } catch (Throwable t) {
                    if (t instanceof OfficialClientReason.Problem) reason = ((OfficialClientReason.Problem) t).reason;
                    // The message only: nothing of what GamePort answered.
                    giveUp(t.getClass().getSimpleName() + ": " + t.getMessage());
                }
                tellsSteam = official;
                Log.i(TAG, "official Steam client: " + (official ? "answers this game" : "not used"));
                tell(context, official, reason, result);
                pending = false;
                if (!official) otherwise.run();
            }
        }, "gameport-steam-client");
        worker.setDaemon(true);
        worker.start();
    }

    /** Tells GamePort who answers the game, and why when it is not the official client. */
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
            Log.w(TAG, "GamePort could not be told who answers the game", t);
        }
    }

    private static void prepare(Context context, android.os.IBinder life) throws IOException {
        File root = root(context);
        File home = new File(root, "home");
        File library = new File(new File(root, OfficialClientBuild.SHA256.substring(0, 12)), OfficialClientBuild.LIBRARY);
        // What the client kept of the last session: it is given a session at each start.
        delete(new File(home, "Steam/config"));
        if (!home.isDirectory() && !home.mkdirs()) throw new OfficialClientReason.Problem(OfficialClientReason.STORAGE, "no folder for the client");
        if (!CheckedCopy.is(library, OfficialClientBuild.SHA256, OfficialClientBuild.SIZE)) {
            delete(library.getParentFile());
            Uri from = Owner.cloud(context).buildUpon().appendPath("steam_client").appendQueryParameter("pkg", context.getPackageName())
                    .appendQueryParameter("sha256", OfficialClientBuild.SHA256).build();
            ParcelFileDescriptor file = null;
            try {
                file = Calls.openFile(context, from, "r");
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
        Bundle session = null;
        try {
            session = Calls.call(context, Owner.cloud(context), "official_client", context.getPackageName(), asked);
        } catch (RuntimeException e) {
            // GamePort went away: told below, like no answer.
        }
        String token = session == null ? null : session.getString("token");
        if (token == null || token.isEmpty()) throw new OfficialClientReason.Problem(OfficialClientReason.NO_SESSION, "GamePort gave no session" + (session == null ? "" : " (" + session.getString("why") + ")"));
        start(library.getParent(), home.getPath(), certificates.getPath(), token, session.getString("account"), session.getLong("steamId"), session.getInt("appId"));
    }

    private static void delete(File file) {
        // A link is removed, never followed.
        File[] inside = java.nio.file.Files.isSymbolicLink(file.toPath()) ? null : file.listFiles();
        if (inside != null) for (File one : inside) delete(one);
        file.delete();
    }
}
