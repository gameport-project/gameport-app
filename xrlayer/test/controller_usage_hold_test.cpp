// How long a boolean action stays pressed in one go, as the usage file tells it (xrlayer/controller_usage.h), for each hand.
#include <cstdio>
#include <cstdlib>
#include <string>

#include "../controller_usage.h"

#define CHECK(cond) do { if (!(cond)) { fprintf(stderr, "FAILED: %s (line %d)\n", #cond, __LINE__); exit(1); } } while (0)

int main() {
    gp::ControllerUsage usage;
    // Left hand: pressed from 1000 to 3300 ms, a tap of 150 ms later; right hand: a single tap.
    for (int64_t t = 1000; t <= 3300; t += 100) usage.NoteHold(7, "left", true, t);
    usage.NoteHold(7, "left", false, 3400);
    usage.NoteHold(7, "left", true, 5000);
    usage.NoteHold(7, "left", true, 5150);
    usage.NoteHold(7, "left", false, 5200);
    usage.NoteHold(7, "right", true, 2000);
    usage.NoteHold(7, "right", false, 2100);
    usage.NoteHold(8, "left", false, 2000);  // never pressed: nothing kept
    const std::string text = usage.Format([](uint64_t id) { return "a" + std::to_string(id) + "|act"; });
    CHECK(text.find("hold|a7|act|hand=left|presses=2|longest_ms=2300\n") != std::string::npos);
    CHECK(text.find("hold|a7|act|hand=right|presses=1|longest_ms=0\n") != std::string::npos);
    CHECK(text.find("a8|act") == std::string::npos);
    usage.Reset();
    CHECK(usage.Format([](uint64_t) { return std::string("a1|x"); }).find("hold|") == std::string::npos);
    puts("controller_usage_hold_test: all checks passed");
}
