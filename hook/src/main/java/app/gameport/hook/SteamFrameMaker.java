package app.gameport.hook;

import java.lang.reflect.Field;

/**
 * The maker and model a Steam Frame runs with (Lepton sets them at start, liblepton/properties.sh), for the workaround "steam_frame_maker". An Unreal game leaves OpenXR off on any
 * Android device that is not Meta's, and one made for the Frame turns it back on in the device profile it picks by these two names. Apart from {@link SteamFrameIdentity}, which keeps the
 * image's names that other games are given. A Meta headset needs nothing: OpenXR is never off there.
 */
final class SteamFrameMaker {
    static final String ID = "steam_frame_maker";

    private SteamFrameMaker() {}

    static boolean asked(String workarounds) {
        if (workarounds == null) return false;
        for (String id : workarounds.split(",", -1)) if (ID.equals(id)) return true;
        return false;
    }

    /** True when both names were written into [build] (android.os.Build). */
    static boolean apply(Class<?> build) {
        try {
            Field maker = build.getDeclaredField("MANUFACTURER");
            maker.setAccessible(true);
            Object own = maker.get(null);
            if ("Oculus".equals(own) || "Meta".equals(own)) return false;
            Field model = build.getDeclaredField("MODEL");
            model.setAccessible(true);
            maker.set(null, "Valve");
            model.set(null, "Lepton");
            return "Valve".equals(maker.get(null)) && "Lepton".equals(model.get(null));
        } catch (Throwable ignored) {
            return false;
        }
    }
}
