package app.gameport.hook;

import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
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
    static void begin(final Context context, final Runnable otherwise) {
        try {
            System.loadLibrary("steamclient");
            expect();
            pending = true;
            tellsSteam = true;
            mark(context, Long.MAX_VALUE);
        } catch (Throwable t) {
            Log.w(TAG, "official Steam client: the stand-in of this game cannot run it", t);
            otherwise.run();
            return;
        }
        Thread worker = new Thread(new Runnable() {
            @Override public void run() {
                boolean official = false;
                try {
                    prepare(context);
                    official = outcome();
                } catch (Throwable t) {
                    // The message only: nothing of what GamePort answered.
                    giveUp(t.getClass().getSimpleName() + ": " + t.getMessage());
                }
                tellsSteam = official;
                Log.i(TAG, "official Steam client: " + (official ? "answers this game" : "not used"));
                try {
                    Bundle told = new Bundle();
                    told.putBoolean("on", official);
                    Calls.call(context, Owner.cloud(context), "official_client_state", context.getPackageName(), told);
                } catch (Throwable t) {
                    Log.w(TAG, "GamePort could not be told who answers the game", t);
                }
                pending = false;
                if (!official) otherwise.run();
            }
        }, "gameport-steam-client");
        worker.setDaemon(true);
        worker.start();
    }

    private static void prepare(Context context) throws IOException {
        File root = root(context);
        File home = new File(root, "home");
        File library = new File(new File(root, OfficialClientBuild.SHA256.substring(0, 12)), OfficialClientBuild.LIBRARY);
        // What the client kept of the last session: it is given a session at each start.
        delete(new File(home, "Steam/config"));
        if (!home.isDirectory() && !home.mkdirs()) throw new IOException("no folder for the client");
        if (!CheckedCopy.is(library, OfficialClientBuild.SHA256, OfficialClientBuild.SIZE)) {
            delete(library.getParentFile());
            Uri from = Owner.cloud(context).buildUpon().appendPath("steam_client").appendQueryParameter("pkg", context.getPackageName())
                    .appendQueryParameter("sha256", OfficialClientBuild.SHA256).build();
            ParcelFileDescriptor file = Calls.openFile(context, from, "r");
            if (file == null) throw new IOException("GamePort does not have the client yet");
            try (InputStream in = new ParcelFileDescriptor.AutoCloseInputStream(file)) {
                CheckedCopy.write(in, library, OfficialClientBuild.SHA256, OfficialClientBuild.SIZE);
            }
        }
        File certificates = new File(root, "certificates.pem");
        writeCertificates(certificates);

        Bundle session = Calls.call(context, Owner.cloud(context), "official_client", context.getPackageName(), null);
        String token = session == null ? null : session.getString("token");
        if (token == null || token.isEmpty()) throw new IOException("GamePort gave no session" + (session == null ? "" : " (" + session.getString("why") + ")"));
        start(library.getParent(), home.getPath(), certificates.getPath(), token, session.getString("account"), session.getLong("steamId"), session.getInt("appId"));
    }

    /** The certificate authorities of the device, in one file: the client does not know where Android keeps them. */
    private static void writeCertificates(File target) throws IOException {
        File[] found = new File("/apex/com.android.conscrypt/cacerts").listFiles();
        if (found == null || found.length == 0) found = new File("/system/etc/security/cacerts").listFiles();
        if (found == null || found.length == 0) throw new IOException("the certificates of the device cannot be read");
        byte[] buffer = new byte[16 * 1024];
        try (FileOutputStream out = new FileOutputStream(target)) {
            for (File one : found) {
                try (InputStream in = new FileInputStream(one)) {
                    for (int read; (read = in.read(buffer)) >= 0; ) out.write(buffer, 0, read);
                }
                out.write('\n');
            }
        }
    }

    private static void delete(File file) {
        // A link is removed, never followed.
        File[] inside = java.nio.file.Files.isSymbolicLink(file.toPath()) ? null : file.listFiles();
        if (inside != null) for (File one : inside) delete(one);
        file.delete();
    }
}
