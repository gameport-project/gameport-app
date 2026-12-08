// What GamePort's guard over its own sharpening decides for made-up games (xrlayer/sharpen_guard.h).
#include <cassert>
#include <cstdio>
#include <cstdlib>

#include "../sharpen_guard.h"

using gp::SharpenGuard;

// A game: a loading screen of [loading] frames at 11.1 ms whatever is done, then the game itself: [fast] ms without the pass, [atRelease] and [atEnd] ms with it in each mode.
static int run(float fast, float atRelease, float atEnd, int loading, int frames, int from = 0) {
    SharpenGuard g;
    if (from) g.Restore(from);
    for (int i = 0; i < frames; i++) {
        float ms = !g.Apply() ? fast : g.mode() == SharpenGuard::kAtRelease ? atRelease : atEnd;
        if (i < loading) ms = 11.1f;
        g.Frame(ms, 0.2f);
    }
    return g.mode();
}

// How many of 500 games lose the pass although it costs nothing, when their scenes alternate between two rates and last from [shortest] to [longest] seconds, over an hour.
static int wronglyMoved(int shortest, int longest) {
    int moved = 0;
    srand(7);
    for (int game = 0; game < 500; game++) {
        SharpenGuard g;
        float clock = 0.0f, change = 0.0f, ms = 11.1f;
        while (clock < 3600.0f) {
            if (clock >= change) {
                ms = ms > 12.0f ? 11.1f : 22.2f;
                change = clock + shortest + rand() % (longest - shortest + 1);
            }
            g.Frame(ms, 0.2f);
            clock += ms / 1000.0f;
        }
        if (g.mode() == SharpenGuard::kOff) moved++;
    }
    return moved;
}

int main() {
    for (int loading : {0, 150, 300, 900, 5000}) {
        assert(run(14.7f, 15.7f, 15.7f, loading, loading + 6000) == SharpenGuard::kAtRelease);   // a small cost: kept
        assert(run(11.1f, 47.0f, 11.8f, loading, loading + 6000) == SharpenGuard::kAtEndFrame);  // cured by the other moment
        assert(run(11.1f, 47.0f, 47.0f, loading, loading + 6000) == SharpenGuard::kOff);         // cured by neither: off
        assert(run(11.1f, 47.0f, 47.0f, loading, loading + 6000, 1) == SharpenGuard::kOff);      // a later run starts where the earlier one left
    }
    assert(run(30.0f, 31.0f, 31.0f, 600, 20000) == SharpenGuard::kAtRelease);  // a game slow by itself keeps the pass
    const int shortScenes = wronglyMoved(3, 20), middle = wronglyMoved(10, 60), longScenes = wronglyMoved(30, 180);
    printf("sharpen guard: passes wrongly turned off out of 500: %d (3-20 s), %d (10-60 s), %d (30-180 s)\n", shortScenes, middle, longScenes);
    assert(shortScenes <= 25 && middle <= 10 && longScenes <= 10);
    puts("sharpen guard: ok");
}
