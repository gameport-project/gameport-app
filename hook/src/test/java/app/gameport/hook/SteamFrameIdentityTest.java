package app.gameport.hook;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SteamFrameIdentityTest {
    /** Stands for android.os.Build, whose fields are final there: here they can be written, which is what the test needs. */
    public static class FakeBuild {
        public static String BRAND = "Oculus";
        public static String MANUFACTURER = "Oculus";
        public static String MODEL = "Quest 3";
        public static String DEVICE = "eureka";
        public static String PRODUCT = "eureka";
        public static String SERIAL = "keep";
    }

    public static class PartialBuild {
        public static String BRAND = "Oculus";
        public static int MODEL = 3;
    }

    @Test
    public void theIdIsFoundWholeInTheList() {
        assertTrue(SteamFrameIdentity.asked("steam_frame_identity"));
        assertTrue(SteamFrameIdentity.asked("presence,steam_frame_identity,steam_frame_gpu"));
        assertFalse(SteamFrameIdentity.asked("steam_frame_identity_x"));
        assertFalse(SteamFrameIdentity.asked("presence,steam_frame_gpu"));
        assertFalse(SteamFrameIdentity.asked(""));
        assertFalse(SteamFrameIdentity.asked(null));
    }

    @Test
    public void theFramesNamesAreWrittenAndNothingElseIsTouched() {
        FakeBuild.BRAND = "Oculus";
        FakeBuild.MODEL = "Quest 3";
        assertEquals(5, SteamFrameIdentity.apply(FakeBuild.class));
        assertEquals("Steam-Frame", FakeBuild.BRAND);
        assertEquals("Lepton", FakeBuild.MANUFACTURER);
        assertEquals("Lepton arm64 only Device", FakeBuild.MODEL);
        assertEquals("lepton_arm64_only", FakeBuild.DEVICE);
        assertEquals("lineage_lepton_arm64_only", FakeBuild.PRODUCT);
        assertEquals("keep", FakeBuild.SERIAL);
    }

    @Test
    public void aFieldThatIsMissingOrNotATextIsLeftAloneAndTheOthersAreStillWritten() {
        PartialBuild.BRAND = "Oculus";
        PartialBuild.MODEL = 3;
        assertEquals(1, SteamFrameIdentity.apply(PartialBuild.class));
        assertEquals("Steam-Frame", PartialBuild.BRAND);
        assertEquals(3, PartialBuild.MODEL);
    }

    @Test
    public void theIdIsTheOneTheLayerAndTheAppKnow() {
        assertEquals("steam_frame_identity", SteamFrameIdentity.ID);
    }
}
