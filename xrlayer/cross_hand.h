// Actions whose control was moved by the layer to the other hand (the Steam Frame's right-hand X/Y become the device's left-hand X/Y, for instance) are bound on a hand
// the game does not name when it asks for their state: an action asked for "right hand" only hears the bindings of the right hand. The layer then also asks for the hand the
// control went to, and puts both answers together. Pure logic, tested on the host by scripts/test_xr_layer.sh.
#pragma once

namespace gp {

// Whether the answer for the hand the control went to turns on the one for the hand the game asked: only a pressed control turns a released one on, never the opposite.
inline bool WholeAnswerCounts(bool askedPressed, bool movedActive, bool movedPressed) { return !askedPressed && movedActive && movedPressed; }

}  // namespace gp
