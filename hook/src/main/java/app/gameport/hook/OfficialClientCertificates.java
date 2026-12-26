package app.gameport.hook;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

/** The certificate authorities of the device, in one file: Valve's Steam client does not know where Android keeps them. */
final class OfficialClientCertificates {
    private OfficialClientCertificates() {}

    /** Joins the files of the first of [folders] that has any. What goes wrong is the storage of the device, never the client: a full disk above all. */
    static void write(File target, File... folders) throws OfficialClientReason.Problem {
        File[] found = null;
        for (File folder : folders) {
            found = folder.listFiles();
            if (found != null && found.length > 0) break;
        }
        if (found == null || found.length == 0) throw new OfficialClientReason.Problem(OfficialClientReason.STORAGE, "the certificates of the device cannot be read");
        byte[] buffer = new byte[16 * 1024];
        try (FileOutputStream out = new FileOutputStream(target)) {
            for (File one : found) {
                try (InputStream in = new FileInputStream(one)) {
                    for (int read; (read = in.read(buffer)) >= 0; ) out.write(buffer, 0, read);
                }
                out.write('\n');
            }
        } catch (IOException e) {
            throw new OfficialClientReason.Problem(OfficialClientReason.STORAGE, "the certificates could not be written: " + e.getMessage());
        }
    }
}
