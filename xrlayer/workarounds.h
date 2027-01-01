// The per-game workarounds this layer knows, asked for by their ids in GAMEPORT_XR_WORKAROUNDS ("presence,steam_frame_gpu"). The developer's console switches them on game by
// game; an id this layer does not know does nothing. The app only shows the ids listed here (core/model Workarounds.KNOWN, checked against this file by a test).
// Pure logic, tested on the host (test/workarounds_test.cpp).
#pragma once

#include <cstddef>
#include <cstring>

namespace gp {

constexpr const char* kWorkarounds[] = {
    "presence",         // the device is told off then on again on each return to the front (presence_replay.h)
    "steam_frame_gpu",  // a Unity game that asks the graphics chip's name is answered with the Steam Frame's
    "steam_frame_identity",  // the device's names are the Steam Frame's: android.os.Build by the hook, the names of the OpenXR runtime and of the headset by the layer
    "steam_frame_maker",
    "steam_voice_call",  // Steam's voice functions record the microphone like a call (done by the stand-in for Steam, which reads the same list; the layer does nothing)
    "steam_voice_off",   // Steam's voice functions leave the microphone alone (same)
};

// True when [id] is one of the comma separated ids of [list], whole: "presence" is not found in "presence_other".
inline bool HasWorkaround(const char* list, const char* id) {
    if (!list || !id || !*id) return false;
    const size_t length = strlen(id);
    for (const char* at = list; *at;) {
        const char* end = strchr(at, ',');
        const size_t size = end ? static_cast<size_t>(end - at) : strlen(at);
        if (size == length && strncmp(at, id, size) == 0) return true;
        at += size + (end ? 1 : 0);
    }
    return false;
}

// What the Steam Frame's own OpenXR runtime calls itself and the headset, for a game with the workaround "steam_frame_identity" (a game that reads "Oculus" there takes its Quest path whatever
// android.os.Build says: Vermillion looks for a scene its Steam build does not have). The headset's name is the one Valve gives in the documentation of its OpenXR utilities for Unity; the
// vendor is Valve's number.
constexpr const char* kFrameRuntimeName = "SteamVR/OpenXR";
constexpr const char* kFrameSystemName = "SteamVR/OpenXR : cv|10462";

inline bool ShowsSteamFrame(const char* workarounds) { return HasWorkaround(workarounds, "steam_frame_identity"); }

}  // namespace gp
