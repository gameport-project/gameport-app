package app.gameport.hook;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.file.Files;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class GraphicsCacheTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    private File files() throws Exception {
        File files = temp.newFolder("files");
        for (String name : GraphicsCache.FOLDERS) {
            File folder = new File(files, name);
            assertTrue(folder.mkdirs());
            Files.write(new File(folder, "chunk").toPath(), name.getBytes());
        }
        Files.write(new File(files, "SaveGames").toPath(), "save".getBytes());
        return files;
    }

    @Test
    public void theCachesAreRenamedNotDeletedAndTheRestIsLeftAlone() throws Exception {
        File files = files();
        assertEquals(2, GraphicsCache.putAside(files));
        for (String name : GraphicsCache.FOLDERS) {
            assertFalse(new File(files, name).exists());
            assertTrue(new File(files, name + ".bak/chunk").exists());
        }
        assertTrue(new File(files, "SaveGames").exists());
    }

    @Test
    public void onlyOneCopyIsKept() throws Exception {
        File files = files();
        GraphicsCache.putAside(files);
        File again = new File(files, "RHICache");
        assertTrue(again.mkdirs());
        Files.write(new File(again, "newer").toPath(), "x".getBytes());
        GraphicsCache.putAside(files);
        assertTrue(new File(files, "RHICache.bak/newer").exists());
        assertFalse(new File(files, "RHICache.bak/chunk").exists());
    }

    @Test
    public void nothingToPutAsideIsNotAnError() throws Exception {
        assertEquals(0, GraphicsCache.putAside(temp.newFolder("empty")));
    }

    @Test
    public void aBuildThatIsNotRememberedPutsTheCachesAsideOnceThenLeavesThemAlone() throws Exception {
        File files = files();
        File marker = new File(temp.newFolder("internal"), "graphics_build");
        assertEquals(2, GraphicsCache.refreshForBuild(files, marker, "1.0:5"));
        assertTrue(new File(files, "RHICache").mkdirs());
        assertEquals(0, GraphicsCache.refreshForBuild(files, marker, "1.0:5"));
        assertTrue(new File(files, "RHICache").exists());
        assertEquals(1, GraphicsCache.refreshForBuild(files, marker, "1.1:6"));
    }

    @Test
    public void aGraphicsCrashIsRecognisedByItsThread() {
        assertTrue(GraphicsCache.isGraphicsCrash("F libc    : Fatal signal 11 (SIGSEGV), code 1 (SEGV_MAPERR), fault addr 0x8 in tid 32124 (RHIThread), pid 29931 (meport)"));
        assertTrue(GraphicsCache.isGraphicsCrash("Fatal signal 11 (SIGSEGV), code 1, fault addr 0x1e in tid 29677 (RenderThread 3), pid 26444 (x)"));
        assertFalse(GraphicsCache.isGraphicsCrash("Fatal signal 11 (SIGSEGV), code 1, fault addr 0x1e in tid 1 (GameThread), pid 26444 (x)"));
        // The process name that ends the line is not the thread.
        assertFalse(GraphicsCache.isGraphicsCrash("Fatal signal 11 (SIGSEGV), code 1, fault addr 0x1e in tid 5 (GameThread), pid 9 (com.x.renderer)"));
        assertFalse(GraphicsCache.isGraphicsCrash("Fatal signal 11 (SIGSEGV), code 1, fault addr 0x1e in tid 5 (UnityMain), pid 9 (hi.rhiyes.game)"));
        assertFalse(GraphicsCache.isGraphicsCrash("something else"));
        assertFalse(GraphicsCache.isGraphicsCrash(null));
    }

    @Test
    public void aCrashNoteIsTakenOnce() throws Exception {
        File files = files();
        File marker = new File(temp.newFolder("internal"), "graphics_crashed");
        assertFalse(GraphicsCache.takeCrash(files, marker));
        assertTrue(new File(files, "RHICache").exists());
        GraphicsCache.noteCrash(marker);
        assertTrue(GraphicsCache.takeCrash(files, marker));
        assertFalse(new File(files, "RHICache").exists());
        assertFalse(GraphicsCache.takeCrash(files, marker));
    }
}
