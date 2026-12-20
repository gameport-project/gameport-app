package app.gameport.hook;

import java.lang.reflect.Field;

/**
 * The identity of a Steam Frame, for a game that decides what it runs on from the name of the device. A build made for Steam that still asks Meta's store whether the account owns the
 * game, because the device calls itself a Quest, takes the path of the Steam Frame once it reads the Frame's own names. It is the workaround "steam_frame_identity": off unless the developer's
 * list names the game or the player turns it on, and the player can turn it off for a game the list names.
 *
 * <p>The values are those of Valve's own image for the Frame (aosp_lepton_arm64_only.mk). They are written into the fields of android.os.Build before the game reads them (the provider starts
 * before the game's code), so the game sees them through Build and through what the engine reads of it. What the system's own properties say is not changed.
 */
final class SteamFrameIdentity {
    /** The id of the workaround, as the app and the layer know it. */
    static final String ID = "steam_frame_identity";

    /** The fields of android.os.Build and the value each takes, in the order they are written. */
    static final String[][] FIELDS = {
        {"BRAND", "Steam-Frame"},
        {"MANUFACTURER", "Lepton"},
        {"MODEL", "Lepton arm64 only Device"},
        {"DEVICE", "lepton_arm64_only"},
        {"PRODUCT", "lineage_lepton_arm64_only"},
    };

    private SteamFrameIdentity() {}

    /** True when [workarounds], the comma separated ids that are on for the game, holds the id whole ("steam_frame_identity_x" is not it). */
    static boolean asked(String workarounds) {
        if (workarounds == null || workarounds.isEmpty()) return false;
        for (String id : workarounds.split(",", -1)) if (ID.equals(id)) return true;
        return false;
    }

    /**
     * Writes the Frame's names into the static fields of [build] (android.os.Build). A field that cannot be written is left as it is and never stops the others or the game: the count says how
     * many now read the Frame's value, which is what the log tells.
     */
    static int apply(Class<?> build) {
        int written = 0;
        for (String[] field : FIELDS) {
            try {
                Field target = build.getDeclaredField(field[0]);
                if (!String.class.equals(target.getType())) continue;
                target.setAccessible(true);
                target.set(null, field[1]);
                if (field[1].equals(target.get(null))) written++;
            } catch (Throwable ignored) {
                // Not writable on this system: this field keeps the device's own value.
            }
        }
        return written;
    }
}
