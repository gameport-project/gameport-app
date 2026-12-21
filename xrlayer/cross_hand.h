// Buttons the layer moved to the other hand (the Steam Frame's right-hand X, Y and menu become the device's left-hand X, Y and menu, for instance). Bound to the game's action
// as they are, the runtime would credit such a button to the hand it now sits on: a game that asks its action for that hand would hear it as one of its own controls of
// that hand (the device's left menu as the Steam Frame's left "view" button, which made Arizona Sunshine open its menu and close it in the same frame). So a moved button of
// an on/off action is bound to an action of the layer instead, in a set of its own, and its state is added only to the hand the game bound it on. A value or a stick
// moved to the other hand (none is, in practice) is still bound to the game's action. Pure logic, tested on the host by scripts/test_xr_layer.sh.
#pragma once

#include <cstdint>
#include <string>
#include <utility>
#include <vector>

namespace gp {

// Whether the moved button's answer turns on the one for the hand the game asked: only a pressed button turns a released one on, never the opposite.
inline bool WholeAnswerCounts(bool askedPressed, bool movedActive, bool movedPressed) { return !askedPressed && movedActive && movedPressed; }

// Whether a moved button answers when the game asks its action for [askedHand] ("left", "right", or "" when it names no hand): for the hand the game bound it on, and
// for no hand, never for the hand the button went to.
inline bool MovedAnswersFor(const std::string& askedHand, const std::string& fromHand) { return askedHand.empty() || askedHand == fromHand; }

// The sets the game made active at its last sync, each with the hand it named ("" for both hands).
using ActiveSets = std::vector<std::pair<uint64_t, std::string>>;

// Whether the game's set [set] was active for [hand] at its last sync: a moved button stays silent while the game has turned the set of its action off.
inline bool SetActiveFor(const ActiveSets& active, uint64_t set, const std::string& hand) {
    for (const auto& item : active) {
        if (item.first == set && (item.second.empty() || item.second == hand)) return true;
    }
    return false;
}

// Whether a binding goes through an action of the layer: a button moved to the other hand, for an on/off action. Anything else is given to the runtime with the game's action.
inline bool RoutesThroughLayer(bool boolAction, bool crossHand) { return boolAction && crossHand; }

}  // namespace gp
