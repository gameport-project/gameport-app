// Host test of the swapchain the runtime is asked for when a game made for the Steam Frame wants images whose density map can be moved (Layer_xrCreateSwapchain, xrlayer/density_offset.h),
// on each kind of headset, against a fake runtime. Run by scripts/test_xr_layer.sh when the OpenXR headers are there; each case runs in its own process.
#include "emulate_fixture.h"

namespace {

using namespace fixture;

XrVulkanSwapchainCreateInfoMETA g_seen;
const void* g_seenNext;
int g_calls;
bool g_refuseFirst;

XrResult XRAPI_CALL FakeCreate(XrSession, const XrSwapchainCreateInfo* info, XrSwapchain* swapchain) {
    g_calls++;
    g_seenNext = info->next;
    if (info->next) g_seen = *static_cast<const XrVulkanSwapchainCreateInfoMETA*>(info->next);
    if (g_refuseFirst && g_calls == 1) return XR_ERROR_FEATURE_UNSUPPORTED;
    *swapchain = reinterpret_cast<XrSwapchain>(static_cast<uintptr_t>(7));
    return XR_SUCCESS;
}

// Makes a swapchain as Unity does and says which flags reached the runtime; [untouched]: the chain given is the game's own, not a copy.
uint32_t Ask(Family family, const char* platform, bool withheld, uint32_t flags, bool* untouched) {
    Reset(family);
    g_calls = 0;
    g_createSwapchain = FakeCreate;
    setenv("GAMEPORT_TEST_BOARD_PLATFORM", platform, 1);
    g_eyeFoveationWithheld = withheld;
    XrSwapchainCreateInfoFoveationFB foveation{XR_TYPE_SWAPCHAIN_CREATE_INFO_FOVEATION_FB};
    XrVulkanSwapchainCreateInfoMETA vulkan{XR_TYPE_VULKAN_SWAPCHAIN_CREATE_INFO_META, &foveation, flags, 0};
    XrSwapchainCreateInfo info{XR_TYPE_SWAPCHAIN_CREATE_INFO, &vulkan};
    info.usageFlags = XR_SWAPCHAIN_USAGE_COLOR_ATTACHMENT_BIT | XR_SWAPCHAIN_USAGE_INPUT_ATTACHMENT_BIT_KHR;
    info.width = info.height = 1430;
    info.arraySize = 2;
    info.sampleCount = info.faceCount = info.mipCount = 1;
    XrSwapchain swapchain = XR_NULL_HANDLE;
    CHECK(XR_SUCCEEDED(Layer_xrCreateSwapchain(XR_NULL_HANDLE, &info, &swapchain)));
    CHECK(vulkan.additionalCreateFlags == flags && info.next == &vulkan);
    CHECK(g_seen.next == &foveation);
    *untouched = g_seenNext == &vulkan;
    return g_seen.additionalCreateFlags;
}

void APico4IsNotGivenTheFlag() {
    bool untouched = true;
    CHECK(Ask(Family::Pico, "kona", true, 0xc000, &untouched) == 0x4000);
    CHECK(!untouched);
    CHECK(Has("swapchain image flags: the game asks 0xc000, the runtime is given 0x4000"));
}

void TheTriesAfterARefusalHaveNoFlagEither() {
    bool untouched = true;
    g_refuseFirst = true;
    CHECK(Ask(Family::Pico, "kona", true, 0xc000, &untouched) == 0x4000);
    CHECK(g_calls > 1 && !untouched);
}

void APico4WithTheEyesKeepsIt() {
    bool untouched = false;
    CHECK(Ask(Family::Pico, "kona", false, 0xc000, &untouched) == 0xc000);
    CHECK(untouched && Has("the foveation that follows the eyes is enabled"));
}

void APico4WithNothingToTakeOffKeepsTheChain() {
    bool untouched = false;
    CHECK(Ask(Family::Pico, "kona", true, 0x4000, &untouched) == 0x4000);
    CHECK(untouched);
}

void APico4UltraIsLeftAlone() {
    bool untouched = false;
    CHECK(Ask(Family::Pico, "anorak", true, 0xc000, &untouched) == 0xc000);
    CHECK(untouched && !Has("swapchain image flags") && !Has("vulkan driver"));
}

std::string LaunchText(const std::string& path) {
    std::string text;
    if (FILE* in = fopen(path.c_str(), "r")) {
        char part[2048];
        text.assign(part, fread(part, 1, sizeof(part), in));
        fclose(in);
    }
    return text;
}

XrResult XRAPI_CALL FakeEnd(XrSession, const XrFrameEndInfo*) { return XR_SUCCESS; }

// The second launch says the first one in its log, and both are in the file once an image was sent.
void EachLaunchIsWrittenAndTheNextOneTellsIt() {
    char path[] = "/tmp/gameport_launches_XXXXXX";
    const int made = mkstemp(path);
    CHECK(made >= 0);
    FILE* out = fdopen(made, "w");
    fputs("launch 1, before, image flags asked 0xc000, given 0x4000, 1 images, alive 2 s after the start\n", out);
    fclose(out);
    setenv("GAMEPORT_TEST_LAUNCH_FILE", path, 1);
    bool untouched = true;
    Ask(Family::Pico, "kona", true, 0xc000, &untouched);
    CHECK(Has("earlier launch 1, before") && Has("this is launch 2"));
    CHECK(LaunchText(path).find("launch 2, ") != std::string::npos && LaunchText(path).find("no image yet") != std::string::npos);
    g_endFrame = FakeEnd;
    XrFrameEndInfo frame{XR_TYPE_FRAME_END_INFO};
    Layer_xrEndFrame(XR_NULL_HANDLE, &frame);
    const std::string text = LaunchText(path);
    remove(path);
    CHECK(text.rfind("launch 1, before", 0) == 0);
    CHECK(text.find("given 0x4000, 1 images, alive 0 s") != std::string::npos);
}

void NoLaunchIsCountedElsewhere() {
    setenv("GAMEPORT_TEST_LAUNCH_FILE", "/tmp/gameport_launches_not_written", 1);
    bool untouched = false;
    Ask(Family::Pico, "anorak", true, 0xc000, &untouched);
    CHECK(!g_launch && !g_launchCounted && !Has("launch"));
    CHECK(LaunchText("/tmp/gameport_launches_not_written").empty());
}

void AQuest2IsLeftAlone() {
    bool untouched = false;
    CHECK(Ask(Family::Meta, "kona", true, 0xc000, &untouched) == 0xc000);
    CHECK(untouched && !Has("swapchain image flags") && !Has("vulkan driver"));
}

}  // namespace

int main(int argc, char** argv) {
    return RunCases(argc, argv,
                    {
                        {"APico4IsNotGivenTheFlag", APico4IsNotGivenTheFlag},
                        {"TheTriesAfterARefusalHaveNoFlagEither", TheTriesAfterARefusalHaveNoFlagEither},
                        {"APico4WithTheEyesKeepsIt", APico4WithTheEyesKeepsIt},
                        {"APico4WithNothingToTakeOffKeepsTheChain", APico4WithNothingToTakeOffKeepsTheChain},
                        {"APico4UltraIsLeftAlone", APico4UltraIsLeftAlone},
                        {"AQuest2IsLeftAlone", AQuest2IsLeftAlone},
                        {"EachLaunchIsWrittenAndTheNextOneTellsIt", EachLaunchIsWrittenAndTheNextOneTellsIt},
                        {"NoLaunchIsCountedElsewhere", NoLaunchIsCountedElsewhere},
                    });
}
