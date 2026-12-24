// Host test of the names a game reads through OpenXR when it is shown a Steam Frame (the workaround "steam_frame_identity", xrlayer/workarounds.h), against a fake Quest runtime. Run by
// scripts/test_xr_layer.sh when the OpenXR headers are there; each case runs in its own process.
#include "emulate_fixture.h"

namespace {

using namespace fixture;

XrResult XRAPI_CALL QuestInstance(XrInstance, XrInstanceProperties* properties) {
    snprintf(properties->runtimeName, sizeof(properties->runtimeName), "Oculus");
    return XR_SUCCESS;
}

XrResult XRAPI_CALL QuestSystem(XrInstance, XrSystemId, XrSystemProperties* properties) {
    snprintf(properties->systemName, sizeof(properties->systemName), "Meta Quest 3");
    properties->vendorId = 10291;
    return XR_SUCCESS;
}

void Expect(const char* workarounds, const char* chosenSystem, const std::string& runtime, const std::string& system, uint32_t vendor) {
    Reset(Family::Meta);
    g_getInstanceProperties = QuestInstance;
    g_getSystemProperties = QuestSystem;
    if (workarounds) setenv("GAMEPORT_XR_WORKAROUNDS", workarounds, 1); else unsetenv("GAMEPORT_XR_WORKAROUNDS");
    if (chosenSystem) setenv("GAMEPORT_XR_SYSTEM_NAME", chosenSystem, 1); else unsetenv("GAMEPORT_XR_SYSTEM_NAME");
    XrInstanceProperties instance{XR_TYPE_INSTANCE_PROPERTIES};
    CHECK(XR_SUCCEEDED(Layer_xrGetInstanceProperties(XR_NULL_HANDLE, &instance)));
    CHECK(runtime == instance.runtimeName);
    XrSystemProperties headset{XR_TYPE_SYSTEM_PROPERTIES};
    CHECK(XR_SUCCEEDED(Layer_xrGetSystemProperties(XR_NULL_HANDLE, 1, &headset)));
    CHECK(system == headset.systemName);
    CHECK(headset.vendorId == vendor);
}

void WithoutTheWorkaroundTheNamesAreTheDevices() { Expect(nullptr, nullptr, "Oculus", "Meta Quest 3", 10291); }
void AnotherWorkaroundChangesNoName() { Expect("presence,steam_frame_gpu", nullptr, "Oculus", "Meta Quest 3", 10291); }
void TheWorkaroundGivesTheSteamFramesNames() { Expect("steam_frame_identity", nullptr, "SteamVR/OpenXR", "SteamVR/OpenXR : cv", 10462); }
void ItWinsOverTheNameChosenForTheControllers() { Expect("steam_frame_identity", "Oculus Quest2|10291", "SteamVR/OpenXR", "SteamVR/OpenXR : cv", 10462); }

}  // namespace

int main(int argc, char** argv) {
    return RunCases(argc, argv,
                    {
                        {"WithoutTheWorkaroundTheNamesAreTheDevices", WithoutTheWorkaroundTheNamesAreTheDevices},
                        {"AnotherWorkaroundChangesNoName", AnotherWorkaroundChangesNoName},
                        {"TheWorkaroundGivesTheSteamFramesNames", TheWorkaroundGivesTheSteamFramesNames},
                        {"ItWinsOverTheNameChosenForTheControllers", ItWinsOverTheNameChosenForTheControllers},
                    });
}
