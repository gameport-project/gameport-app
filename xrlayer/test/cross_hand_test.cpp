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
    // The hand asked is released, the moved control is pressed: the press counts.
    CHECK(gp::WholeAnswerCounts(false, true, true));
    // Nothing pressed anywhere, or the whole action not active: nothing changes.
    CHECK(!gp::WholeAnswerCounts(false, true, false));
    CHECK(!gp::WholeAnswerCounts(false, false, true));
    // Already pressed on the hand asked: its own answer stays.
    CHECK(!gp::WholeAnswerCounts(true, true, true));
    CHECK(!gp::WholeAnswerCounts(true, true, false));
    if (failures == 0) std::printf("cross_hand_test: all passed\n");
    return failures == 0 ? 0 : 1;
}
