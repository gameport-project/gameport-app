// Host test of the size of image the layer gives a game, the largest it lets it take, and how it tells another size was drawn (xrlayer/image_size.h).
// Run by scripts/test_xr_layer.sh.
#include <cstdio>

#include "../image_size.h"

namespace {

int g_failures = 0;
#define CHECK(condition)                                                                 \
    do {                                                                                 \
        if (!(condition)) {                                                              \
            std::printf("FAILED: %s (line %d)\n", #condition, __LINE__);                 \
            g_failures++;                                                                \
        }                                                                                \
    } while (0)

bool Is(gp::ImageSize size, uint32_t width, uint32_t height) { return size.width == width && size.height == height; }

}  // namespace

int main() {
    // Rounding up to a multiple of 4, as Unreal does.
    CHECK(gp::RoundUpToMultipleOf4(0) == 0);
    CHECK(gp::RoundUpToMultipleOf4(1) == 4);
    CHECK(gp::RoundUpToMultipleOf4(2160) == 2160);
    CHECK(gp::RoundUpToMultipleOf4(2162) == 2164);
    CHECK(gp::RoundUpToMultipleOf4(4095) == 4096);

    // Nothing chosen leaves the runtime's recommendation.
    CHECK(Is(gp::GivenImageSize(0, 0, 1920, 1920), 1920, 1920));
    CHECK(Is(gp::GivenImageSize(-5, 0, 1920, 1920), 1920, 1920));
    // A choice is given as it is: 4000 asked is 4000 given, 1900 is 1900.
    CHECK(Is(gp::GivenImageSize(4000, 4000, 1920, 1920), 4000, 4000));
    CHECK(Is(gp::GivenImageSize(1900, 1900, 1920, 1920), 1900, 1900));
    // A screen that is not square: the height comes with the choice, or in the recommendation's proportion.
    CHECK(Is(gp::GivenImageSize(2064, 2208, 1680, 1760), 2064, 2208));
    CHECK(Is(gp::GivenImageSize(2000, 0, 1000, 1100), 2000, 2200));
    // Odd sides are made even, and the bounds hold.
    CHECK(Is(gp::GivenImageSize(2161, 2161, 1920, 1920), 2160, 2160));
    CHECK(Is(gp::GivenImageSize(9000, 9000, 1920, 1920), 4416, 4416));
    CHECK(Is(gp::GivenImageSize(10, 10, 1920, 1920), 64, 64));
    // No recommendation: nothing to give.
    CHECK(Is(gp::GivenImageSize(2000, 2000, 0, 0), 0, 0));

    // A test file's scale of the recommendation.
    CHECK(Is(gp::ScaledImageSize(1.0, 1920, 1920), 1920, 1920));
    CHECK(Is(gp::ScaledImageSize(1.5, 1920, 1920), 2880, 2880));
    CHECK(Is(gp::ScaledImageSize(3.0, 1920, 1920), 4416, 4416));
    CHECK(Is(gp::ScaledImageSize(0.01, 1920, 1920), 1920, 1920));

    // The largest image the game may take is the choice, rounded up to a multiple of 4 and held to the cap.
    CHECK(Is(gp::LargestImageForChoice({4000, 4000}), 4000, 4000));
    CHECK(Is(gp::LargestImageForChoice({1900, 1900}), 1900, 1900));
    CHECK(Is(gp::LargestImageForChoice({2162, 2310}), 2164, 2312));
    CHECK(Is(gp::LargestImageForChoice({4096, 4094}), 4096, 4096));
    // What Unreal then draws: ceil(recommended x density) held to the largest, rounded up to 4. With any density of 1 or more, the chosen size.
    {
        const gp::ImageSize given = gp::GivenImageSize(2700, 2700, 2160, 2160);
        const gp::ImageSize largest = gp::LargestImageForChoice(given);
        for (double density : {1.0, 1.2, 1.25, 2.0}) {
            uint32_t width = static_cast<uint32_t>(given.width * density + 0.999999);
            width = gp::RoundUpToMultipleOf4(std::min(width, largest.width));
            CHECK(width == 2700);
        }
    }

    // Another size drawn: more than 1 % away on a side.
    CHECK(!gp::DrawsOtherSize({2160, 2160}, {2160, 2160}));
    CHECK(!gp::DrawsOtherSize({2164, 2164}, {2162, 2162}));  // Unreal's rounding to 4
    CHECK(!gp::DrawsOtherSize({2181, 2160}, {2160, 2160}));  // 21 of 2160 is under 1 %
    CHECK(gp::DrawsOtherSize({2182, 2160}, {2160, 2160}));
    CHECK(gp::DrawsOtherSize({2700, 2700}, {2160, 2160}));  // a game's own scale of 1.25
    CHECK(gp::DrawsOtherSize({2160, 1900}, {2160, 2160}));
    CHECK(gp::DrawsOtherSize({1080, 1080}, {2160, 2160}));
    // Unknown sizes say nothing.
    CHECK(!gp::DrawsOtherSize({0, 0}, {2160, 2160}));
    CHECK(!gp::DrawsOtherSize({2700, 2700}, {0, 0}));

    // Unity's scale: 1 is kept quietly, anything else is told.
    CHECK(!gp::OtherScale(1.0f));
    CHECK(!gp::OtherScale(1.0004f));
    CHECK(gp::OtherScale(1.25f));
    CHECK(gp::OtherScale(0.91f));
    CHECK(gp::OtherScale(0.0f));

    if (g_failures == 0) std::printf("image_size_test: all checks passed\n");
    return g_failures == 0 ? 0 : 1;
}
