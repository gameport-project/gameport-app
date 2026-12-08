// When the layer tells a game again that the headset is worn (xrlayer/presence_replay.h).
#include <cstdio>
#include <cstdlib>

#include "../presence_replay.h"

#define CHECK(cond) do { if (!(cond)) { fprintf(stderr, "FAILED: %s (line %d)\n", #cond, __LINE__); exit(1); } } while (0)

int main() {
    using gp::PresenceReplay;
    const int64_t late = PresenceReplay::kDelayMs;
    uint64_t session = 0;

    // A start says nothing: the focus was never lost.
    PresenceReplay replay;
    replay.Presence(7, true);
    replay.State(7, 4, 0);
    replay.State(7, 5, 10);
    CHECK(!replay.Take(10 + late, session));

    // Lost and back: told once, after the delay, for that session.
    replay.State(7, 4, 100);
    replay.State(7, 5, 200);
    CHECK(!replay.Take(200 + late - 1, session));
    CHECK(replay.Take(200 + late, session) && session == 7);
    CHECK(!replay.Take(200 + 2 * late, session));

    // The headset was taken off: the runtime says so, and nothing is made up.
    replay.State(7, 4, 5000);
    replay.Presence(7, false);
    replay.State(7, 5, 5100);
    CHECK(!replay.Take(5100 + late, session));

    // The runtime announces it itself before the delay is over: nothing more is said.
    replay.Presence(7, true);
    replay.State(7, 3, 6000);
    replay.State(7, 5, 6100);
    replay.Presence(7, true);
    CHECK(!replay.Take(6100 + late, session));

    // Focus lost again before the delay: not told while away.
    replay.State(7, 4, 7000);
    replay.State(7, 5, 7100);
    replay.State(7, 4, 7200);
    CHECK(!replay.Take(7200 + late, session));

    // A runtime that never announces presence (or a game that did not ask for it) is never told anything.
    PresenceReplay silent;
    silent.State(7, 5, 0);
    silent.State(7, 4, 1);
    silent.State(7, 5, 2);
    CHECK(!silent.Take(2 + late, session));

    // A new session forgets the old one.
    replay.State(8, 5, 9000);
    replay.State(8, 4, 9100);
    replay.State(8, 5, 9200);
    CHECK(!replay.Take(9200 + late, session));

    // The session is destroyed while something is due: nothing is said, and a session with the same handle starts from nothing.
    PresenceReplay gone;
    gone.Presence(9, true);
    gone.State(9, 5, 0);
    gone.State(9, 4, 1);
    gone.State(9, 5, 2);
    gone.Reset();
    CHECK(!gone.Take(2 + late, session));
    gone.State(9, 4, 3000);
    gone.State(9, 5, 3001);
    CHECK(!gone.Take(3001 + late, session));

    puts("presence_replay_test: all checks passed");
}
