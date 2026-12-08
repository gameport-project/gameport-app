package app.gameport.hook;

import android.content.Context;
import android.os.Bundle;
import android.util.Log;
import java.io.File;
import java.util.Map;

/**
 * Names the game's expansion files in its own folder before the engine opens them, with the rule GamePort runs too ([ObbRule], the same code): on devices where
 * GamePort cannot write that folder, the game can. GamePort hands over what the rule reads (the engine sheet of the APK, the plan of the build, the version codes);
 * the folder is listed here. Renames only, under the folder's lock, never a deletion. What it saw and did goes back to GamePort for a problem report.
 * Anything that goes wrong leaves the folder as it was and the game starts as it would have.
 */
final class ObbAtLaunch {
    private static final String TAG = "GPHook";

    private ObbAtLaunch() {}

    static void run(Context context) {
        try {
            String pkg = context.getPackageName();
            Bundle answer = Calls.call(context, Owner.cloud(context), "obb_rule", pkg, null);
            ObbRule.Input input = ObbRule.Input.decode(answer == null ? null : answer.getString("rule"));
            if (input == null) return;
            File dir = context.getObbDir();
            if (dir == null) return;
            ObbRule.Outcome outcome = ObbRule.run(input, new ObbRule.FileContentCheck(dir), new ObbRule.FolderFs(dir));
            if (!outcome.done.isEmpty()) Log.i(TAG, "expansion files renamed by the hook: " + outcome.done);
            Bundle journal = new Bundle();
            journal.putString("journal", "files seen by the hook: " + listing(new ObbRule.FolderFs(dir).list()) + "\n" + outcome.journal);
            Calls.call(context, Owner.cloud(context), "obb_journal", pkg, journal);
        } catch (Throwable t) {
            Log.w(TAG, "the expansion files were not looked at", t);
        }
    }

    private static String listing(Map<String, Long> files) {
        if (files == null) return "the folder cannot be listed";
        if (files.isEmpty()) return "none";
        StringBuilder out = new StringBuilder();
        for (Map.Entry<String, Long> e : files.entrySet()) {
            if (out.length() > 0) out.append(", ");
            out.append(e.getKey()).append(" (").append(e.getValue()).append(" bytes)");
        }
        return out.toString();
    }
}
