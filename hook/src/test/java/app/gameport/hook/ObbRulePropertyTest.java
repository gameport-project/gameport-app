package app.gameport.hook;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.Test;

/**
 * The properties of the rule, on every state the older naming rules can leave. Each trajectory installs a game with one of the rules GamePort shipped (taken from the git
 * history of ObbNames, ObbTroubleshoot and ExpansionFiles), then lives through upgrades and downgrades of GamePort, patches that raise the version code, Steam updates, a
 * change of package name and cuts in the middle of a renaming. The new rule is then applied, cut after any number of operations, and applied again.
 *
 * The file system is a map of names to contents (size and the build the bytes come from), so a same-size update is visible to the content check and to the assertions.
 */
public class ObbRulePropertyTest {
    private static final String[] RULES = {"R07", "R082", "R0942", "R07b", "Rnow"};
    private static final String[] KINDS = {"moss", "rm2", "unity", "own", "vertigo", "equal"};
    private static final int TRAJECTORIES = 1500;

    /** A file's bytes: how many, and which file of which build they are. */
    static final class Content {
        final long size;
        final String id;

        Content(long size, String id) {
            this.size = size;
            this.id = id;
        }

        @Override public boolean equals(Object o) {
            return o instanceof Content && ((Content) o).size == size && ((Content) o).id.equals(id);
        }

        @Override public int hashCode() {
            return id.hashCode() * 31 + (int) size;
        }

        @Override public String toString() {
            return size + "/" + id;
        }
    }

    /** A file the depot publishes. */
    static final class DepotFile {
        String role;
        Long num;
        String prefix;
        String suffix = "";
        boolean own;
        long size;
        String key;

        DepotFile copy() {
            DepotFile d = new DepotFile();
            d.role = role;
            d.num = num;
            d.prefix = prefix;
            d.suffix = suffix;
            d.own = own;
            d.size = size;
            d.key = key;
            return d;
        }
    }

    static final class Game {
        String kind;
        String declared;
        String renamed;
        long v0;
        int build;
        List<DepotFile> depot = new ArrayList<>();
        List<String> formats;
        String engine;

        Content content(DepotFile d) {
            return new Content(d.size, build + ":" + d.key);
        }
    }

    static final class State {
        long c;
        String p;
        boolean writable;
        Map<String, Content> files = new TreeMap<>();
    }

    // ---- names ----

    static String nm(String role, Long num, String pkg, String prefix, String suffix) {
        return (prefix != null ? prefix + "." : "") + role + (num != null ? "." + num : "") + "." + pkg + ".obb" + (suffix == null ? "" : suffix);
    }

    static String depotName(DepotFile d, String pkg) {
        if (d.own) return "Game " + d.role + "." + d.role + ".obb";
        return nm(d.role, d.num, pkg, d.prefix, d.suffix);
    }

    /** What the game really asks for at run time (the truth the rule must reach). */
    static String wanted(DepotFile d, Game g, long c, String p) {
        if (d.own) return nm(d.role, c, p, null, "");
        if (d.prefix != null) return nm(d.role, null, p, d.prefix, d.suffix);
        if (d.num == null) return nm(d.role, null, p, null, "");
        if (d.num == g.v0) return nm(d.role, c, p, null, "");
        return nm(d.role, d.num, p, null, "");
    }

    static final class Parsed {
        String prefix;
        String role;
        Long num;
        String suffix;
        boolean own;
    }

