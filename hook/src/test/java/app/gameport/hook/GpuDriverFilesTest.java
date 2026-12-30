package app.gameport.hook;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class GpuDriverFilesTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    private static final String SHA_DRIVER = "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824"; // "hello"

    private static GpuDriverFiles.Choice choice(String key) {
        return new GpuDriverFiles.Choice("turnip-26.3.0-r9", key, "nolrz", "fences,density", new String[] {"libvulkan_freedreno.so:" + SHA_DRIVER, "libmain_hook.so:" + SHA_DRIVER});
    }

    private static final GpuDriverFiles.Source HELLO = new GpuDriverFiles.Source() {
        @Override public InputStream open(String id, String name) {
            return new ByteArrayInputStream("hello".getBytes(StandardCharsets.UTF_8));
        }
    };

    private static final GpuDriverFiles.Processes NONE = new GpuDriverFiles.Processes() {
        @Override public boolean alive(int pid) {
            return false;
        }
    };

    private void write(File dir, String name, String text) throws IOException {
        Files.write(new File(dir, name).toPath(), text.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    public void placesTheDriverAndItsHelpers() throws IOException {
        File dir = folder.newFolder();
        GpuDriverFiles files = new GpuDriverFiles(dir);
        File driver = files.place(choice("a@1"), HELLO);
        assertEquals(new File(dir, "turnip-26.3.0-r9/libvulkan_freedreno.so"), driver);
        assertTrue(new File(files.hooks(), "libmain_hook.so").isFile());
    }

    @Test
    public void refusesAFileThatIsNotTheExpectedOne() throws IOException {
        GpuDriverFiles files = new GpuDriverFiles(folder.newFolder());
        GpuDriverFiles.Choice wrong = new GpuDriverFiles.Choice("turnip-26.3.0-r9", "a@1", "", "", new String[] {"libvulkan_freedreno.so:0000"});
        assertThrows(IOException.class, () -> files.place(wrong, HELLO));
    }

    @Test
    public void aStartThatDiedIsNotTriedAgain() throws IOException {
        File dir = folder.newFolder();
        GpuDriverFiles files = new GpuDriverFiles(dir);
        write(dir, "trying", "a@1 42\n");
        assertTrue(files.failed(choice("a@1"), 7, NONE));
        assertTrue("remembered", files.failed(choice("a@1"), 8, NONE));
        assertFalse("a new choice is tried", files.failed(choice("a@2"), 8, NONE));
    }

    @Test
    public void anotherProcessStillStartingIsNotAFailure() throws IOException {
        File dir = folder.newFolder();
        write(dir, "trying", "a@1 42\n");
        assertFalse(new GpuDriverFiles(dir).failed(choice("a@1"), 7, pid -> pid == 42));
    }

    @Test
    public void theChoiceIsKeptForAStartWithoutGamePort() throws IOException {
        GpuDriverFiles files = new GpuDriverFiles(folder.newFolder());
        files.keep(choice("a@1"));
        assertEquals("a@1", files.kept().key);
        assertEquals("nolrz", files.kept().debug);
        assertEquals("fences,density", files.kept().quirks);
        assertEquals(2, files.kept().files.length);
        files.keep(null);
        assertNull(files.kept());
    }
}
