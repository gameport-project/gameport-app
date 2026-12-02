// The size of image the layer gives a game for one eye when the player chose one, the largest it lets the game take, and how it tells that the game drew another
// size. Pure logic, no OpenXR, so it is tested on the host (scripts/test_xr_layer.sh).
#pragma once

#include <algorithm>
#include <cstdint>

namespace gp {

// The most a side of the image may be: what a game can be asked for without asking for the impossible (the app holds its choices under it as well).
constexpr uint32_t kMaxImageSide = 4416;
// The least a side may be: under it a choice is a mistake, not a size.
constexpr uint32_t kMinImageSide = 64;

struct ImageSize {
    uint32_t width;
    uint32_t height;
};

inline bool operator==(ImageSize a, ImageSize b) { return a.width == b.width && a.height == b.height; }

// A side rounded up to a multiple of 4, as Unreal rounds the size it draws.
inline uint32_t RoundUpToMultipleOf4(uint32_t side) { return side > 0xFFFFFFF0u ? 0xFFFFFFF0u : (side + 3u) & ~3u; }

// The size given to the game for one eye: the width the player chose ([chosenSide], in pixels) and the height when GamePort knows the screen's ([chosenHeight], else
// in the proportion of the runtime's recommendation), both even and within the bounds. Nothing chosen ([chosenSide] 0) or nothing recommended leaves the recommendation.
inline ImageSize GivenImageSize(int chosenSide, int chosenHeight, uint32_t recommendedWidth, uint32_t recommendedHeight) {
    if (chosenSide <= 0 || recommendedWidth == 0) return {recommendedWidth, recommendedHeight};
    const uint32_t side = std::min<uint32_t>(kMaxImageSide, static_cast<uint32_t>(chosenSide));
    const uint32_t width = std::max<uint32_t>(kMinImageSide, side & ~1u);
    uint32_t height = chosenHeight > 0 ? static_cast<uint32_t>(chosenHeight) : static_cast<uint32_t>(static_cast<double>(recommendedHeight) * side / recommendedWidth + 0.5);
    height = std::min<uint32_t>(kMaxImageSide, std::max<uint32_t>(kMinImageSide, height & ~1u));
    return {width, height};
}

// The size given to the game from a scale of the recommended one (a test file): even, within the bounds. A scale out of 0.1 to 8, or 1, leaves the recommendation.
inline ImageSize ScaledImageSize(double scale, uint32_t recommendedWidth, uint32_t recommendedHeight) {
    if (!(scale >= 0.1 && scale <= 8.0) || scale == 1.0) return {recommendedWidth, recommendedHeight};
    auto scaled = [scale](uint32_t recommended) {
        uint32_t value = static_cast<uint32_t>(recommended * scale + 0.5);
        if (value > kMaxImageSide) value = kMaxImageSide;
        return std::max<uint32_t>(kMinImageSide, value & ~1u);
    };
    return {scaled(recommendedWidth), scaled(recommendedHeight)};
}

// The largest image the game is told it may take when the player chose [given]: the same size, each side rounded up to a multiple of 4 and never past the cap. Unreal
// draws its recommended size times its own density, held to this largest one and rounded up to a multiple of 4: so it draws the chosen size, whatever density it sets.
inline ImageSize LargestImageForChoice(ImageSize given) {
    return {std::min(kMaxImageSide, RoundUpToMultipleOf4(given.width)), std::min(kMaxImageSide, RoundUpToMultipleOf4(given.height))};
}

// Whether the game draws another size than the one given to it: a side more than 1 % away. A size that is not known (0) says nothing.
inline bool DrawsOtherSize(ImageSize drawn, ImageSize given) {
    if (drawn.width == 0 || drawn.height == 0 || given.width == 0 || given.height == 0) return false;
    auto away = [](uint32_t a, uint32_t b) {
        const uint64_t gap = a > b ? a - b : b - a;
        return gap * 100 > static_cast<uint64_t>(b);
    };
    return away(drawn.width, given.width) || away(drawn.height, given.height);
}

// Unity's own image scale is kept at 1 when the player chose a size: whether a scale the game asks for is another one, worth a line in the log.
inline bool OtherScale(float asked) { return !(asked > 0.999f && asked < 1.001f); }

}  // namespace gp
