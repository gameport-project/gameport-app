// When the layer tells a game that the headset went off and on again (xrlayer/presence_replay.h).
#include <cstdio>
#include <cstdlib>

#include "../presence_replay.h"

#define CHECK(cond) do { if (!(cond)) { fprintf(stderr, "FAILED: %s (line %d)\n", #cond, __LINE__); exit(1); } } while (0)

int main() {
    using gp::PresenceReplay;
    const int64_t late = PresenceReplay::kDelayMs;
    const int64_t gap = PresenceReplay::kGapMs;
    uint64_t session = 0;
    bool present = false;

    // A start says nothing: the focus was never lost.
    PresenceReplay replay;
    replay.Presence(7, true);
    replay.State(7, 4, 0);
    replay.State(7, 5, 10);
    CHECK(!replay.Take(10 + late, session, present));

    // Lost and back: told "absent" after the delay, then "present" after the gap, once.
    replay.State(7, 4, 100);
    replay.State(7, 5, 200);
    CHECK(!replay.Take(200 + late - 1, session, present));
    CHECK(replay.Take(200 + late, session, present) && session == 7 && !present);
    CHECK(!replay.Take(200 + late + gap - 1, session, present));
    CHECK(replay.Take(200 + late + gap, session, present) && present);
    CHECK(!replay.Take(200 + 3 * late, session, present));

    // The menu is opened again between the two: "present" is owed, and said on the next return.
    replay.State(7, 4, 3000);
    replay.State(7, 5, 3100);
    CHECK(replay.Take(3100 + late, session, present) && !present);
    replay.State(7, 4, 3100 + late + 1);
    CHECK(!replay.Take(3100 + late + gap, session, present));
    replay.State(7, 5, 6000);
    CHECK(replay.Take(6000 + late, session, present) && present);
    CHECK(!replay.Take(6000 + 3 * late, session, present));

    // The headset was taken off: the runtime says so, and nothing is made up.
    replay.State(7, 4, 10000);
    replay.Presence(7, false);
    replay.State(7, 5, 10100);
    CHECK(!replay.Take(10100 + late, session, present));

    // The runtime announces it itself between the two: its word stands, nothing more is said.
    replay.Presence(7, true);
    replay.State(7, 4, 12000);
    replay.State(7, 5, 12100);
    CHECK(replay.Take(12100 + late, session, present) && !present);
    replay.Presence(7, true);
    CHECK(!replay.Take(12100 + late + gap, session, present));

    // A runtime that never announces presence (or a game that did not ask for it) is never told anything.
    PresenceReplay silent;
    silent.State(7, 5, 0);
    silent.State(7, 4, 1);
    silent.State(7, 5, 2);
    CHECK(!silent.Take(2 + late, session, present));

    // A new session forgets the old one.
    replay.State(8, 5, 20000);
    replay.State(8, 4, 20100);
    replay.State(8, 5, 20200);
    CHECK(!replay.Take(20200 + late, session, present));

    // The session is destroyed while something is due: nothing is said, and a session with the same handle starts from nothing.
    PresenceReplay gone;
    gone.Presence(9, true);
    gone.State(9, 5, 0);
    gone.State(9, 4, 1);
    gone.State(9, 5, 2);
    gone.Reset();
    CHECK(!gone.Take(2 + late, session, present));
    gone.State(9, 4, 3000);
    gone.State(9, 5, 3001);
    CHECK(!gone.Take(3001 + late, session, present));

    puts("presence_replay_test: all checks passed");
}
