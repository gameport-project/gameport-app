package app.gameport.hook;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** Puts a file in place only when it is exactly the expected one. */
public final class CheckedCopy {
    private CheckedCopy() {}

    /** Whether [file] is there and is the one of that fingerprint. */
    public static boolean is(File file, String sha256, long size) throws IOException {
        if (!file.isFile() || file.length() != size) return false;
        try (InputStream in = new FileInputStream(file)) {
            return sha256.equals(copy(in, null, size));
        }
    }

    /** Writes [in] to [target], read-only, or throws and leaves nothing: more bytes than expected, fewer, or other ones. */
    public static void write(InputStream in, File target, String sha256, long size) throws IOException {
        File folder = target.getParentFile();
        if (folder != null && !folder.isDirectory() && !folder.mkdirs()) throw new IOException("no folder for " + target.getName());
        File part = File.createTempFile(target.getName(), ".part", folder);
        try {
            String got;
            try (FileOutputStream out = new FileOutputStream(part)) {
                got = copy(in, out, size);
                out.getFD().sync();
            }
            if (part.length() != size || !sha256.equals(got)) throw new IOException(target.getName() + " is not the expected file");
            // A library that its own program can write is refused by the newest versions of Android.
            if (!part.setReadOnly() || !part.renameTo(target)) throw new IOException("could not place " + target.getName());
        } finally {
            part.delete();
        }
    }

    private static String copy(InputStream in, FileOutputStream out, long most) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
        byte[] buffer = new byte[256 * 1024];
        long total = 0;
        for (int read; (read = in.read(buffer)) >= 0; ) {
            total += read;
            if (total > most) throw new IOException("longer than expected");
            digest.update(buffer, 0, read);
            if (out != null) out.write(buffer, 0, read);
        }
        StringBuilder text = new StringBuilder();
        for (byte b : digest.digest()) text.append(String.format("%02x", b & 0xff));
        return text.toString();
    }
}