    static Parsed parse(String name, List<String> aliases) {
        StringBuilder alt = new StringBuilder();
        for (String a : aliases) alt.append(alt.length() == 0 ? "" : "|").append(Pattern.quote(a));
        Matcher m = Pattern.compile("(main|patch|overflow\\d+)(?:\\.(\\d+))?\\.(" + alt + ")\\.obb").matcher(name);
        if (m.matches()) {
            Parsed p = new Parsed();
            p.role = m.group(1);
            p.num = m.group(2) == null ? null : Long.valueOf(m.group(2));
            p.suffix = "";
            return p;
        }
        m = Pattern.compile("(.+)\\.(main|patch|overflow\\d+)\\.(" + alt + ")\\.obb(\\.[A-Za-z0-9_]+)?").matcher(name);
        if (m.matches()) {
            Parsed p = new Parsed();
            p.prefix = m.group(1);
            p.role = m.group(2);
            p.suffix = m.group(4) == null ? "" : m.group(4);
            return p;
        }
        m = Pattern.compile("(?:.*[._-])?(main|patch)\\.obb", Pattern.CASE_INSENSITIVE).matcher(name);
        if (m.matches()) {
            Parsed p = new Parsed();
            p.own = true;
            p.role = m.group(1).toLowerCase();
            p.suffix = "";
            return p;
        }
        return null;
    }

    static List<String> aliases(Game g, String p) {
        List<String> list = new ArrayList<>(Arrays.asList(g.declared, g.renamed));
        if (!list.contains(p)) list.add(p);
        return list;
    }

    // ---- the older rules, as ExpansionFiles.align ran them ----

    static String legacyTarget(String rule, String name, Game g, long c, String p, List<String> al) {
        Parsed q = parse(name, al);
        if (q == null) return null;
        boolean unreal = !"unity".equals(g.engine);
        if (q.own) {
            if (rule.equals("R07") || rule.equals("R082")) return null;
            return nm(q.role, unreal ? g.v0 : c, p, null, "");
        }
        if (q.prefix != null) return (rule.equals("R0942") || rule.equals("R07b") || rule.equals("Rnow")) ? nm(q.role, null, p, q.prefix, q.suffix) : null;
        if (rule.equals("R07")) return q.num != null ? nm(q.role, c, p, null, "") : null;
        if (rule.equals("R082")) return q.num == null ? null : nm(q.role, unreal ? g.v0 : c, p, null, "");
        if (q.num == null) return nm(q.role, null, p, null, "");
        if (unreal) return nm(q.role, q.num, p, null, "");
        return nm(q.role, c, p, null, "");
    }

    static List<String[]> legacyPutBack(String rule, Map<String, Content> f, Game g, long c, String p, List<String> al) {
        List<String[]> out = new ArrayList<>();
        if ("unity".equals(g.engine)) return out;
        Map<String, Parsed> ex = new TreeMap<>();
        for (String n : f.keySet()) {
            Parsed q = parse(n, al);
            if (q != null && !q.own && q.prefix == null && q.num != null) ex.put(n, q);
        }
        if (rule.equals("R07b")) {
            List<String> patches = new ArrayList<>(), stray = new ArrayList<>(), mains = new ArrayList<>();
            boolean hasZero = false, hasV0Main = false;
            for (Map.Entry<String, Parsed> e : ex.entrySet()) {
                Parsed q = e.getValue();
                if (q.role.equals("patch")) {
                    patches.add(e.getKey());
                    if (q.num == 0) hasZero = true;
                    else if (q.num == g.v0 || q.num == c) stray.add(e.getKey());
                }
                if (q.role.equals("main")) {
                    mains.add(e.getKey());
                    if (q.num == g.v0) hasV0Main = true;
                }
            }
            if (!hasZero && stray.size() == 1 && patches.size() == 1) out.add(new String[] {stray.get(0), nm("patch", 0L, p, null, "")});
            if (c != g.v0 && mains.size() == 1 && ex.get(mains.get(0)).num == c && !hasV0Main) out.add(new String[] {mains.get(0), nm("main", g.v0, p, null, "")});
        }
        if (rule.equals("Rnow") && c != g.v0) {
            Map<String, List<String>> by = new TreeMap<>();
            for (Map.Entry<String, Parsed> e : ex.entrySet()) {
                List<String> list = by.get(e.getValue().role);
                if (list == null) by.put(e.getValue().role, list = new ArrayList<>());
                list.add(e.getKey());
            }
            for (Map.Entry<String, List<String>> e : by.entrySet()) {
                boolean hasC = false;
                for (String n : e.getValue()) if (ex.get(n).num == c) hasC = true;
                if (hasC || e.getValue().size() != 1) continue;
                String only = e.getValue().get(0);
                if (ex.get(only).num == g.v0) out.add(new String[] {only, nm(e.getKey(), c, p, null, "")});
            }
        }
        return out;
    }

