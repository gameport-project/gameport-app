package app.gameport.hook;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

import java.io.File;
import java.nio.file.Files;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class OfficialClientReasonTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @Test public void theNumbersOfTheStandIn() {
        String[] expected = {"late", "not_started", "refused", "no_answer", "late", "not_listed", "late"};
        for (int i = 0; i < expected.length; i++) assertEquals(expected[i], OfficialClientReason.of(i, OfficialClientReason.SILENCE_MS));
    }

    @Test public void aShortSilenceSaysNothing() {
        for (long waited : new long[] {0, 5_000, OfficialClientReason.SILENCE_MS - 1}) {
            assertEquals("late", OfficialClientReason.of(3, waited));
            // What Steam or the client said is known at once.
            assertEquals("refused", OfficialClientReason.of(2, waited));
            assertEquals("not_started", OfficialClientReason.of(1, waited));
        }
        assertEquals("no_answer", OfficialClientReason.of(3, 10_000));
    }

    @Test public void theCertificatesAreJoined() throws Exception {
        File from = folder.newFolder("certificates");
        Files.write(new File(from, "one").toPath(), new byte[] {'a'});
        File target = new File(folder.getRoot(), "all.pem");
        OfficialClientCertificates.write(target, new File(folder.getRoot(), "absent"), from);
        assertArrayEquals(new byte[] {'a', '\n'}, Files.readAllBytes(target.toPath()));
    }

    @Test public void certificatesThatCannotBeWrittenAreTheStorageOfTheDevice() throws Exception {
        File from = folder.newFolder("certificates");
        Files.write(new File(from, "one").toPath(), new byte[] {'a'});
        File[][] tries = {{new File(folder.getRoot(), "absent/all.pem"), from}, {new File(folder.getRoot(), "all.pem"), new File(folder.getRoot(), "absent")}};
        for (File[] one : tries) {
            try {
                OfficialClientCertificates.write(one[0], one[1]);
                fail("nothing was thrown");
            } catch (OfficialClientReason.Problem e) {
                assertEquals("storage", e.reason);
            }
        }
    }
}
