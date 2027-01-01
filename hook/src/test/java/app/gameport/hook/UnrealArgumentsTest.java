package app.gameport.hook;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class UnrealArgumentsTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    private static String read(File file) throws IOException {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    @Test
    public void theArgumentsFollowTheApkLineAndLeaveWithThem() throws IOException {
        File file = new File(folder.getRoot(), "UnrealGame/Game/UECommandLine.txt");
        UnrealArguments.apply(file, "../../Game.uproject", "-vr");
        assertEquals("../../Game.uproject -vr", read(file));
        UnrealArguments.apply(file, "../../Game.uproject", null);
        assertFalse(file.exists());
    }

    @Test
    public void aFileOfTheGameIsLeftAlone() throws IOException {
        File file = folder.newFile("UECommandLine.txt");
        Files.write(file.toPath(), "own".getBytes(StandardCharsets.UTF_8));
        UnrealArguments.apply(file, "", "-vr");
        UnrealArguments.apply(file, "", null);
        assertEquals("own", read(file));
    }
}