    static void applyRenames(Map<String, Content> f, List<String[]> renames, int interruptAfter) {
        for (int i = 0; i < renames.size(); i++) {
            if (interruptAfter >= 0 && i >= interruptAfter) break;
            String a = renames.get(i)[0], b = renames.get(i)[1];
            if (!f.containsKey(a)) continue;
            if (!f.containsKey(b)) f.put(b, f.remove(a));
            else if (f.get(b).size == f.get(a).size) f.remove(a);
        }
    }

    static void legacyAlign(String rule, State st, Game g, int interruptAfter) {
        if (!st.writable) return;
        List<String> al = aliases(g, st.p);
        List<String[]> ren = new ArrayList<>();
        for (String n : new ArrayList<>(st.files.keySet())) {
            String t = legacyTarget(rule, n, g, st.c, st.p, al);
            if (t != null && !t.equals(n)) ren.add(new String[] {n, t});
        }
        applyRenames(st.files, ren, interruptAfter);
        if (rule.equals("R07b") || rule.equals("Rnow")) applyRenames(st.files, legacyPutBack(rule, st.files, g, st.c, st.p, al), interruptAfter);
    }

    static void place(State st, Game g, String rule) {
        List<String> al = aliases(g, st.p);
        if (st.writable) {
            List<String> placed = new ArrayList<>();
            java.util.Set<String> roles = new java.util.HashSet<>();
            for (DepotFile d : g.depot) {
                String n = depotName(d, g.declared);
                placed.add(n);
                Parsed q = parse(n, al);
                if (q != null && !q.own && q.prefix == null && q.num != null) roles.add(q.role);
            }
            for (String n : new ArrayList<>(st.files.keySet())) {
                Parsed q = parse(n, al);
                if (q != null && !q.own && q.prefix == null && q.num != null && roles.contains(q.role) && !placed.contains(n)) st.files.remove(n);
            }
            for (DepotFile d : g.depot) st.files.put(depotName(d, g.declared), g.content(d));
            legacyAlign(rule, st, g, -1);
        } else {
            // A device where GamePort cannot write the folder: the files were named in GamePort's own folder, then the hook copied them (it never deleted anything).
            State tmp = new State();
            tmp.c = st.c;
            tmp.p = st.p;
            tmp.writable = true;
            for (DepotFile d : g.depot) tmp.files.put(depotName(d, g.declared), g.content(d));
            legacyAlign(rule.equals("Rnow") ? "R0942" : rule, tmp, g, -1);
            st.files.putAll(tmp.files);
        }
    }

    static long codeAfterPatch(String rule, Game g, State st, Random r) {
        boolean keep = !rule.equals("R07");
        long raised = keep ? g.v0 : g.v0 + 10L * (1 + r.nextInt(3));
        return Math.max(raised, st.c);
    }

