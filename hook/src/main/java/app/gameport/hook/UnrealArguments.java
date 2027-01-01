package app.gameport.hook;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * Launch arguments for an Unreal game. A published Unreal game ignores what the intent that starts it says, and reads one line from
 * a command line file in its private folder, which replaces the one of its APK. The file written here holds the APK's line followed by the
 * arguments, and a mark beside it says GamePort wrote it, so that it is only ever removed when it is GamePort's own.
 */
public final class UnrealArguments {
    private static final String MARK = ".gameport";

    private UnrealArguments() {}

    /** Writes [file] for [arguments], or removes the one GamePort had written when there is none. */
    public static void apply(File file, String apkLine, String arguments) throws IOException {
        File mark = new File(file.getPath() + MARK);
        if (arguments == null || arguments.trim().isEmpty()) {
            if (mark.exists()) {
                Files.deleteIfExists(file.toPath());
                Files.delete(mark.toPath());
            }
            return;
        }
        // A file GamePort did not write belongs to the game: it is left as it is.
        if (file.exists() && !mark.exists()) return;
        File folder = file.getParentFile();
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("no folder for the command line");
        String first = apkLine == null ? "" : apkLine.split("\\R", 2)[0].trim();
        Files.write(mark.toPath(), new byte[0]);
        Files.write(file.toPath(), (first + " " + arguments.trim()).trim().getBytes(StandardCharsets.UTF_8));
    }
}
