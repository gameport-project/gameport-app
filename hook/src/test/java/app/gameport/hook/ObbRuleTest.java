package app.gameport.hook;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.junit.Test;

/**
 * The expansion-file rule, one example per state a player can be in today. Each state is named after the game it was seen on and after the older rule that left it, so a
 * change that breaks one says which players it would break.
 */
public class ObbRuleTest {
    static final String P = "com.studio.game";
    static final String ORIGINAL = "com.studio.original";

    /** What Red Matter and Red Matter 2 carry in libUE4.so (UTF-16). */
    static final List<String> RED_MATTER = Arrays.asList("main.%d.%s.obb", "patch.0.%s.obb", "overflow1.%s.obb", "overflow2.%s.obb", "overflow3.%s.obb");
    /** What Moss II carries in libUE4.so. */
    static final List<String> MOSS_II = Arrays.asList("main.%d.%s.obb", "patch.%d.%s.obb", "overflow1.%d.%s.obb", "overflow2.%d.%s.obb");
    /** What Roboquest and Puzzling Places carry in libUnreal.so (UE5). */
    static final List<String> UE5 = Arrays.asList("main.%d.%s.obb", "patch.%d.%s.obb", "overflow%d.%d.%s.obb");
    /** What libunity.so carries (ASCII). */
    static final List<String> UNITY = Arrays.asList("%s/main.%d.%s.obb", "%s/patch.%d.%s.obb");

    static ObbRule.Sheet sheet(String engine, List<String> formats) {
        return ObbRule.Sheet.fromFormats(engine, formats);
    }

    static Map<String, Long> folder(Object... nameThenSize) {
        Map<String, Long> map = new TreeMap<>();
        for (int i = 0; i < nameThenSize.length; i += 2) map.put((String) nameThenSize[i], ((Number) nameThenSize[i + 1]).longValue());
        return map;
    }

    static List<ObbRule.PlanFile> plan(Object... nameThenSize) {
        List<ObbRule.PlanFile> list = new ArrayList<>();
        for (int i = 0; i < nameThenSize.length; i += 2) list.add(new ObbRule.PlanFile((String) nameThenSize[i], ((Number) nameThenSize[i + 1]).longValue(), null));
        return list;
    }

    static ObbRule.Input input(ObbRule.Sheet sheet, List<ObbRule.PlanFile> plan, Map<String, Long> folder, long c, long v0) {
        return new ObbRule.Input().sheet(sheet).plan(plan, plan == null ? null : "stored").folder(folder).codes(c, v0).packages(P, Collections.singletonList(ORIGINAL));
    }

    static List<String> ops(ObbRule.Decision decision) {
        List<String> out = new ArrayList<>();
        for (ObbRule.Op op : decision.ops) out.add(op.type + " " + op.from + (op.to == null ? "" : " -> " + op.to));
        return out;
    }

    static List<String> missing(ObbRule.Decision decision) {
        List<String> out = new ArrayList<>();
        for (ObbRule.PlanFile file : decision.missing) out.add(file.name);
        return out;
    }

    // ---- The engine sheet ----

    @Test
    public void redMattersEngineAsksForTheVersionForMainAZeroForPatchAndNoNumberForOverflow() {
        ObbRule.Sheet sheet = sheet("unreal", RED_MATTER);
        assertEquals("VERSION", sheet.of("main").toString());
        assertEquals("CONSTANT(0)", sheet.of("patch").toString());
        assertEquals("NONE", sheet.of("overflow1").toString());
        assertEquals("NONE", sheet.of("overflow3").toString());
        assertEquals("UNKNOWN", sheet.of("overflow4").toString());
    }

    @Test
    public void mossIIAndUnreal5AndUnityAskForTheVersionForEveryRole() {
        assertEquals("VERSION", sheet("unreal", MOSS_II).of("patch").toString());
        assertEquals("VERSION", sheet("unreal", MOSS_II).of("overflow2").toString());
        assertEquals("UNKNOWN", sheet("unreal", MOSS_II).of("overflow3").toString());
        assertEquals("VERSION", sheet("unreal", UE5).of("overflow7").toString());
        assertEquals("VERSION", sheet("unity", UNITY).of("main").toString());
        assertEquals("VERSION", sheet("unity", UNITY).of("patch").toString());
    }

    @Test
    public void twoFormsForOneRoleOrNoneAtAllAreUnknown() {
        ObbRule.Sheet sheet = sheet("unreal", Arrays.asList("main.%d.%s.obb", "main.0.%s.obb", "patch.%d.%s.obb", "overflow%d.%d.%s.obb", "overflow1.%s.obb"));
        assertEquals("UNKNOWN", sheet.of("main").toString());
        assertEquals("VERSION", sheet.of("patch").toString());
        assertEquals("UNKNOWN", sheet.of("overflow1").toString());
        assertEquals("VERSION", sheet.of("overflow2").toString());
        assertEquals("UNKNOWN", sheet("other", Collections.<String>emptyList()).of("main").toString());
    }

