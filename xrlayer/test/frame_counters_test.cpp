#include <cstdio>
#include <string>

#include "../frame_counters.h"

static int failures = 0;
#define CHECK(cond)                                                    \
    do {                                                               \
        if (!(cond)) {                                                 \
            std::printf("FAILED line %d: %s\n", __LINE__, #cond);      \
            failures++;                                                \
        }                                                              \
    } while (0)

static bool Has(const std::string& text, const char* part) { return text.find(part) != std::string::npos; }

int main() {
    // A black screen: frames are waited for and begun, none is ended.
    {
        gp::FrameCounters c;
        c.Swapchain(1000, 2064, 2208, 43, 2, 1);
        for (int i = 0; i < 900; i++) { c.Wait(1000 + i * 10); c.Begin(1000 + i * 10); }
        CHECK(!c.Due(5000));
        CHECK(c.Due(11000));
        const std::string text = c.Roll(11000);
        CHECK(Has(text, "swapchain n=1 t=0 width=2064 height=2208 format=43 array=2 samples=1"));
        CHECK(Has(text, "window=1 from=0 to=10000 wait=900 begin=900 end=0 acquire=0 release=0 endEmpty=0 layersMin=-1 layersMax=0 sinceLastEndMs=-1"));
        CHECK(Has(text, "total t=10000 windows=1 wait=900 begin=900 end=0"));
        CHECK(Has(text, "swapchains=1 sinceLastEndMs=-1 sessionEnded=no"));
        CHECK(c.Roll(11001).empty());  // nothing more is due
    }
    // A game that ends frames, some of them empty.
    {
        gp::FrameCounters c;
        c.Wait(0);
        c.End(100, 2);
        c.End(200, 0);
        c.End(300, 5);
        c.Acquire(310);
        c.Release(320);
        const std::string text = c.Final(1300);
        CHECK(Has(text, "window=1 from=0 to=1300 wait=1 begin=0 end=3 acquire=1 release=1 endEmpty=1 layersMin=0 layersMax=5 sinceLastEndMs=1000"));
        CHECK(Has(text, "sessionEnded=yes"));
    }
    // Only the last windows and a few swapchains are kept: the text stays bounded.
    {
        gp::FrameCounters c;
        for (int i = 0; i < 40; i++) c.Swapchain(i, 64, 64, 1, 1, 1);
        for (int w = 0; w < 200; w++) { c.Wait(w * 10000 + 1); c.Roll((w + 1) * 10000 + 1); }
        const std::string text = c.Roll(2000000);
        const std::string last = c.Final(2000001);
        size_t lines = 0;
        for (char ch : last) if (ch == '\n') lines++;
        CHECK(lines <= gp::FrameCounters::kMaxWindowLines + gp::FrameCounters::kMaxSwapchainLines + 1);
        CHECK(Has(last, "swapchains=40"));
        (void)text;
    }
    // Nothing happened: no file.
    {
        gp::FrameCounters c;
        CHECK(c.Final(5).empty());
        CHECK(!c.Due(99999999));
    }
    if (failures == 0) std::printf("frame_counters_test: all passed\n");
    return failures == 0 ? 0 : 1;
}
