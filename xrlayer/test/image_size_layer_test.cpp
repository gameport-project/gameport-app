// Host test of the size of image the layer gives a game for the player's choice (Layer_xrEnumerateViewConfigurationViews), the largest it lets the game take, the line that
// tells another size was drawn (FrameCheck), and the Unity scale override left alone where there is no IL2CPP, against a fake runtime. Run by scripts/test_xr_layer.sh when
// the OpenXR headers are there; each case runs in its own process.
#include "emulate_fixture.h"

namespace {

using namespace fixture;

// The runtime of a Pico 4 Ultra: 1920 by 1920 recommended, 2560 by 2560 at most, for each of the two eyes.
XrResult XRAPI_CALL FakeViews(XrInstance, XrSystemId, XrViewConfigurationType, uint32_t capacity, uint32_t* count, XrViewConfigurationView* views) {
    *count = 2;
    for (uint32_t i = 0; views && i < capacity && i < 2; i++) {
        views[i].recommendedImageRectWidth = 1920;
        views[i].recommendedImageRectHeight = 1920;
        views[i].maxImageRectWidth = 2560;
        views[i].maxImageRectHeight = 2560;
        views[i].recommendedSwapchainSampleCount = 1;
        views[i].maxSwapchainSampleCount = 4;
    }
    return XR_SUCCESS;
}

void Setup(const char* side, const char* height) {
    Reset(Family::Pico);
    g_enumerateViews = FakeViews;
    if (side) setenv("GAMEPORT_XR_RESOLUTION", side, 1); else unsetenv("GAMEPORT_XR_RESOLUTION");
    if (height) setenv("GAMEPORT_XR_RESOLUTION_HEIGHT", height, 1); else unsetenv("GAMEPORT_XR_RESOLUTION_HEIGHT");
}

std::vector<XrViewConfigurationView> Views() {
    std::vector<XrViewConfigurationView> views(2, {XR_TYPE_VIEW_CONFIGURATION_VIEW});
    uint32_t count = 0;
    CHECK(XR_SUCCEEDED(Layer_xrEnumerateViewConfigurationViews(XR_NULL_HANDLE, 1, XR_VIEW_CONFIGURATION_TYPE_PRIMARY_STEREO, 2, &count, views.data())));
    CHECK(count == 2);
    return views;
}

// A frame whose projection layer shows an image of [width] by [height] for each eye.
void EndFrameOf(int32_t width, int32_t height) {
    XrCompositionLayerProjectionView views[2] = {{XR_TYPE_COMPOSITION_LAYER_PROJECTION_VIEW}, {XR_TYPE_COMPOSITION_LAYER_PROJECTION_VIEW}};
    for (auto& view : views) view.subImage.imageRect.extent = {width, height};
    XrCompositionLayerProjection projection{XR_TYPE_COMPOSITION_LAYER_PROJECTION};
    projection.viewCount = 2;
    projection.views = views;
    const XrCompositionLayerBaseHeader* layers[] = {reinterpret_cast<const XrCompositionLayerBaseHeader*>(&projection)};
    XrFrameEndInfo info{XR_TYPE_FRAME_END_INFO};
    info.layerCount = 1;
    info.layers = layers;
    FrameCheck(&info);
}

void NothingChosenLeavesTheRuntimesSizes() {
    Setup(nullptr, nullptr);
    const auto views = Views();
    for (const auto& view : views) {
        CHECK(view.recommendedImageRectWidth == 1920 && view.recommendedImageRectHeight == 1920);
        CHECK(view.maxImageRectWidth == 2560 && view.maxImageRectHeight == 2560);
    }
    CHECK(!Has("the size given to the game"));
    EndFrameOf(2400, 2400);
    CHECK(!Has("game draws"));
    unityscale::Install();
    CHECK(!Has("Unity image scale"));
}

void ChosenSizeIsGivenAndIsTheLargest() {
    Setup("2160", "2160");
    for (const auto& view : Views()) {
        CHECK(view.recommendedImageRectWidth == 2160 && view.recommendedImageRectHeight == 2160);
        CHECK(view.maxImageRectWidth == 2160 && view.maxImageRectHeight == 2160);
    }
    CHECK(Has("the size given to the game is 2160x2160, the largest 2160x2160 (the player's choice); the runtime recommends 1920x1920, the largest 2560x2560"));
}

void ChosenSizeAboveTheRuntimesLargestIsKept() {
    Setup("4000", "4000");
    for (const auto& view : Views()) {
        CHECK(view.recommendedImageRectWidth == 4000 && view.recommendedImageRectHeight == 4000);
        CHECK(view.maxImageRectWidth == 4000 && view.maxImageRectHeight == 4000);
    }
}

void LargestIsRoundedUpToFour() {
    Setup("2162", "2310");
    for (const auto& view : Views()) {
        CHECK(view.recommendedImageRectWidth == 2162 && view.recommendedImageRectHeight == 2310);
        CHECK(view.maxImageRectWidth == 2164 && view.maxImageRectHeight == 2312);
    }
}

void AnotherSizeDrawnIsTold() {
    Setup("2160", "2160");
    Views();
    EndFrameOf(2700, 2700);
    CHECK(Has("game draws 2700x2700 instead of the chosen 2160x2160"));
    // Said once.
    EndFrameOf(1800, 1800);
    CHECK(!Has("game draws 1800x1800"));
}

void TheChosenSizeDrawnIsSaidAsSuch() {
    Setup("2160", "2160");
    Views();
    EndFrameOf(2164, 2164);
    CHECK(Has("game draws 2164x2164, the chosen 2160x2160"));
    CHECK(!Has("instead of the chosen"));
}

void NoIl2cppNoOverride() {
    Setup("2160", "2160");
    unityscale::Install();
    CHECK(Has("Unity image scale: no libil2cpp.so in the game, nothing to override"));
}

}  // namespace

int main(int argc, char** argv) {
    return fixture::RunCases(argc, argv,
                             {{"NothingChosenLeavesTheRuntimesSizes", NothingChosenLeavesTheRuntimesSizes},
                              {"ChosenSizeIsGivenAndIsTheLargest", ChosenSizeIsGivenAndIsTheLargest},
                              {"ChosenSizeAboveTheRuntimesLargestIsKept", ChosenSizeAboveTheRuntimesLargestIsKept},
                              {"LargestIsRoundedUpToFour", LargestIsRoundedUpToFour},
                              {"AnotherSizeDrawnIsTold", AnotherSizeDrawnIsTold},
                              {"TheChosenSizeDrawnIsSaidAsSuch", TheChosenSizeDrawnIsSaidAsSuch},
                              {"NoIl2cppNoOverride", NoIl2cppNoOverride}});
}