    static Game makeGame(String kind, Random r, int appId) {
        Game g = new Game();
        g.kind = kind;
        g.declared = "com.studio." + kind;
        g.renamed = "com.gameport.g" + appId;
        long[] codes = {1, 38, 75, 1221, 117068};
        g.v0 = codes[r.nextInt(codes.length)];
        if (kind.equals("moss")) {
            g.depot.add(depot("main", g.v0, 3547));
            g.depot.add(depot("patch", g.v0, 1540));
            g.engine = "unreal";
            g.formats = ObbRuleTest.MOSS_II;
        } else if (kind.equals("rm2")) {
            g.depot.add(depot("main", g.v0, 2000));
            g.depot.add(depot("patch", 0L, 3220));
            g.depot.add(depot("overflow1", null, 1999));
            g.engine = "unreal";
            g.formats = ObbRuleTest.RED_MATTER;
        } else if (kind.equals("unity")) {
            g.depot.add(depot("main", g.v0, 900));
            g.engine = "unity";
            g.formats = ObbRuleTest.UNITY;
        } else if (kind.equals("own")) {
            DepotFile d = depot("main", null, 700);
            d.own = true;
            g.depot.add(d);
            g.engine = "unity";
            g.formats = ObbRuleTest.UNITY;
        } else if (kind.equals("vertigo")) {
            g.depot.add(pack("scenes0", "", 500));
            g.depot.add(pack("scenes0", ".manifest", 7));
            g.depot.add(pack("scenes1", "", 600));
            g.depot.add(pack("scenes1", ".manifest", 8));
            g.engine = "unity";
            g.formats = ObbRuleTest.UNITY;
        } else {
            // Two files of the depot with the same size (an overflow filled to the limit).
            g.depot.add(depot("main", g.v0, 4000));
            g.depot.add(depot("overflow1", g.v0, 4000));
            g.engine = "unreal";
            g.formats = ObbRuleTest.MOSS_II;
        }
        return g;
    }

    static DepotFile depot(String role, Long num, long size) {
        DepotFile d = new DepotFile();
        d.role = role;
        d.num = num;
        d.size = size;
        d.key = role;
        return d;
    }

    static DepotFile pack(String prefix, String suffix, long size) {
        DepotFile d = depot("main", null, size);
        d.prefix = prefix;
        d.suffix = suffix;
        d.key = prefix + suffix;
        return d;
    }

    static Game steamUpdate(Game g, Random r) {
        Game n = new Game();
        n.kind = g.kind;
        n.declared = g.declared;
        n.renamed = g.renamed;
        n.engine = g.engine;
        n.formats = g.formats;
        long[] steps = {0, 1, 5, 20};
        n.v0 = g.v0 + steps[r.nextInt(steps.length)];
        n.build = g.build + 1;
        for (DepotFile d : g.depot) {
            DepotFile c = d.copy();
            if (c.num != null && c.num == g.v0) c.num = n.v0;
            // Half of the files change size; the others are a same-size update, which only the content tells apart.
            if (r.nextBoolean() && c.suffix.isEmpty()) c.size += new long[] {1, 3, 11}[r.nextInt(3)];
            n.depot.add(c);
        }
        return n;
    }

    static final class Trajectory {
        Game game;
        State state;
        List<String> log = new ArrayList<>();
    }

    static Trajectory trajectory(String kind, long seed) {
        Random r = new Random(seed * 7919 + kind.hashCode());
        Trajectory t = new Trajectory();
        Game g = makeGame(kind, r, 1000 + (int) (seed % 7));
        State st = new State();
        st.p = g.declared;
        st.writable = r.nextInt(5) != 0;
        String rule = RULES[r.nextInt(RULES.length)];
        st.c = codeAfterPatch(rule, g, st, r);
        place(st, g, rule);
        t.log.add("install " + rule + " C=" + st.c + " writable=" + st.writable);
        int events = r.nextInt(7);
        for (int i = 0; i < events; i++) {
            String ev = new String[] {"upgrade", "downgrade", "repatch", "steam", "rename", "unrename", "interrupt"}[r.nextInt(7)];
            int index = Arrays.asList(RULES).indexOf(rule);
            if (ev.equals("upgrade") && index < RULES.length - 1) {
                rule = RULES[index + 1];
                legacyAlign(rule, st, g, -1);
            } else if (ev.equals("downgrade") && index > 0) {
                rule = RULES[index - 1];
                legacyAlign(rule, st, g, -1);
            } else if (ev.equals("repatch")) {
                st.c = codeAfterPatch(rule, g, st, r);
                legacyAlign(rule, st, g, -1);
            } else if (ev.equals("steam")) {
                g = steamUpdate(g, r);
                st.c = codeAfterPatch(rule, g, st, r);
                place(st, g, rule);
            } else if (ev.equals("rename") && index >= 2 && st.p.equals(g.declared)) {
                st.p = g.renamed;
                legacyAlign(rule, st, g, -1);
            } else if (ev.equals("unrename") && !st.p.equals(g.declared)) {
                st.p = g.declared;
            } else if (ev.equals("interrupt") && st.writable) {
                List<String> al = aliases(g, st.p);
                List<String[]> ren = new ArrayList<>();
                for (String n : new ArrayList<>(st.files.keySet())) {
                    String target = legacyTarget(rule, n, g, st.c, st.p, al);
                    if (target != null && !target.equals(n)) ren.add(new String[] {n, target});
                }
                applyRenames(st.files, ren, ren.isEmpty() ? 0 : r.nextInt(ren.size() + 1));
            }
            t.log.add(ev + " " + rule + " C=" + st.c + " P=" + st.p + " " + st.files);
        }
        t.game = g;
        t.state = st;
        return t;
    }

