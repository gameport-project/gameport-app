package app.gameport.hook;

import android.content.ContentProviderClient;
import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.RemoteException;

import java.io.IOException;

/**
 * The calls of the game to GamePort. They go through an unstable connection to its provider: when GamePort is stopped (a headset does it a few
 * seconds after a game starts, to free memory), a call in flight fails, and the game goes on. Through the usual connection, Android stops every
 * process that depends on the provider of a process that dies, and the game would be stopped with GamePort.
 */
final class Calls {
    private Calls() {}

    /**
     * Same as {@code ContentResolver.openFileDescriptor}, through the same unstable connection: the usual one ties the game to GamePort's life, and the game was stopped
     * with it when the headset stopped GamePort while a file was being opened. Null when GamePort gives nothing; the descriptor stays valid once GamePort is gone.
     */
    static ParcelFileDescriptor openFile(Context context, Uri uri, String mode) throws IOException {
        ContentProviderClient client = context.getContentResolver().acquireUnstableContentProviderClient(uri);
        if (client == null) return null;
        try {
            return client.openFile(uri, mode);
        } catch (RemoteException e) {
            throw new IOException("GamePort went away while opening " + uri.getLastPathSegment(), new GamePortGone("while opening a file", e));
        } finally {
            client.close();
        }
    }

    /** The same, asked once more when GamePort was stopped while it had the question: for the ones a game has no second chance to ask. */
    static Bundle callAgain(final Context context, final Uri uri, final String method, final String arg, final Bundle extras) {
        try {
            return Again.once(new Again.Ask<Bundle>() {
                @Override public Bundle ask() { return call(context, uri, method, arg, extras); }
            });
        } catch (IOException e) {
            // A call throws none.
            throw new IllegalStateException(e);
        }
    }

    /** Same as {@code ContentResolver.call}: the answer, or null when GamePort gave none; a {@link GamePortGone} when it was stopped meanwhile. */
    static Bundle call(Context context, Uri uri, String method, String arg, Bundle extras) {
        ContentProviderClient client = context.getContentResolver().acquireUnstableContentProviderClient(uri);
        if (client == null) return null;
        try {
            return client.call(method, arg, extras);
        } catch (RemoteException e) {
            throw new GamePortGone("GamePort went away during " + method, e);
        } finally {
            client.close();
        }
    }
}
