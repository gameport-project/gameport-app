package app.gameport.hook;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Scanner;
import java.util.Set;
import java.util.TreeMap;
import org.junit.Test;

/**
 * Runs the shared table of cases (obb-cases.txt) the way the hook runs the rule in the game's process: on a folder it lists itself. GamePort's tests run the same table
 * through its own folder code (ExpansionFilesRuleTableTest in core/install), so both sides are held to the same decisions.
 */
public class ObbCaseTableTest {
    /** One case of the table. */
    static final class Case {
        String name;
        String engine = "other";
        List<String> formats = new ArrayList<>();
        long c;
        long v0;
        String packageName;
        List<String> others = new ArrayList<>();
        List<ObbRule.PlanFile> plan;
        Map<String, Long> folder = new TreeMap<>();
        Set<Long> apkSizes;
        Boolean sameBuild;
        boolean cleanup;
        List<String> expect = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        Map<String, Long> after;
    }

    static List<Case> read(InputStream in) {
        List<Case> cases = new ArrayList<>();
        Case current = null;
        Scanner scanner = new Scanner(in, StandardCharsets.UTF_8.name());
        while (scanner.hasNextLine()) {
            String line = scanner.nextLine().trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String word = line.split(" ", 2)[0];
            String rest = line.length() > word.length() ? line.substring(word.length() + 1) : "";
            if (word.equals("case")) {
                current = new Case();
                current.name = rest;
            } else if (word.equals("end")) {
                cases.add(current);
                current = null;
            } else if (word.equals("engine")) current.engine = rest;
            else if (word.equals("format")) current.formats.add(rest);
            else if (word.equals("codes")) {
                current.c = Long.parseLong(rest.split(" ")[0]);
                current.v0 = Long.parseLong(rest.split(" ")[1]);
            } else if (word.equals("package")) {
                String[] parts = rest.split(" ");
                current.packageName = parts[0];
                for (int i = 1; i < parts.length; i++) current.others.add(parts[i]);
            } else if (word.equals("plan")) {
                if (current.plan == null) current.plan = new ArrayList<>();
                current.plan.add(new ObbRule.PlanFile(rest.split(" ", 2)[1], Long.parseLong(rest.split(" ", 2)[0]), null));
            } else if (word.equals("folder")) current.folder.put(rest.split(" ", 2)[1], Long.parseLong(rest.split(" ", 2)[0]));
            else if (word.equals("after")) {
                if (current.after == null) current.after = new TreeMap<>();
                current.after.put(rest.split(" ", 2)[1], Long.parseLong(rest.split(" ", 2)[0]));
            } else if (word.equals("apksizes")) {
                current.apkSizes = new HashSet<>();
                for (String s : rest.split(" ")) current.apkSizes.add(Long.parseLong(s));
            } else if (word.equals("samebuild")) current.sameBuild = Boolean.valueOf(rest);
            else if (word.equals("cleanup")) current.cleanup = true;
            else if (word.equals("expect")) current.expect.add(rest);
            else if (word.equals("missing")) current.missing.add(rest);
            else throw new IllegalArgumentException("unknown line: " + line);
        }
        return cases;
    }

    static ObbRule.Input inputOf(Case k) {
        return new ObbRule.Input()
                .sheet(ObbRule.Sheet.fromFormats(k.engine, k.formats))
                .plan(k.plan, k.plan == null ? null : "stored")
                .codes(k.c, k.v0)
                .packages(k.packageName, k.others)
                .apkSizes(k.apkSizes)
                .sameBuild(k.sameBuild)
                .cleanup(k.cleanup);
    }

    static String describe(ObbRule.Op op) {
        return op.type + " " + op.from + (op.to == null ? "" : " -> " + op.to);
    }

    @Test
    public void everyCaseOfTheSharedTableHoldsInTheHook() {
        List<Case> cases = read(getClass().getClassLoader().getResourceAsStream("obb-cases.txt"));
        assertTrue(cases.size() >= 10);
        for (Case k : cases) {
            Map<String, ObbRulePropertyTest.Content> files = new TreeMap<>();
            for (Map.Entry<String, Long> e : k.folder.entrySet()) files.put(e.getKey(), new ObbRulePropertyTest.Content(e.getValue(), e.getKey()));
            ObbRulePropertyTest.FakeFs fs = new ObbRulePropertyTest.FakeFs(files, Integer.MAX_VALUE);
            ObbRule.Outcome outcome = ObbRule.run(inputOf(k), null, fs);
            List<String> done = new ArrayList<>();
            for (ObbRule.Op op : outcome.decision.ops) if (op.type != ObbRule.OpType.DELETE) done.add(describe(op));
            for (ObbRule.Op op : outcome.deletions) done.add(describe(op));
            assertEquals(k.name + "\n" + outcome.journal, k.expect, done);
            List<String> missing = new ArrayList<>();
            for (ObbRule.PlanFile f : outcome.decision.missing) missing.add(f.name);
            assertEquals(k.name, new HashSet<>(k.missing), new HashSet<>(missing));
            if (k.after != null) assertEquals(k.name, k.after, fs.list());
        }
    }
}
