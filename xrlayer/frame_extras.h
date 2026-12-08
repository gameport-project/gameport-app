// A game that has the Quest's controls and the Steam Frame's, read through the Quest's on a Pico: the Steam Frame's controls the Quest's table leaves out are still the game's
// (Red Matter 2 binds the X and Y of the Steam Frame's right hand only on its Steam Frame table, and a tutorial asks for them). Pure logic, no OpenXR, tested on the host
// (scripts/test_xr_layer.sh).
#pragma once

#include <set>
#include <string>
#include <vector>

namespace gp {

// [touchKeys]: the "hand:group" controls the Quest's table binds. [candidate]: the Steam Frame's control being looked at, as "hand:group" ("right:x", "left:dpad_up").
// True when it must be added to the Quest's table: a control of the face (x, y) or of the d-pad that the Quest's table does not bind, and only when the Quest's table binds
// nothing on the left X and Y of the device either, which is where these controls land: a table that already uses them is left as it is.
inline bool FrameOnlyControlWanted(const std::set<std::string>& touchKeys, const std::string& candidate) {
    if (touchKeys.count(candidate)) return false;
    const size_t colon = candidate.find(':');
    if (colon == std::string::npos) return false;
    const std::string group = candidate.substr(colon + 1);
    const bool face = group == "x" || group == "y";
    const bool dpad = group.compare(0, 5, "dpad_") == 0;
    if (!face && !dpad) return false;
    return !touchKeys.count("left:x") && !touchKeys.count("left:y");
}

}  // namespace gp