    // ---- the fake file system ----

    /** A folder in memory, which stops obeying after [budget] changes: a cut (GamePort stopped, the device off) in the middle of a run. */
    static final class FakeFs implements ObbRule.Fs {
        final Map<String, Content> files;
        int budget;
        boolean locked;

        FakeFs(Map<String, Content> files, int budget) {
            this.files = files;
            this.budget = budget;
        }

        @Override public Map<String, Long> list() {
            Map<String, Long> out = new TreeMap<>();
            for (Map.Entry<String, Content> e : files.entrySet()) out.put(e.getKey(), e.getValue().size);
            return out;
        }

        @Override public boolean exists(String name) {
            return files.containsKey(name);
        }

        @Override public long size(String name) {
            Content c = files.get(name);
            return c == null ? -1 : c.size;
        }

        @Override public boolean rename(String from, String to) {
            if (budget-- <= 0 || !files.containsKey(from) || files.containsKey(to)) return false;
            files.put(to, files.remove(from));
            return true;
        }

        @Override public boolean delete(String name) {
            if (budget-- <= 0) return false;
            return files.remove(name) != null;
        }

        @Override public boolean lock() {
            if (locked) return false;
            locked = true;
            return true;
        }

        @Override public void unlock() {
            locked = false;
        }
    }

    static List<ObbRule.PlanFile> planOf(Game g) {
        List<ObbRule.PlanFile> plan = new ArrayList<>();
        for (DepotFile d : g.depot) plan.add(new ObbRule.PlanFile(depotName(d, g.declared), d.size, Collections.singletonList(new ObbRule.Chunk(0, 1, (g.build + ":" + d.key).hashCode()))));
        return plan;
    }

    /** The content check of the fake: the bytes of a file are its build and key, which the plan's one chunk carries. */
    static ObbRule.ContentCheck checkOf(final Map<String, Content> files) {
        return new ObbRule.ContentCheck() {
            @Override public Boolean same(String name, ObbRule.PlanFile file) {
                Content c = files.get(name);
                if (c == null || file.chunks == null || file.chunks.isEmpty()) return null;
                return Boolean.valueOf(c.id.hashCode() == file.chunks.get(0).adler);
            }
        };
    }

    static ObbRule.Input inputOf(Game g, State st) {
        List<String> others = new ArrayList<>(aliases(g, st.p));
        others.remove(st.p);
        return new ObbRule.Input()
                .sheet(ObbRule.Sheet.fromFormats(g.engine, g.formats))
                .plan(planOf(g), "stored")
                .codes(st.c, g.v0)
                .packages(st.p, others);
    }

    static boolean healthy(Game g, State st) {
        for (DepotFile d : g.depot) {
            if (!g.content(d).equals(st.files.get(wanted(d, g, st.c, st.p)))) return false;
        }
        return true;
    }

    static List<Content> contents(Map<String, Content> files) {
        List<Content> list = new ArrayList<>(files.values());
        Collections.sort(list, (a, b) -> a.toString().compareTo(b.toString()));
        return list;
    }

    // ---- the properties ----

