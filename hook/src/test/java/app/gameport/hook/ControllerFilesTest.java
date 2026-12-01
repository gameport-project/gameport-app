package app.gameport.hook;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import org.junit.Test;

public class ControllerFilesTest {
    private static File folder() throws Exception {
        return Files.createTempDirectory("controllers").toFile();
    }

    private static void write(File file, String text) throws Exception {
        Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
    }

    private static String read(File file) throws Exception {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    @Test
    public void the_files_of_the_run_before_are_set_apart() throws Exception {
        File dir = folder();
        write(new File(dir, ControllerFiles.TABLES), "tables of the run before\n");
        write(new File(dir, ControllerFiles.USAGE), "usage of the run before\n");
        write(new File(dir, ControllerFiles.PREVIOUS_TABLES), "older\n");
        ControllerFiles.setPreviousApart(dir);
        assertFalse(new File(dir, ControllerFiles.TABLES).exists());
        assertFalse(new File(dir, ControllerFiles.USAGE).exists());
        assertEquals("tables of the run before\n", read(new File(dir, ControllerFiles.PREVIOUS_TABLES)));
        assertEquals("usage of the run before\n", read(new File(dir, ControllerFiles.PREVIOUS_USAGE)));
    }

    @Test
    public void a_run_that_wrote_nothing_leaves_the_previous_files_as_they_were() throws Exception {
        File dir = folder();
        write(new File(dir, ControllerFiles.PREVIOUS_TABLES), "kept\n");
        ControllerFiles.setPreviousApart(dir);
        assertEquals("kept\n", read(new File(dir, ControllerFiles.PREVIOUS_TABLES)));
        assertFalse(new File(dir, ControllerFiles.PREVIOUS_USAGE).exists());
        ControllerFiles.setPreviousApart(null);  // never throws
    }

    @Test
    public void a_long_file_is_cut_at_the_last_whole_line() {
        byte[] text = "one\ntwo\nthree\n".getBytes(StandardCharsets.UTF_8);
        assertArrayEquals("one\ntwo\n".getBytes(StandardCharsets.UTF_8), ControllerFiles.capped(text, 10));
        assertArrayEquals(text, ControllerFiles.capped(text, 100));
        assertNull(ControllerFiles.capped(null, 10));
        assertTrue(ControllerFiles.capped("no line break".getBytes(StandardCharsets.UTF_8), 5).length == 0);
    }
}
