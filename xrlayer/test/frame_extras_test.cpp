#include <cstdio>

#include "../frame_extras.h"

static int failures = 0;
#define CHECK(cond)                                                    \
    do {                                                               \
        if (!(cond)) {                                                 \
            std::printf("FAILED line %d: %s\n", __LINE__, #cond);      \
            failures++;                                                \
        }                                                              \
    } while (0)

int main() {
    // The Quest's table of Red Matter 2: nothing on the left X and Y, nothing on the right X and Y. The Steam Frame's X and Y are wanted.
    const std::set<std::string> redMatter = {"left:trigger", "left:squeeze", "left:thumbstick", "left:menu", "right:a", "right:b", "right:trigger", "right:squeeze", "right:thumbstick"};
    CHECK(gp::FrameOnlyControlWanted(redMatter, "right:x"));
    CHECK(gp::FrameOnlyControlWanted(redMatter, "right:y"));
    CHECK(gp::FrameOnlyControlWanted(redMatter, "left:dpad_up"));
    // What the Quest's table binds is never added again, and the other controls are not this function's to move.
    CHECK(!gp::FrameOnlyControlWanted(redMatter, "right:a"));
    CHECK(!gp::FrameOnlyControlWanted(redMatter, "left:thumbstick"));
    CHECK(!gp::FrameOnlyControlWanted(redMatter, "right:menu"));
    CHECK(!gp::FrameOnlyControlWanted(redMatter, "right:bumper"));
    CHECK(!gp::FrameOnlyControlWanted(redMatter, "right:thumbstick"));
    // A table that already uses the left X or Y is left as it is: the Steam Frame's controls would land on what it already binds.
    const std::set<std::string> usesLeftX = {"left:x", "right:a", "right:b"};
    CHECK(!gp::FrameOnlyControlWanted(usesLeftX, "right:y"));
    const std::set<std::string> usesLeftY = {"left:y", "right:a"};
    CHECK(!gp::FrameOnlyControlWanted(usesLeftY, "right:x"));
    // A table that binds the right X itself does not get it twice.
    const std::set<std::string> hasRightX = {"right:x", "right:a"};
    CHECK(!gp::FrameOnlyControlWanted(hasRightX, "right:x"));
    // A key that is not "hand:group" is nothing.
    CHECK(!gp::FrameOnlyControlWanted(redMatter, "x"));
    if (failures == 0) std::printf("frame_extras_test: all passed\n");
    return failures == 0 ? 0 : 1;
}