    @Test
    public void everyStateOfEveryOlderRuleConvergesInOnePassEvenCutAndNothingIsLost() {
        int checked = 0, attainableCount = 0;
        for (String kind : KINDS) {
            for (long seed = 0; seed < TRAJECTORIES; seed++) {
                Trajectory t = trajectory(kind, seed);
                Game g = t.game;
                State st = t.state;
                // Only a device where something can write the folder (GamePort, or the hook on a Pico) is repaired; both run the same rule.
                List<Content> before = contents(st.files);
                boolean wasHealthy = healthy(g, st);
                boolean attainable = true;
                for (DepotFile d : g.depot) if (!st.files.containsValue(g.content(d))) attainable = false;

                // A first run, cut after a random number of changes.
                Random r = new Random(seed);
                FakeFs cut = new FakeFs(st.files, r.nextInt(5));
                ObbRule.Outcome first = ObbRule.run(inputOf(g, st), checkOf(st.files), cut);
                // Then a full run: the resume.
                FakeFs full = new FakeFs(st.files, Integer.MAX_VALUE);
                ObbRule.Outcome second = ObbRule.run(inputOf(g, st), checkOf(st.files), full);
                String context = kind + " seed " + seed + " " + t.log + "\nfirst: " + first.journal + "\nsecond: " + second.journal;

                if (wasHealthy) assertTrue("a healthy state gets no operation: " + context, first.decision.ops.isEmpty());
                // No content lost: the start-up repair never deletes.
                assertEquals("no content lost: " + context, before, contents(st.files));
                for (ObbRule.Op op : first.decision.ops) assertSameShape(op, g, st, context);
                for (ObbRule.Op op : second.decision.ops) assertSameShape(op, g, st, context);
                if (attainable) {
                    attainableCount++;
                    assertTrue("converges: " + context + "\nnow " + st.files, healthy(g, st));
                }
                // Downloads are the missing files only: exactly the plan files whose bytes are nowhere.
                List<String> expectedMissing = new ArrayList<>();
                for (DepotFile d : g.depot) if (!st.files.containsValue(g.content(d))) expectedMissing.add(depotName(d, g.declared));
                List<String> missing = new ArrayList<>();
                for (ObbRule.PlanFile f : second.decision.missing) missing.add(f.name);
                Collections.sort(expectedMissing);
                Collections.sort(missing);
                assertEquals("missing = what is nowhere: " + context, expectedMissing, missing);
                // Idempotence.
                ObbRule.Outcome third = ObbRule.run(inputOf(g, st), checkOf(st.files), new FakeFs(st.files, Integer.MAX_VALUE));
                assertTrue("idempotent: " + context + "\n" + third.journal, third.decision.ops.isEmpty());
                checked++;
            }
        }
        assertEquals(KINDS.length * TRAJECTORIES, checked);
        assertTrue("enough repairable states are tried: " + attainableCount, attainableCount > checked / 3);
    }

    @Test
    public void withoutAContentCheckNothingIsLostAndEachFileIsUnderItsNameBySize() {
        for (String kind : KINDS) {
            for (long seed = 0; seed < TRAJECTORIES; seed++) {
                Trajectory t = trajectory(kind, seed);
                Game g = t.game;
                State st = t.state;
                List<Content> before = contents(st.files);
                ObbRule.run(inputOf(g, st), null, new FakeFs(st.files, new Random(seed).nextInt(4)));
                ObbRule.Outcome second = ObbRule.run(inputOf(g, st), null, new FakeFs(st.files, Integer.MAX_VALUE));
                String context = kind + " seed " + seed + " " + t.log + "\n" + second.journal;
                assertEquals("no content lost: " + context, before, contents(st.files));
                assertTrue("idempotent: " + context, ObbRule.run(inputOf(g, st), null, new FakeFs(st.files, Integer.MAX_VALUE)).decision.ops.isEmpty());
                // Where the sizes alone can tell, the file is under its name; a tie is left as a doubt, never guessed.
                if (!second.journal.contains("doubt")) {
                    for (DepotFile d : g.depot) {
                        boolean somewhere = false;
                        String shape = shapeOf(depotName(d, g.declared), aliases(g, st.p));
                        for (Map.Entry<String, Content> e : st.files.entrySet()) {
                            if (e.getValue().size == d.size && shape.equals(shapeOf(stripTechnical(e.getKey()), aliases(g, st.p)))) somewhere = true;
                        }
                        Content at = st.files.get(wanted(d, g, st.c, st.p));
                        if (somewhere) assertTrue("by size: " + context + "\nnow " + st.files, at != null && at.size == d.size);
                    }
                }
            }
        }
    }

