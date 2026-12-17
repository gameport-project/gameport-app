// Which workarounds a list of ids asks for (xrlayer/workarounds.h).
#include <cstdio>
#include <cstdlib>

#include "../workarounds.h"

#define CHECK(cond) do { if (!(cond)) { fprintf(stderr, "FAILED: %s (line %d)\n", #cond, __LINE__); exit(1); } } while (0)

int main() {
    using gp::HasWorkaround;
    CHECK(HasWorkaround("presence", "presence"));
    CHECK(HasWorkaround("presence,steam_frame_gpu", "steam_frame_gpu"));
    CHECK(!HasWorkaround("presence_other,x", "presence"));
    CHECK(!HasWorkaround("xpresence", "presence"));
    CHECK(!HasWorkaround("", "presence"));
    CHECK(!HasWorkaround(nullptr, "presence"));
    CHECK(!HasWorkaround("presence,", ""));
    puts("workarounds_test: all checks passed");
}
