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
    "steam_frame_identity",  // the device's names are the Steam Frame's (done by the hook, in android.os.Build: the layer does nothing for it)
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

}  // namespace gp
