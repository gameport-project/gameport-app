#include <cstdio>

#include "../cross_hand.h"

static int failures = 0;
#define CHECK(cond)                                                    \
    do {                                                               \
        if (!(cond)) {                                                 \
            std::printf("FAILED line %d: %s\n", __LINE__, #cond);      \
            failures++;                                                \
        }                                                              \
    } while (0)

int main() {
    // The hand asked is released, the moved button is pressed: the press counts.
    CHECK(gp::WholeAnswerCounts(false, true, true));
    // Nothing pressed anywhere, or the moved button not active: nothing changes.
    CHECK(!gp::WholeAnswerCounts(false, true, false));
    CHECK(!gp::WholeAnswerCounts(false, false, true));
    // Already pressed on the hand asked: its own answer stays.
    CHECK(!gp::WholeAnswerCounts(true, true, true));
    CHECK(!gp::WholeAnswerCounts(true, true, false));

    // The Steam Frame's right menu, moved to the device's left menu (Arizona Sunshine): heard when the game asks for the right hand, never when it asks for the left one
    // (the game's left "view" button of the same action), and heard when it names no hand.
    CHECK(gp::MovedAnswersFor("right", "right"));
    CHECK(!gp::MovedAnswersFor("left", "right"));
    CHECK(gp::MovedAnswersFor("", "right"));
    // The Frame's right X moved to the device's left X, in an action whose left d-pad right is on the device's left Y: asked for the left hand, the moved X does not count.
    CHECK(!gp::MovedAnswersFor("left", "right"));
    // A path that is not a hand never hears a moved button.
    CHECK(!gp::MovedAnswersFor("-", "right"));
    CHECK(!gp::MovedAnswersFor("-", "left"));

    // The game's set made active for both hands, for one hand, or not at all.
    const gp::ActiveSets both = {{7, ""}};
    CHECK(gp::SetActiveFor(both, 7, "right"));
    CHECK(gp::SetActiveFor(both, 7, "left"));
    const gp::ActiveSets leftOnly = {{7, "left"}, {9, ""}};
    CHECK(gp::SetActiveFor(leftOnly, 7, "left"));
    CHECK(!gp::SetActiveFor(leftOnly, 7, "right"));
    CHECK(gp::SetActiveFor(leftOnly, 9, "right"));
    // Turned off (not in the sync at all), or never synced yet: the moved button stays silent.
    CHECK(!gp::SetActiveFor(leftOnly, 8, "right"));
    CHECK(!gp::SetActiveFor(gp::ActiveSets{}, 7, "right"));

    // Only a button of an on/off action moved to the other hand goes through the layer's action; a value or a stick, or a control on its own hand, stays the game's.
    CHECK(gp::RoutesThroughLayer(true, true));
    CHECK(!gp::RoutesThroughLayer(false, true));
    CHECK(!gp::RoutesThroughLayer(true, false));
    CHECK(!gp::RoutesThroughLayer(false, false));

    if (failures == 0) std::printf("cross_hand_test: all passed\n");
    return failures == 0 ? 0 : 1;
}