    @Test
    public void aSheetSurvivesItsWrittenForm() {
        ObbRule.Sheet sheet = sheet("unreal", RED_MATTER);
        ObbRule.Sheet back = ObbRule.Sheet.decode(sheet.encode());
        assertEquals(sheet.encode(), back.encode());
        assertEquals("CONSTANT(0)", back.of("patch").toString());
        assertEquals("UNKNOWN", ObbRule.Sheet.decode("garbage").of("main").toString());
        assertEquals("UNKNOWN", ObbRule.Sheet.decode(null).of("main").toString());
    }

    @Test
    public void theScannerFindsTheFormatsInUtf16AndAsciiAndNothingElse() throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        bytes.write(new byte[] {1, 2, 3, 0});
        bytes.write("main.%d.%s.obb".getBytes(Charset.forName("UTF-16LE")));
        bytes.write(new byte[] {0, 0, 7});
        // An odd offset, as a string can start anywhere in a library.
        bytes.write("patch.0.%s.obb".getBytes(Charset.forName("UTF-16LE")));
        bytes.write(new byte[] {0, 0});
        bytes.write("%s/main.%d.%s.obb".getBytes(Charset.forName("US-ASCII")));
        bytes.write(0);
        bytes.write("assets/main.obb.png".getBytes(Charset.forName("US-ASCII")));
        bytes.write(0);
        bytes.write("Mounted main OBB: %s".getBytes(Charset.forName("UTF-16LE")));
        Set<String> found = new HashSet<>();
        // A small buffer, so strings cross the reads.
        ObbRule.Formats.scan(new ByteArrayInputStream(bytes.toByteArray()), found, 5);
        assertEquals(new HashSet<>(Arrays.asList("main.%d.%s.obb", "patch.0.%s.obb", "%s/main.%d.%s.obb")), found);
    }

    // ---- Red Matter 2: depot main.75, patch.0, overflow1 without number ----

    static final List<ObbRule.PlanFile> RM2_PLAN = plan("main.75." + ORIGINAL + ".obb", 2779L, "patch.0." + ORIGINAL + ".obb", 3220L, "overflow1." + ORIGINAL + ".obb", 1999L);

    @Test
    public void redMatter2HealthyAsTheDepotNamedItGetsNothing() {
        Map<String, Long> f = folder("main.75." + P + ".obb", 2779, "patch.0." + P + ".obb", 3220, "overflow1." + P + ".obb", 1999);
        ObbRule.Decision d = ObbRule.decide(input(sheet("unreal", RED_MATTER), RM2_PLAN, f, 75, 75), null);
        assertEquals(Collections.<String>emptyList(), ops(d));
        assertTrue(d.missing.isEmpty());
    }

    @Test
    public void redMatter2PatchNumberedAfterTheVersionByAnOlderRuleGoesBackToZero() {
        // Left by 0.8.2 (every number to V0) and kept wrong by the uncommitted "V0 to C" rewrite.
        Map<String, Long> f = folder("main.75." + P + ".obb", 2779, "patch.75." + P + ".obb", 3220, "overflow1." + P + ".obb", 1999);
        ObbRule.Decision d = ObbRule.decide(input(sheet("unreal", RED_MATTER), RM2_PLAN, f, 75, 75), null);
        assertEquals(Collections.singletonList("RENAME patch.75." + P + ".obb -> patch.0." + P + ".obb"), ops(d));
    }

    @Test
    public void redMatter2RaisedByTheFirstRuleGetsMainUnderTheRaisedCodeAndPatchBackToZero() {
        // Left by 0.7 (every number to the raised code C).
        Map<String, Long> f = folder("main.80." + P + ".obb", 2779, "patch.80." + P + ".obb", 3220, "overflow1." + P + ".obb", 1999);
        ObbRule.Decision d = ObbRule.decide(input(sheet("unreal", RED_MATTER), RM2_PLAN, f, 80, 75), null);
        assertEquals(Collections.singletonList("RENAME patch.80." + P + ".obb -> patch.0." + P + ".obb"), ops(d));
    }

    @Test
    public void redMatter2WithoutAStoredPlanIsRepairedFromItsFolderAndTheSizesItsApkCarries() {
        Map<String, Long> f = folder("main.75." + P + ".obb", 2779, "patch.75." + P + ".obb", 3220, "overflow1." + P + ".obb", 1999);
        ObbRule.Input in = input(sheet("unreal", RED_MATTER), null, f, 75, 75).apkSizes(new HashSet<>(Arrays.asList(2779L, 3220L, 12L)));
        ObbRule.Decision d = ObbRule.decide(in, null);
        assertEquals(Collections.singletonList("RENAME patch.75." + P + ".obb -> patch.0." + P + ".obb"), ops(d));
        assertEquals("paired", d.pairing);
    }

    // ---- Moss II: depot main.117068 and patch.117068, the engine reads C for both ----

    @Test
    public void mossIIWhoseCodeAnOlderGamePortRaisedGetsBothFilesUnderTheRaisedCode() {
        Map<String, Long> f = folder("main.117068." + P + ".obb", 3547, "patch.117068." + P + ".obb", 1540);
        List<ObbRule.PlanFile> p = plan("main.117068." + ORIGINAL + ".obb", 3547, "patch.117068." + ORIGINAL + ".obb", 1540);
        ObbRule.Decision d = ObbRule.decide(input(sheet("unreal", MOSS_II), p, f, 117081, 117068), null);
        assertEquals(Arrays.asList("RENAME main.117068." + P + ".obb -> main.117081." + P + ".obb", "RENAME patch.117068." + P + ".obb -> patch.117081." + P + ".obb"), ops(d));
    }

    @Test
    public void mossIILeftWithPatchZeroByTheRuleOf07b77e6GetsItsPatchBack() {
        Map<String, Long> f = folder("main.117068." + P + ".obb", 3547, "patch.0." + P + ".obb", 1540);
        ObbRule.Decision d = ObbRule.decide(input(sheet("unreal", MOSS_II), null, f, 117081, 117068), null);
        assertEquals(Arrays.asList("RENAME main.117068." + P + ".obb -> main.117081." + P + ".obb", "RENAME patch.0." + P + ".obb -> patch.117081." + P + ".obb"), ops(d));
    }

    @Test
    public void mossIIAtItsOwnCodeIsHealthy() {
        Map<String, Long> f = folder("main.117068." + P + ".obb", 3547, "patch.117068." + P + ".obb", 1540);
        assertTrue(ObbRule.decide(input(sheet("unreal", MOSS_II), null, f, 117068, 117068), null).ops.isEmpty());
    }

    // ---- Red Matter, installed under a name of GamePort's own ----

    @Test
    public void aGameInstalledUnderAnotherNameGetsItsFilesUnderTheInstalledName() {
        Map<String, Long> f = folder("main.38." + ORIGINAL + ".obb", 2895);
        ObbRule.Decision d = ObbRule.decide(input(sheet("unreal", RED_MATTER), plan("main.38." + ORIGINAL + ".obb", 2895), f, 38, 38), null);
        assertEquals(Collections.singletonList("RENAME main.38." + ORIGINAL + ".obb -> main.38." + P + ".obb"), ops(d));
    }

    // ---- Unity ----

    @Test
    public void escapeSimulatorRaisedGetsMainUnderTheRaisedCodeAndItsFolderIsLeftAlone() {
        Map<String, Long> f = folder("main.1221." + P + ".obb", 900, "assets/aa/catalog.json", 30, "assets/aa/bundle.bundle", 400);
        List<ObbRule.PlanFile> p = plan("main.1221." + ORIGINAL + ".obb", 900, "assets/aa/catalog.json", 30, "assets/aa/bundle.bundle", 400);
        ObbRule.Decision d = ObbRule.decide(input(sheet("unity", UNITY), p, f, 1231, 1221), null);
        assertEquals(Collections.singletonList("RENAME main.1221." + P + ".obb -> main.1231." + P + ".obb"), ops(d));
        assertTrue(d.missing.isEmpty());
    }

    @Test
    public void aUnityDepotThatPublishesItsOwnNameGetsTheNameTheEngineReads() {
        Map<String, Long> f = folder("Quantum Void.main.obb", 700, "The Lost Relic.obb", 5);
        ObbRule.Decision d = ObbRule.decide(input(sheet("unity", UNITY), plan("Quantum Void.main.obb", 700, "The Lost Relic.obb", 5), f, 12, 12), null);
        assertEquals(Collections.singletonList("RENAME Quantum Void.main.obb -> main.12." + P + ".obb"), ops(d));
    }

    @Test
    public void filesOfNoKnownRoleAreNeverRenumbered() {
        Map<String, Long> f = folder("The Lost Relic.obb", 5, "config.json", 3, "scenes0.main." + P + ".obb", 500, "scenes0.main." + P + ".obb.manifest", 7, "x.manifest", 1);
        List<ObbRule.PlanFile> p = plan("The Lost Relic.obb", 5, "config.json", 3, "scenes0.main." + P + ".obb", 500, "scenes0.main." + P + ".obb.manifest", 7, "x.manifest", 1);
        assertTrue(ObbRule.decide(input(sheet("unity", UNITY), p, f, 90, 80), null).ops.isEmpty());
    }

    @Test
    public void assetPacksFollowTheInstalledPackageOnly() {
        Map<String, Long> f = folder("scenes0.main." + ORIGINAL + ".obb", 500, "scenes0.main." + ORIGINAL + ".obb.manifest", 7);
        ObbRule.Decision d = ObbRule.decide(input(sheet("unity", UNITY), null, f, 90, 80), null);
        assertEquals(Arrays.asList(
                "RENAME scenes0.main." + ORIGINAL + ".obb -> scenes0.main." + P + ".obb",
                "RENAME scenes0.main." + ORIGINAL + ".obb.manifest -> scenes0.main." + P + ".obb.manifest"), ops(d));
    }

    // ---- An engine that could not be read ----

    @Test
    public void anUnknownNatureFollowsTheDepotWithTheOriginalCodeReplacedAndIsMarkedUnconfirmed() {
        Map<String, Long> f = folder("main.75." + P + ".obb", 10, "patch.0." + P + ".obb", 20);
        ObbRule.Decision d = ObbRule.decide(input(ObbRule.Sheet.UNREAD, plan("main.75." + ORIGINAL + ".obb", 10, "patch.0." + ORIGINAL + ".obb", 20), f, 80, 75), null);
        assertEquals(Collections.singletonList("RENAME main.75." + P + ".obb -> main.80." + P + ".obb"), ops(d));
        assertEquals("unconfirmed", d.ops.get(0).confidence);
    }

    // ---- Doubts, missing files, occupied names ----

    @Test
    public void anEmptyFileNeverMatchesAndTheMissingFileIsListed() {
        Map<String, Long> f = folder("main.75." + P + ".obb", 0);
        ObbRule.Decision d = ObbRule.decide(input(sheet("unreal", RED_MATTER), RM2_PLAN, f, 75, 75), null);
        assertTrue(ops(d).isEmpty());
        assertEquals(Arrays.asList("main.75." + ORIGINAL + ".obb", "overflow1." + ORIGINAL + ".obb", "patch.0." + ORIGINAL + ".obb"), sorted(missing(d)));
    }

    @Test
    public void onlyTheFilesThatAreNowhereAreDownloaded() {
        Map<String, Long> f = folder("main.75." + P + ".obb", 2779, "patch.75." + P + ".obb", 3220);
        ObbRule.Decision d = ObbRule.decide(input(sheet("unreal", RED_MATTER), RM2_PLAN, f, 75, 75), null);
        assertEquals(Collections.singletonList("RENAME patch.75." + P + ".obb -> patch.0." + P + ".obb"), ops(d));
        assertEquals(Collections.singletonList("overflow1." + ORIGINAL + ".obb"), missing(d));
    }

    @Test
    public void twoFilesThatCouldTakeOnePlaceAreADoubtWhenNoContentTellsThemApart() {
        Map<String, Long> f = folder("patch.75." + P + ".obb", 3220, "patch.80." + P + ".obb", 3220, "main.75." + P + ".obb", 2779);
        ObbRule.Decision d = ObbRule.decide(input(sheet("unreal", RED_MATTER), plan("main.75." + ORIGINAL + ".obb", 2779, "patch.0." + ORIGINAL + ".obb", 3220), f, 75, 75), null);
        assertTrue(ops(d).isEmpty());
        assertTrue(d.missing.isEmpty());
        assertTrue(d.journal().contains("doubt"));
    }

    @Test
    public void theContentCheckSettlesATie() {
        Map<String, Long> f = folder("patch.75." + P + ".obb", 3220, "patch.80." + P + ".obb", 3220, "main.75." + P + ".obb", 2779);
        ObbRule.ContentCheck check = (name, file) -> name.startsWith("patch.") ? Boolean.valueOf(name.startsWith("patch.80")) : null;
        ObbRule.Decision d = ObbRule.decide(input(sheet("unreal", RED_MATTER), plan("main.75." + ORIGINAL + ".obb", 2779, "patch.0." + ORIGINAL + ".obb", 3220), f, 75, 75), check);
        assertEquals(Collections.singletonList("RENAME patch.80." + P + ".obb -> patch.0." + P + ".obb"), ops(d));
    }

    @Test
    public void aFileOfTheRightNameAndSizeButOtherContentIsSetAsideNeverDeleted() {
        // A same-size update: the old build's file holds the name.
        Map<String, Long> f = folder("main.90." + P + ".obb", 100, "main.81." + P + ".obb", 100);
        ObbRule.ContentCheck check = (name, file) -> Boolean.valueOf(name.equals("main.81." + P + ".obb"));
        ObbRule.Decision d = ObbRule.decide(input(sheet("unity", UNITY), plan("main.81." + ORIGINAL + ".obb", 100), f, 90, 81), check);
        assertEquals(Arrays.asList("ASIDE main.90." + P + ".obb -> main.90." + P + ".obb" + ObbRule.ASIDE, "RENAME main.81." + P + ".obb -> main.90." + P + ".obb"), ops(d));
    }

    @Test
    public void aNameTakenByAFileOfAnotherSizeIsFreedBySettingItAside() {
        Map<String, Long> f = folder("patch.0." + P + ".obb", 12, "patch.75." + P + ".obb", 3220, "main.75." + P + ".obb", 2779);
        ObbRule.Decision d = ObbRule.decide(input(sheet("unreal", RED_MATTER), plan("main.75." + ORIGINAL + ".obb", 2779, "patch.0." + ORIGINAL + ".obb", 3220), f, 75, 75), null);
        assertEquals(Arrays.asList("ASIDE patch.0." + P + ".obb -> patch.0." + P + ".obb" + ObbRule.ASIDE, "RENAME patch.75." + P + ".obb -> patch.0." + P + ".obb"), ops(d));
    }

    @Test
    public void staleFilesGoOnlyAfterACleanPlacementOnceEveryFileIsInPlace() {
        Map<String, Long> f = folder("main.75." + P + ".obb", 2779, "patch.0." + P + ".obb", 3220, "overflow1." + P + ".obb", 1999, "main.60." + P + ".obb", 2000,
                "patch.0." + P + ".obb" + ObbRule.ASIDE, 12, "The Lost Relic.obb", 5);
        ObbRule.Input in = input(sheet("unreal", RED_MATTER), RM2_PLAN, f, 75, 75);
        assertTrue(ObbRule.decide(in, null).ops.isEmpty());
        in.cleanup(true);
        assertEquals(sorted(Arrays.asList("DELETE main.60." + P + ".obb", "DELETE patch.0." + P + ".obb" + ObbRule.ASIDE)), sorted(ops(ObbRule.decide(in, null))));
        // Nothing goes while one file is still missing.
        Map<String, Long> incomplete = new TreeMap<>(f);
        incomplete.remove("overflow1." + P + ".obb");
        assertTrue(ObbRule.decide(input(sheet("unreal", RED_MATTER), RM2_PLAN, incomplete, 75, 75).cleanup(true), null).ops.isEmpty());
    }

    // ---- Pairing of the APK and its files ----

    @Test
    public void filesOfAnotherBuildAreNeverRenamed() {
        Map<String, Long> f = folder("main.75." + P + ".obb", 2779, "patch.75." + P + ".obb", 3220);
        ObbRule.Decision byRelease = ObbRule.decide(input(sheet("unreal", RED_MATTER), RM2_PLAN, f, 75, 75).sameBuild(Boolean.FALSE), null);
        assertTrue(byRelease.ops.isEmpty());
        assertEquals("mismatch", byRelease.pairing);
        ObbRule.Decision bySizes = ObbRule.decide(input(sheet("unreal", RED_MATTER), RM2_PLAN, f, 75, 75).apkSizes(new HashSet<>(Arrays.asList(2779L, 9999L))), null);
        // A size the APK does not carry is a hint, not a proof: nothing is refused (Red Matter 2, see hook/OBB-GAMES.md), but nothing is deleted either.
        assertEquals("unconfirmed", bySizes.pairing);
        assertEquals(Collections.singletonList("RENAME patch.75." + P + ".obb -> patch.0." + P + ".obb"), ops(bySizes));
    }

    @Test
    public void redMatter2WithItsRealSizesIsRenamedAlthoughTheApkCarriesMainThreeBytesMore() {
        // Real values: the Steam files are main 2779543830, patch 3220711191, overflow1 2922019579; the APK's table says 2779543833 and 3220711191, among other constants.
        String orig = ORIGINAL;
        Map<String, Long> f = folder("main.75." + orig + ".obb", 2779543830L, "patch.0." + orig + ".obb", 3220711191L, "overflow1." + orig + ".obb", 2922019579L, "vrpreferences.json", 172L);
        List<ObbRule.PlanFile> p = plan("main.75." + orig + ".obb", 2779543830L, "patch.0." + orig + ".obb", 3220711191L, "overflow1." + orig + ".obb", 2922019579L);
        Set<Long> sizes = new HashSet<>(Arrays.asList(2779543833L, 3220711191L, 1179650L, 4294967295L));
        ObbRule.Decision d = ObbRule.decide(input(sheet("unreal", RED_MATTER), p, f, 75, 75).apkSizes(sizes), null);
        assertEquals(Arrays.asList(
                "RENAME main.75." + orig + ".obb -> main.75." + P + ".obb",
                "RENAME overflow1." + orig + ".obb -> overflow1." + P + ".obb",
                "RENAME patch.0." + orig + ".obb -> patch.0." + P + ".obb"), sorted(ops(d)));
        assertEquals("unconfirmed", d.pairing);
        // The same without a stored plan, and with the APK's sizes altogether absent from the folder: still renamed.
        ObbRule.Decision noPlan = ObbRule.decide(input(sheet("unreal", RED_MATTER), null, f, 75, 75).apkSizes(sizes), null);
        assertEquals(3, ops(noPlan).size());
    }

    @Test
    public void aSizeGapIsSettledByTheContentAgainstThePlan() {
        // Real Red Matter 2 sizes; the plan carries pieces, the APK's table is three bytes off for main.
        List<ObbRule.Chunk> pieces = Arrays.asList(new ObbRule.Chunk(0, 16, 42));
        List<ObbRule.PlanFile> p = new ArrayList<>(Arrays.asList(
                new ObbRule.PlanFile("main.75." + ORIGINAL + ".obb", 2779543830L, pieces),
                new ObbRule.PlanFile("patch.0." + ORIGINAL + ".obb", 3220711191L, pieces)));
        Map<String, Long> f = folder("main.75." + ORIGINAL + ".obb", 2779543830L, "patch.0." + ORIGINAL + ".obb", 3220711191L);
        Set<Long> sizes = new HashSet<>(Arrays.asList(2779543833L, 3220711191L));
        // The content is the plan's: paired, renamed.
        ObbRule.Decision same = ObbRule.decide(input(sheet("unreal", RED_MATTER), p, f, 75, 75).apkSizes(sizes), (name, file) -> Boolean.TRUE);
        assertEquals("paired", same.pairing);
        assertEquals(2, ops(same).size());
        // A file of the plan's size whose content is not the plan's is another build: nothing is renamed, the alignment can run.
        ObbRule.Decision other = ObbRule.decide(input(sheet("unreal", RED_MATTER), p, f, 75, 75).apkSizes(sizes), (name, file) -> name.startsWith("main.") ? Boolean.FALSE : Boolean.TRUE);
        assertEquals("mismatch", other.pairing);
        assertTrue(ops(other).isEmpty());
        // Nothing to check: unconfirmed, renamed.
        ObbRule.Decision unknown = ObbRule.decide(input(sheet("unreal", RED_MATTER), p, f, 75, 75).apkSizes(sizes), (name, file) -> null);
        assertEquals("unconfirmed", unknown.pairing);
        assertEquals(2, ops(unknown).size());
    }

    @Test
    public void whatTheHookIsHandedCarriesNoSizesAndKeepsAProvenMismatch() {
        Map<String, Long> f = folder("main.75." + ORIGINAL + ".obb", 2779543830L, "patch.0." + ORIGINAL + ".obb", 3220711191L);
        ObbRule.Input in = input(sheet("unreal", RED_MATTER), null, f, 75, 75).apkSizes(new HashSet<>(Arrays.asList(2779543833L, 3220711191L)));
        String handed = in.forHook().encode();
        assertFalse(handed.contains("apksizes"));
        assertTrue(handed.contains("samebuild\ttrue"));
        // Another build proven by the release file or a GUID is still handed over as another build.
        assertTrue(in.copy().sameBuild(Boolean.FALSE).forHook().encode().contains("samebuild\tfalse"));
    }

    @Test
    public void aFolderThatCannotBeListedGetsNothing() {
        ObbRule.Decision d = ObbRule.decide(input(sheet("unreal", RED_MATTER), RM2_PLAN, null, 75, 75), null);
        assertTrue(d.ops.isEmpty());
        assertTrue(d.missing.isEmpty());
    }

    // ---- The journal ----

    @Test
    public void theJournalSaysEverythingAReportNeeds() {
        Map<String, Long> f = folder("main.75." + P + ".obb", 2779, "patch.75." + P + ".obb", 3220);
        String journal = ObbRule.decide(input(sheet("unreal", RED_MATTER), RM2_PLAN, f, 75, 75), null).journal();
        assertTrue(journal, journal.contains("engine sheet: engine=unreal"));
        assertTrue(journal, journal.contains("patch=CONSTANT(0)"));
        assertTrue(journal, journal.contains("C=75 V0=75 P=" + P));
        assertTrue(journal, journal.contains("plan (stored, 3)"));
        assertTrue(journal, journal.contains("patch.75." + P + ".obb 3220"));
        assertTrue(journal, journal.contains("RENAME patch.75." + P + ".obb -> patch.0." + P + ".obb"));
        assertTrue(journal, journal.contains("confidence"));
        assertTrue(journal, journal.contains("missing: overflow1." + ORIGINAL + ".obb"));
    }

    // ---- Content check: Steam's chunk checksum ----

    @Test
    public void steamsChunkChecksumIsAdler32StartingFromZero() {
        // JavaSteam's Adler32.calculate(buffer) = calculate(0, buffer): both halves start at 0, not at 1 as java.util.zip.Adler32 does.
        assertEquals(0, ObbRule.adler32Seed0(new byte[0], 0, 0));
        byte[] abc = "abc".getBytes(Charset.forName("US-ASCII"));
        // a = 97+98+99 = 294, b = 97 + (97+98) + (97+98+99) = 586
        assertEquals((586 << 16) | 294, ObbRule.adler32Seed0(abc, 0, 3));
        byte[] big = new byte[20000];
        for (int i = 0; i < big.length; i++) big[i] = (byte) (i * 31 + 7);
        long a = 0, b = 0;
        for (byte x : big) { a = (a + (x & 0xff)) % 65521; b = (b + a) % 65521; }
        assertEquals((int) ((b << 16) | a), ObbRule.adler32Seed0(big, 0, big.length));
    }

    @Test
    public void aPlanFileSurvivesItsWrittenForm() {
        ObbRule.PlanFile file = new ObbRule.PlanFile("main.75.a b.obb", 42L, Arrays.asList(new ObbRule.Chunk(0, 10, -5), new ObbRule.Chunk(1024, 3, 7)));
        ObbRule.PlanFile back = ObbRule.PlanFile.decode(file.encode());
        assertEquals(file.encode(), back.encode());
        assertEquals(2, back.chunks.size());
        assertNull(ObbRule.PlanFile.decode("nonsense"));
    }

    static List<String> sorted(List<String> list) {
        List<String> copy = new ArrayList<>(list);
        Collections.sort(copy);
        return copy;
    }

    @Test
    public void nothingIsDoneTwice() {
        Map<String, Long> f = folder("main.117068." + P + ".obb", 3547, "patch.0." + P + ".obb", 1540);
        ObbRule.Input in = input(sheet("unreal", MOSS_II), plan("main.117068." + ORIGINAL + ".obb", 3547, "patch.117068." + ORIGINAL + ".obb", 1540), f, 117081, 117068);
        ObbRule.Decision first = ObbRule.decide(in, null);
        Map<String, Long> after = new LinkedHashMap<>(f);
        for (ObbRule.Op op : first.ops) after.put(op.to, after.remove(op.from));
        assertFalse(first.ops.isEmpty());
        assertTrue(ObbRule.decide(in.folder(after), null).ops.isEmpty());
    }

    @Test
    public void whatGamePortHandsToTheHookGivesTheSameDecision() {
        List<ObbRule.PlanFile> withPieces = new ArrayList<>(RM2_PLAN);
        withPieces.add(new ObbRule.PlanFile("overflow1." + ORIGINAL + ".obb", 900, Arrays.asList(new ObbRule.Chunk(0, 16, 42), new ObbRule.Chunk(512, 16, -7))));
        Set<Long> sizes = new HashSet<>(Arrays.asList(3000L, 2000L));
        ObbRule.Input in = new ObbRule.Input().sheet(sheet("unreal", RED_MATTER)).plan(withPieces, "manifest").codes(80, 75)
                .packages(P, Collections.singletonList(ORIGINAL)).apkSizes(sizes).sameBuild(true);
        ObbRule.Input back = ObbRule.Input.decode(in.encode());
        assertEquals(in.encode(), back.encode());
        Map<String, Long> f = folder("main.75." + P + ".obb", 3000, "patch.75." + P + ".obb", 2000);
        assertEquals(ObbRule.decide(in.copy().folder(f), null).journal(), ObbRule.decide(back.folder(f), null).journal());
        // A form the hook does not know gives nothing to do, not a wrong decision.
        assertNull(ObbRule.Input.decode("nonsense"));
        assertNull(ObbRule.Input.decode("sheet\tengine=unreal\ncodes\tx\t1\npackage\tp\n"));
        assertNull(ObbRule.Input.decode(null));
    }

    // ---- What an automatic download may fetch ----

    static List<String> allowed(ObbRule.Repair r) {
        List<String> out = new ArrayList<>();
        for (ObbRule.PlanFile f : r.allowed) out.add(f.name);
        return out;
    }

    @Test
    public void aPlanReadAfterTheFactNeverFetchesFilesTheEngineDoesNotName() {
        // Escape Simulator: the folder holds main and assets/, the plan read from Steam took the unpacked APK and the build's debug folder too.
        List<ObbRule.PlanFile> plan = plan("main.38841." + P + ".obb", 594522290L, "assets/adventure1.bundle", 155268896L,
                "AndroidManifest.xml", 9000L, "classes.dex", 8000L, "Game_BackUpThisFolder_ButDontShipItWithYourGame/Managed/a.dll", 700L, "res/a.xml", 300L);
        Map<String, Long> f = folder("main.38841." + P + ".obb", 594522290L, "assets/adventure1.bundle", 155268896L);
        ObbRule.Input in = input(sheet("unity", UNITY), plan, f, 38841, 38841);
        ObbRule.Decision d = ObbRule.decide(in, null);
        assertEquals(4, d.missing.size());
        ObbRule.Repair r = ObbRule.repairable(in, d, false);
        assertTrue(allowed(r).isEmpty());
        assertTrue(r.journal(), r.journal().contains("most of the plan"));
        // Even a single stray file of no part the engine names is refused.
        ObbRule.Input one = input(sheet("unity", UNITY), plan("main.38841." + P + ".obb", 594522290L, "classes.dex", 8000L), folder("main.38841." + P + ".obb", 594522290L), 38841, 38841);
        ObbRule.Repair r1 = ObbRule.repairable(one, ObbRule.decide(one, null), false);
        assertTrue(allowed(r1).isEmpty());
        assertTrue(r1.journal(), r1.journal().contains("not a part the engine names"));
    }

    @Test
    public void aSizeDifferenceAloneNeverReplacesAFile() {
        // Vertigo: the recorded build says 1197900313 bytes, the folder holds the file of that part at another size.
        String pack = "vertigoresourcesmobilehq2.main." + P + ".obb";
        ObbRule.Input in = input(sheet("unity", UNITY), plan(pack, 1197900313L, "other.main." + P + ".obb", 5L), folder(pack, 1013224361L, "other.main." + P + ".obb", 5L), 71, 1);
        ObbRule.Decision d = ObbRule.decide(in, null);
        assertEquals(1, d.missing.size());
        for (boolean recorded : new boolean[] {true, false}) {
            ObbRule.Repair r = ObbRule.repairable(in, d, recorded);
            assertTrue(allowed(r).isEmpty());
        }
        assertTrue(ObbRule.repairable(in, d, true).journal().contains("another size"));
        // The main file of a raised Unreal game present under the old number with another size: not replaced either.
        ObbRule.Input moss = input(sheet("unreal", MOSS_II), plan("main.117068." + P + ".obb", 300L), folder("main.117068." + P + ".obb", 200L), 117081, 117068);
        assertTrue(allowed(ObbRule.repairable(moss, ObbRule.decide(moss, null), true)).isEmpty());
    }

    @Test
    public void aFileThatIsNowhereIsFetchedWhenTheRulesAllowIt() {
        // A recorded plan (what the install placed): a lost file of any kind comes back.
        ObbRule.Input rec = input(sheet("unity", UNITY), plan("main.5." + P + ".obb", 100L, "assets/a.bundle", 50L), folder("main.5." + P + ".obb", 100L), 5, 5);
        assertEquals(Collections.singletonList("assets/a.bundle"), allowed(ObbRule.repairable(rec, ObbRule.decide(rec, null), true)));
        // A plan read from Steam: only a part the engine names with a known nature, when no file of that part is there (an empty one does not count).
        ObbRule.Input late = input(sheet("unreal", RED_MATTER), RM2_PLAN, folder("main.75." + P + ".obb", 2779L, "patch.0." + P + ".obb", 0L), 75, 75);
        assertEquals(Arrays.asList("overflow1." + ORIGINAL + ".obb", "patch.0." + ORIGINAL + ".obb"), sorted(allowed(ObbRule.repairable(late, ObbRule.decide(late, null), false))));
        // An engine that could not be read: nothing is fetched on a plan read after the fact.
        ObbRule.Input unread = input(ObbRule.Sheet.UNREAD, plan("main.5." + P + ".obb", 100L), folder(), 5, 5);
        assertTrue(allowed(ObbRule.repairable(unread, ObbRule.decide(unread, null), false)).isEmpty());
        assertEquals(1, allowed(ObbRule.repairable(unread, ObbRule.decide(unread, null), true)).size());
    }

    @Test
    public void nothingIsFetchedOnADoubtAnotherBuildOrNoPlan() {
        ObbRule.Input other = input(sheet("unity", UNITY), plan("main.5." + P + ".obb", 100L), folder(), 5, 5).sameBuild(false);
        assertTrue(allowed(ObbRule.repairable(other, ObbRule.decide(other, null), true)).isEmpty());
        ObbRule.Input noPlan = input(sheet("unity", UNITY), null, folder("main.5." + P + ".obb", 0L), 5, 5);
        assertTrue(allowed(ObbRule.repairable(noPlan, ObbRule.decide(noPlan, null), true)).isEmpty());
        ObbRule.Input unlisted = input(sheet("unity", UNITY), plan("main.5." + P + ".obb", 100L), null, 5, 5);
        assertTrue(allowed(ObbRule.repairable(unlisted, ObbRule.decide(unlisted, null), true)).isEmpty());
    }


    @Test
    public void anAutomaticDownloadNeverReplacesAFileOfItsPartNorFetchesAStrayFileOnALatePlan() {
        java.util.Random random = new java.util.Random(7);
        String[] names = {"main.5." + P + ".obb", "main.9." + P + ".obb", "patch.5." + P + ".obb", "patch.0." + ORIGINAL + ".obb", "overflow1." + P + ".obb",
                "pack.main." + P + ".obb", "game.main.obb", "assets/a.bundle", "classes.dex", "AndroidManifest.xml", "x.obb.manifest"};
        List<List<String>> sheets = Arrays.asList(RED_MATTER, MOSS_II, UNITY, Collections.<String>emptyList());
        for (int round = 0; round < 3000; round++) {
            List<ObbRule.PlanFile> plan = new ArrayList<>();
            Map<String, Long> f = new TreeMap<>();
            for (String name : names) {
                if (random.nextInt(3) == 0) plan.add(new ObbRule.PlanFile(name, 1 + random.nextInt(3), null));
                if (random.nextInt(3) == 0) f.put(name, (long) random.nextInt(4));
            }
            boolean recorded = random.nextBoolean();
            ObbRule.Input in = input(sheet(random.nextBoolean() ? "unreal" : "unity", sheets.get(random.nextInt(sheets.size()))), plan, f, 9, 5);
            ObbRule.Decision d = ObbRule.decide(in, null);
            ObbRule.Repair r = ObbRule.repairable(in, d, recorded);
            for (ObbRule.PlanFile file : r.allowed) {
                assertTrue(d.missing.contains(file));
                ObbRule.Name n = ObbRule.parse(file.name, in.aliases());
                if (!recorded) assertTrue(file.name, n != null && n.role != null && (n.own || n.prefix.isEmpty()) && n.suffix.isEmpty());
                String shape = ObbRule.shapeOf(file.name, in.aliases());
                for (Map.Entry<String, Long> e : f.entrySet()) {
                    if (e.getValue() > 0) assertFalse(file.name + " over " + e.getKey(), shape.equals(ObbRule.shapeOf(e.getKey(), in.aliases())) || e.getKey().equals(file.name));
                }
            }
            assertEquals(d.missing.size(), r.allowed.size() + r.refused.size());
        }
    }
}