    @Test
    public void afterAPlacementTheStaleFilesGoOnlyOnceEverythingIsVerified() {
        for (String kind : KINDS) {
            for (long seed = 0; seed < 300; seed++) {
                Trajectory t = trajectory(kind, seed);
                Game g = t.game;
                State st = t.state;
                Map<String, Content> snapshot = new TreeMap<>(st.files);
                ObbRule.Outcome outcome = ObbRule.run(inputOf(g, st).cleanup(true), checkOf(st.files), new FakeFs(st.files, Integer.MAX_VALUE));
                String context = kind + " seed " + seed + " " + t.log + "\n" + outcome.journal;
                boolean deleted = !outcome.deletions.isEmpty();
                if (deleted) assertTrue("deletes only after every file is in place: " + context, healthy(g, st));
                // Every content of the plan is still there.
                for (DepotFile d : g.depot) if (snapshot.containsValue(g.content(d))) assertTrue("plan content kept: " + context, st.files.containsValue(g.content(d)));
                // Files of no known role are never deleted.
                for (String name : snapshot.keySet()) {
                    if (parse(name.replace(ObbRule.ASIDE, ""), aliases(g, st.p)) == null) assertTrue("no-role file kept: " + context, st.files.containsKey(name));
                }
            }
        }
    }

    /** A renaming never changes the prefix, the role or the suffix of a file; only the number and the package follow. */
    private static void assertSameShape(ObbRule.Op op, Game g, State st, String context) {
        if (op.type != ObbRule.OpType.RENAME) return;
        List<String> al = aliases(g, st.p);
        Parsed a = parse(stripTechnical(op.from), al), b = parse(op.to, al);
        if (a == null || b == null) {
            if (!(a == null && b == null)) fail("a renaming between a known role and none: " + op + " " + context);
            return;
        }
        assertEquals("role kept: " + op + " " + context, a.role, b.role);
        if (!a.own) {
            assertEquals("prefix kept: " + op + " " + context, a.prefix, b.prefix);
            assertEquals("suffix kept: " + op + " " + context, a.suffix, b.suffix);
        }
    }

    private static String shapeOf(String name, List<String> al) {
        Parsed q = parse(name, al);
        if (q == null) return "free:" + name;
        return (q.own ? "" : String.valueOf(q.prefix)) + "|" + q.role + "|" + (q.own ? "" : q.suffix);
    }

    private static String stripTechnical(String name) {
        String n = name;
        while (n.endsWith(ObbRule.ASIDE)) n = n.substring(0, n.length() - ObbRule.ASIDE.length());
        return n;
    }

    @Test
    public void theTrajectoriesCoverEveryOlderRuleAndBothKindsOfDevice() {
        Map<String, Integer> seen = new HashMap<>();
        for (String kind : KINDS) {
            for (long seed = 0; seed < 200; seed++) {
                Trajectory t = trajectory(kind, seed);
                String first = t.log.get(0);
                seen.merge(first.split(" ")[1], 1, Integer::sum);
                seen.merge(first.contains("writable=false") ? "pico" : "quest", 1, Integer::sum);
            }
        }
        for (String rule : RULES) assertTrue(rule + " " + seen, seen.getOrDefault(rule, 0) > 50);
        assertTrue(seen.toString(), seen.getOrDefault("pico", 0) > 50);
    }
}
