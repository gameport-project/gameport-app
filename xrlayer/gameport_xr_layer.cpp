// GamePort OpenXR API layer.
//
// Loaded by the OpenXR loader inside a patched game. It does two things:
//  * logs what the game asks of the runtime where that helps to understand compatibility
//    problems (swapchain creation, interaction profile bindings), tag "GPXR";
//  * when the player sits, raises the game's world so it sees them at their standing eye height.
//
// Seated mode: the game measures the player against the floor ("stage" space). Sitting, the head
// is too low. The layer measures the real head height once per session, computes the gap to the
// standing eye height the player configured, and adds that gap to every pose the game reads in a
// floor-based space. It takes the same gap off the poses the game submits for display, so what is
// shown still lines up with where the head really is: the virtual floor simply sits lower.
//
// Configuration (set by GamePort's hook before the game starts):
//   GAMEPORT_XR_SEATED=1          turn seated mode on
//   GAMEPORT_XR_EYE_CM=<number>   standing eye height, in centimetres

#include <android/log.h>
#include <dirent.h>
#include <dlfcn.h>
#include <errno.h>
#ifdef __ANDROID__
#include <elf.h>
#endif
#include <fcntl.h>
#include <inttypes.h>
#include <limits.h>
#include <stdarg.h>
#include <sys/mman.h>
#include <sys/stat.h>
#include <unistd.h>
#if defined(__ANDROID__) || defined(__linux__)
#include <link.h>
#define GP_HAS_PHDR 1
#endif
#ifdef __ANDROID__
#include <sys/system_properties.h>
#endif
#include <jni.h>
#include <math.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include <algorithm>
#include <atomic>
#include <chrono>
#include <map>
#include <mutex>
#include <set>
#include <string>
#include <thread>
#include <unordered_map>
#include <vector>

#define XR_USE_PLATFORM_ANDROID
#define XR_USE_GRAPHICS_API_VULKAN
#include <vulkan/vulkan.h>
#include <openxr/openxr.h>
#include <openxr/openxr_loader_negotiation.h>
#include <openxr/openxr_platform.h>

#include "action_trace.h"
#include "controller_allocation.h"
#include "controller_tables.h"
#include "controller_usage.h"
#include "density_offset.h"
#include "launch_list.h"
#include "frame_counters.h"
#include "profile_signature.h"
#include "haptic_scale.h"
#include "image_size.h"
#include "obb_redirect.h"
#include "presence_replay.h"
#include "workarounds.h"
#include "palm_tilt.h"
#include "cross_hand.h"
#include "frame_extras.h"
#include "next_chain.h"
#include "fsr_pass.h"
#include "gpu_driver.h"
#include "gpu_density.h"
#include "sharpen_guard.h"

#define TAG "GPXR"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)

namespace {

constexpr float kMaxOffsetMeters = 1.0f;
constexpr int kCalibrationSamples = 90;
constexpr float kAlreadyStandingMeters = 0.10f;

PFN_xrGetInstanceProcAddr g_nextGetInstanceProcAddr = nullptr;
XrInstance g_instance = XR_NULL_HANDLE;
XrSession g_session = XR_NULL_HANDLE;

// Every controller table the game gave and what its controls did while it ran, for the report (controller_tables.h, controller_usage.h): written to
// xr_controller_tables.txt and xr_controller_usage.txt in the game's folder. They only describe: nothing the game or the runtime is told depends on them.
gp::ControllerTables g_tables;
gp::ControllerUsage g_usage;
std::atomic<bool> g_tablesDirty{false};  // the tables changed since they were last written

int64_t NowMs() { return std::chrono::duration_cast<std::chrono::milliseconds>(std::chrono::steady_clock::now().time_since_epoch()).count(); }

PFN_xrCreateReferenceSpace g_createReferenceSpace = nullptr;
PFN_xrDestroySpace g_destroySpace = nullptr;
PFN_xrLocateSpace g_locateSpace = nullptr;
PFN_xrLocateSpaces g_locateSpaces = nullptr;
PFN_xrLocateViews g_locateViews = nullptr;
PFN_xrEndFrame g_endFrame = nullptr;
PFN_xrBeginFrame g_beginFrame = nullptr;
// Counts of the frame calls, for the report (frame_counters.h): written to xr_frame_counters.txt in the game's folder every 10 seconds and when the session ends. They only describe.
gp::FrameCounters g_frameCounters;
std::string GamePortFolder();
bool WriteFileAtomically(const std::string& path, const std::string& text);
void CountFrameCall() {
    const int64_t now = NowMs();
    if (!g_frameCounters.Due(now)) return;
    const std::string text = g_frameCounters.Roll(now);
    if (text.empty()) return;
    static const std::string folder = GamePortFolder();
    if (!folder.empty()) WriteFileAtomically(folder + "xr_frame_counters.txt", text);
}
void WriteFrameCountersFinal() {
    const std::string text = g_frameCounters.Final(NowMs());
    const std::string folder = GamePortFolder();
    if (!text.empty() && !folder.empty()) WriteFileAtomically(folder + "xr_frame_counters.txt", text);
}
PFN_xrEnumerateEnvironmentBlendModes g_enumerateBlendModes = nullptr;
// The player chose passthrough for this game: the alpha blend mode is offered to it when the runtime does not (see Layer_xrEnumerateEnvironmentBlendModes).
std::atomic<bool> g_offerAlphaBlend{false};
std::atomic<bool> g_alphaOffered{false};   // the runtime did not offer it and the layer did
std::atomic<bool> g_alphaByLayerBit{false};  // Pico offers the alpha blend mode itself, but blends only the layers that say so: the player chose passthrough
std::atomic<bool> g_alphaRefused{false};   // the runtime refused a frame in that mode: frames go out opaque from then on

// The headset refuses the alpha blend mode for some apps (the runtime answers -42 to a frame in that mode, whatever the manifest says), but it shows the real world to an app
// that submits Meta's passthrough layer under its own. A game that asks for the alpha blend mode is given that layer: the frame goes out opaque, with the passthrough layer
// first and the game's layers blending over it by their own alpha.
constexpr const char* kFbPassthrough = "XR_FB_passthrough";
PFN_xrCreatePassthroughFB g_createPassthrough = nullptr;
PFN_xrCreatePassthroughLayerFB g_createPassthroughLayer = nullptr;
XrPassthroughFB g_passthrough = XR_NULL_HANDLE;
XrPassthroughLayerFB g_passthroughLayer = XR_NULL_HANDLE;
std::atomic<bool> g_passthroughAdded{false};   // the extension is in the instance (the layer added it, or the game asked for it)
std::atomic<int> g_passthroughState{0};        // 0 not tried, 1 ready, -1 could not be made

bool EnsurePassthrough(XrSession session) {
    if (g_passthroughState.load() != 0) return g_passthroughState.load() == 1;
    if (!g_passthroughAdded.load() || !g_nextGetInstanceProcAddr || g_instance == XR_NULL_HANDLE) { g_passthroughState.store(-1); return false; }
    PFN_xrVoidFunction create = nullptr, layer = nullptr;
    g_nextGetInstanceProcAddr(g_instance, "xrCreatePassthroughFB", &create);
    g_nextGetInstanceProcAddr(g_instance, "xrCreatePassthroughLayerFB", &layer);
    g_createPassthrough = reinterpret_cast<PFN_xrCreatePassthroughFB>(create);
    g_createPassthroughLayer = reinterpret_cast<PFN_xrCreatePassthroughLayerFB>(layer);
    if (!g_createPassthrough || !g_createPassthroughLayer) { LOGI("passthrough: the runtime has no function to make a passthrough layer"); g_passthroughState.store(-1); return false; }
    XrPassthroughCreateInfoFB passthroughInfo{XR_TYPE_PASSTHROUGH_CREATE_INFO_FB};
    passthroughInfo.flags = XR_PASSTHROUGH_IS_RUNNING_AT_CREATION_BIT_FB;
    XrResult result = g_createPassthrough(session, &passthroughInfo, &g_passthrough);
    if (XR_FAILED(result)) { LOGI("passthrough: xrCreatePassthroughFB -> %d", (int)result); g_passthroughState.store(-1); return false; }
    XrPassthroughLayerCreateInfoFB layerInfo{XR_TYPE_PASSTHROUGH_LAYER_CREATE_INFO_FB};
    layerInfo.passthrough = g_passthrough;
    layerInfo.flags = XR_PASSTHROUGH_IS_RUNNING_AT_CREATION_BIT_FB;
    layerInfo.purpose = XR_PASSTHROUGH_LAYER_PURPOSE_RECONSTRUCTION_FB;
    result = g_createPassthroughLayer(session, &layerInfo, &g_passthroughLayer);
    if (XR_FAILED(result)) { LOGI("passthrough: xrCreatePassthroughLayerFB -> %d", (int)result); g_passthroughState.store(-1); return false; }
    LOGI("passthrough: a passthrough layer is made for the game (it asks for the alpha blend mode)");
    g_passthroughState.store(1);
    return true;
}
PFN_xrWaitFrame g_waitFrame = nullptr;
PFN_xrBeginSession g_beginSession = nullptr;
PFN_xrCreateSwapchain g_createSwapchain = nullptr;
PFN_xrSuggestInteractionProfileBindings g_suggestBindings = nullptr;
PFN_xrApplyHapticFeedback g_applyHaptic = nullptr;
// How strongly the controllers vibrate, as a percentage of what the game asks for (GAMEPORT_XR_HAPTICS, the player's choice): 100 leaves every call as it is.
std::atomic<int> g_hapticPercent{100};
PFN_xrDestroySwapchain g_destroySwapchain = nullptr;
PFN_xrStringToPath g_stringToPath = nullptr;
PFN_xrCreateAction g_createAction = nullptr;
PFN_xrEndSession g_endSession = nullptr;
PFN_xrRequestExitSession g_requestExit = nullptr;
PFN_xrDestroySession g_destroySession = nullptr;
PFN_xrDestroyInstance g_destroyInstance = nullptr;
std::mutex g_actionNamesMutex;
std::unordered_map<uint64_t, std::string> g_actionNames;  // the game's own name for each action, so the log can say what a control is for
PFN_xrPathToString g_pathToString = nullptr;
PFN_xrGetCurrentInteractionProfile g_getCurrentProfile = nullptr;

PFN_xrAttachSessionActionSets g_attachActionSets = nullptr;
PFN_xrPollEvent g_pollEvent = nullptr;
PFN_xrGetReferenceSpaceBoundsRect g_getBounds = nullptr;
PFN_xrGetActionStateBoolean g_getActionBoolean = nullptr;
PFN_xrGetActionStateFloat g_getActionFloat = nullptr;
// For the button recorder (see RecorderOn): the functions it needs beyond the ones the layer already holds.
PFN_xrCreateActionSet g_createActionSet = nullptr;
PFN_xrGetActionStateVector2f g_getActionVector2 = nullptr;
PFN_xrSyncActions g_syncActions = nullptr;
PFN_xrGetInstanceProperties g_getInstanceProperties = nullptr;
PFN_xrGetSystemProperties g_getSystemProperties = nullptr;
PFN_xrCreateVulkanDeviceKHR g_createVulkanDevice = nullptr;
PFN_xrPerfSettingsSetPerformanceLevelEXT g_perfLevel = nullptr;
PFN_xrRequestDisplayRefreshRateFB g_refreshRequest = nullptr;
PFN_xrEnumerateDisplayRefreshRatesFB g_refreshEnumerate = nullptr;
// What the layer knows of the frame rate, for the file the app reads (see WriteRefreshReport): the rate GamePort asked for and the runtime's answer, the one the game asked for itself,
// and when the session began.
std::atomic<int> g_refreshAsked{0}, g_refreshResult{0}, g_refreshGameAsked{0}, g_refreshStage{0};
std::atomic<long long> g_sessionStartMs{0};
std::string g_refreshAccepted;  // the rates the runtime accepts, as "60,72,90" (guarded by g_mutex)
PFN_xrEnumerateViewConfigurationViews g_enumerateViews = nullptr;
typedef XrResult (XRAPI_PTR *PFN_xrEnumerateSwapchainFormats)(XrSession, uint32_t, uint32_t*, int64_t*);
PFN_xrEnumerateSwapchainFormats g_enumerateSwapchainFormats = nullptr;

struct Size { uint32_t width, height; };
std::unordered_map<XrSwapchain, Size> g_swapchainSize;  // what each swapchain really is (guarded by g_mutex)
std::atomic<int> g_endFrameFailures{0};
// Once the runtime is seen to refuse the game's layers: 0 = submit as they are, 1 = without the
// placeholder quads, 2 = without any quad (the projection layers only).
std::atomic<int> g_dropMode{0};
// What the compositor is given, counted for the check of the frames (see FrameCheck): frames ended, those without any layer, those the runtime said not to render, and where the head is
// in the space the game located its views in.
std::atomic<uint32_t> g_frameCount{0}, g_emptyFrames{0}, g_noRenderFrames{0};
// The size of image given to the game for one eye when the player chose one (0 when nothing was chosen): the first frame checked is compared with it (see FrameCheck).
std::atomic<uint32_t> g_givenWidth{0}, g_givenHeight{0};
// The largest image the runtime announced, kept when a choice above it is given: a swapchain it refuses at the chosen size is asked for again at this one.
std::atomic<uint32_t> g_runtimeMaxWidth{0}, g_runtimeMaxHeight{0};
// A Pico's runtime says nothing the game's log can use of how steadily the game runs: on a Pico the layer counts the frames itself, once a second, and says them in the form
// of Meta's line ("FPS=<frames shown>/<frames asked for>", which the hook reads); the frames asked for are those of the display period the runtime announced at the last wait.
std::atomic<bool> g_countRate{false};
std::atomic<int> g_displayRate{0};
std::atomic<uint32_t> g_rateFrames{0};
std::atomic<float> g_headX{0.0f}, g_headY{0.0f}, g_headZ{0.0f};
std::atomic<int> g_headValid{-1}, g_headFloor{-1};

std::mutex g_mutex;
std::unordered_map<XrSpace, bool> g_floorBased;  // reference space handle -> uses the floor as origin

bool g_seated = false;
float g_targetEyeMeters = 0.0f;
std::atomic<float> g_offset{0.0f};

// Calibration: our own floor and view spaces, sampled for the first frames of a session.
XrSpace g_ownStage = XR_NULL_HANDLE;
XrSpace g_ownView = XR_NULL_HANDLE;
bool g_calibrating = false;
int g_samples = 0;
double g_sum = 0.0;

bool IsFloorBased(XrReferenceSpaceType type) {
    return type == XR_REFERENCE_SPACE_TYPE_STAGE || type == XR_REFERENCE_SPACE_TYPE_LOCAL_FLOOR;
}

bool FloorBased(XrSpace space) {
    std::lock_guard<std::mutex> lock(g_mutex);
    auto it = g_floorBased.find(space);
    return it != g_floorBased.end() && it->second;
}

// A space that is not a reference space at all (a view, an action space) is not floor based.
void AddOffset(XrPosef& pose, float sign) { pose.position.y += sign * g_offset.load(); }

XrPosef IdentityPose() {
    XrPosef pose{};
    pose.orientation.w = 1.0f;
    return pose;
}

// --- intercepted functions -------------------------------------------------------------

std::string GamePortFolder();
bool RecorderOn();
// Whether a game that asks for a stage gets the play space the headset's recentering moves: 0 where the headset has no play area, 1 always, 2 never (GAMEPORT_XR_LOCAL_FLOOR).
std::atomic<int> g_recenterMode{0};
// The type of every reference space the game made (a swapped stage is told by its type, the local floor's), and the recentering poses to write after the runtime announced one.
std::unordered_map<XrSpace, int> g_spaceTypes;
std::atomic<int> g_poseLogsLeft{0};
std::atomic<long long> g_nextPoseLogMs{0};
// What was decided for a stage the game asks for: -1 not yet, 0 given as it is, 1 swapped for the local floor. Decided once, for the whole session: a game that made a space of each kind
// could not tell where its content stands after a recentering.
std::atomic<int> g_stageDecision{-1};

XrResult XRAPI_CALL Layer_xrCreateReferenceSpace(XrSession session, const XrReferenceSpaceCreateInfo* info, XrSpace* space) {
    // A stage is fixed to the play area, which the headset's recentering does not move: a game that places its content there stays where it was. The local floor
    // has the floor at the same height and follows the recentering. When the runtime has no local floor, the game gets the stage it asked for.
    // The player can ask for it for a game; and it is done by itself on a headset whose stage is only the fallback of a missing play area.
    if (info && space && info->referenceSpaceType == XR_REFERENCE_SPACE_TYPE_STAGE) {
        const int mode = g_recenterMode.load();
        const bool asked = mode == 1;
        bool fallback = false;
        // The decision of the first stage of the session stands for the others (see g_stageDecision).
        const int decided = g_stageDecision.load();
        if (mode == 0 && decided >= 0) fallback = decided == 1;
        else if (mode == 0 && g_getBounds) {
            XrExtent2Df bounds{};
            const XrResult read = g_getBounds(session, XR_REFERENCE_SPACE_TYPE_STAGE, &bounds);
            fallback = XR_SUCCEEDED(read) && gp::StageLooksLikeFallback(read == XR_SUCCESS, bounds.width, bounds.height);
            static std::atomic<int> measured{0};
            if (measured.fetch_add(1) < 2) LOGI("the stage of this headset: bounds %s, %.2f x %.2f m%s", read == XR_SUCCESS ? "given" : "unavailable", bounds.width, bounds.height, fallback ? ": no play area" : "");
            g_stageDecision.store(fallback ? 1 : 0);
            LOGI("every stage space of this session will be %s", fallback ? "a local floor, which follows the recentering" : "the stage the game asks for");
        }
        if (asked || fallback) {
            XrReferenceSpaceCreateInfo floor = *info;
            floor.referenceSpaceType = XR_REFERENCE_SPACE_TYPE_LOCAL_FLOOR;
            const XrResult swapped = g_createReferenceSpace(session, &floor, space);
            if (XR_FAILED(swapped)) LOGI("a local floor could not be given in place of the stage (%d): the game gets the stage it asked for", (int)swapped);
            if (XR_SUCCEEDED(swapped)) {
                {
                    std::lock_guard<std::mutex> lock(g_mutex);
                    g_floorBased[*space] = true;
                    g_spaceTypes[*space] = 3000;
                }
                static std::atomic<int> logged{0};
                if (logged.fetch_add(1) < 4) LOGI("the game asked for a stage space: given a local floor, which follows the recentering (%s)", asked ? "as the player asked" : "the headset has no play area");
                // GamePort is told the layer did it by itself, to say so on the game's page.
                if (!asked) {
                    FILE* mark = fopen((GamePortFolder() + "xr_stage_fallback.txt").c_str(), "w");
                    if (mark) {
                        fputs("1\n", mark);
                        fclose(mark);
                    }
                }
                return swapped;
            }
        }
    }
    XrResult result = g_createReferenceSpace(session, info, space);
    if (XR_SUCCEEDED(result) && info && space) {
        std::lock_guard<std::mutex> lock(g_mutex);
        g_floorBased[*space] = IsFloorBased(info->referenceSpaceType);
        g_spaceTypes[*space] = (int)info->referenceSpaceType;
        LOGI("reference space type %d created (floor based: %d), pose in it %.2f %.2f %.2f, turned %.2f %.2f %.2f %.2f", (int)info->referenceSpaceType, (int)IsFloorBased(info->referenceSpaceType),
             info->poseInReferenceSpace.position.x, info->poseInReferenceSpace.position.y, info->poseInReferenceSpace.position.z, info->poseInReferenceSpace.orientation.x,
             info->poseInReferenceSpace.orientation.y, info->poseInReferenceSpace.orientation.z, info->poseInReferenceSpace.orientation.w);
    }
    return result;
}

void ForgetPalmSpace(XrSpace space);

XrResult XRAPI_CALL Layer_xrDestroySpace(XrSpace space) {
    {
        std::lock_guard<std::mutex> lock(g_mutex);
        g_floorBased.erase(space);
        g_spaceTypes.erase(space);
    }
    g_usage.ForgetSpace((uint64_t)space);
    ForgetPalmSpace(space);
    return g_destroySpace(space);
}

// The spaces made from a game's palm pose action (see the palm pose section further down): while there are none, the two locate calls below do not look at them at all.
std::atomic<int> g_palmSpaceCount{0};
bool PalmFix(XrSpace space, XrSpace baseSpace, XrTime time, XrSpaceLocationFlags* flags, XrPosef* pose);

XrResult XRAPI_CALL Layer_xrLocateSpace(XrSpace space, XrSpace baseSpace, XrTime time, XrSpaceLocation* location) {
    XrResult result = g_locateSpace(space, baseSpace, time, location);
    if (g_palmSpaceCount.load(std::memory_order_relaxed) > 0 && XR_SUCCEEDED(result) && location) PalmFix(space, baseSpace, time, &location->locationFlags, &location->pose);
    // Whether the runtime gave a place to a space that follows a pose of the controllers, counted for the report (only for those spaces; the answer is not touched).
    if (XR_SUCCEEDED(result) && location) {
        g_usage.Located((uint64_t)space, (location->locationFlags & XR_SPACE_LOCATION_POSITION_VALID_BIT) != 0, (location->locationFlags & XR_SPACE_LOCATION_ORIENTATION_VALID_BIT) != 0,
                        NowMs());
    }
    if (g_offset.load() != 0.0f && XR_SUCCEEDED(result) && location && (location->locationFlags & XR_SPACE_LOCATION_POSITION_VALID_BIT)) {
        bool spaceFloor = FloorBased(space), baseFloor = FloorBased(baseSpace);
        if (baseFloor && !spaceFloor) AddOffset(location->pose, +1.0f);
        else if (spaceFloor && !baseFloor) AddOffset(location->pose, -1.0f);
    }
    return result;
}

XrResult XRAPI_CALL Layer_xrLocateSpaces(XrSession session, const XrSpacesLocateInfo* info, XrSpaceLocations* locations) {
    XrResult result = g_locateSpaces(session, info, locations);
    if (g_palmSpaceCount.load(std::memory_order_relaxed) > 0 && XR_SUCCEEDED(result) && info && locations && locations->locations && info->spaces) {
        for (uint32_t i = 0; i < locations->locationCount && i < info->spaceCount; i++) PalmFix(info->spaces[i], info->baseSpace, info->time, &locations->locations[i].locationFlags, &locations->locations[i].pose);
    }
    if (XR_SUCCEEDED(result) && info && locations && locations->locations && info->spaces) {
        const int64_t now = NowMs();
        for (uint32_t i = 0; i < locations->locationCount && i < info->spaceCount; i++) {
            const XrSpaceLocationFlags flags = locations->locations[i].locationFlags;
            g_usage.Located((uint64_t)info->spaces[i], (flags & XR_SPACE_LOCATION_POSITION_VALID_BIT) != 0, (flags & XR_SPACE_LOCATION_ORIENTATION_VALID_BIT) != 0, now);
        }
    }
    if (g_offset.load() != 0.0f && XR_SUCCEEDED(result) && info && locations && locations->locations && FloorBased(info->baseSpace)) {
        for (uint32_t i = 0; i < locations->locationCount && i < info->spaceCount; i++) {
            XrSpaceLocationData& data = locations->locations[i];
            if ((data.locationFlags & XR_SPACE_LOCATION_POSITION_VALID_BIT) && !FloorBased(info->spaces[i])) AddOffset(data.pose, +1.0f);
        }
    }
    return result;
}

XrResult XRAPI_CALL Layer_xrLocateViews(XrSession session, const XrViewLocateInfo* info, XrViewState* state, uint32_t capacity, uint32_t* countOut, XrView* views) {
    XrResult result = g_locateViews(session, info, state, capacity, countOut, views);
    if (g_offset.load() != 0.0f && XR_SUCCEEDED(result) && info && views && countOut && FloorBased(info->space)) {
        for (uint32_t i = 0; i < *countOut; i++) AddOffset(views[i].pose, +1.0f);
    }
    // Only a location in a floor based space is kept: in the view space the eyes are a few centimetres from the origin, whatever the head does.
    if (XR_SUCCEEDED(result) && info && state && views && countOut && *countOut > 0 && FloorBased(info->space)) {
        g_headX.store(views[0].pose.position.x);
        g_headY.store(views[0].pose.position.y);
        g_headZ.store(views[0].pose.position.z);
        g_headValid.store((state->viewStateFlags & XR_VIEW_STATE_POSITION_VALID_BIT) ? 1 : 0);
        g_headFloor.store(1);
    }
    return result;
}

// A game that was told a wrong swapchain size may submit an empty image rectangle; the swapchain's
// real size is the only sensible one.
bool FixRect(XrSwapchain swapchain, XrSwapchainSubImage& sub) {
    if (sub.imageRect.extent.width > 0 && sub.imageRect.extent.height > 0) return false;
    std::lock_guard<std::mutex> lock(g_mutex);
    auto it = g_swapchainSize.find(swapchain);
    if (it == g_swapchainSize.end()) return false;
    sub.imageRect.offset = {0, 0};
    sub.imageRect.extent = {(int32_t)it->second.width, (int32_t)it->second.height};
    return true;
}

// The structures chained to another (depth, color scale and bias...), by number, with their values where they matter: a color scale of zero shows nothing, whatever the game draws.
std::string ChainTypes(const void* next) {
    std::string out;
    int count = 0;
    for (const XrBaseInStructure* link = reinterpret_cast<const XrBaseInStructure*>(next); link && count < 8; link = link->next, count++) {
        char detail[160] = "";
        if (link->type == XR_TYPE_COMPOSITION_LAYER_COLOR_SCALE_BIAS_KHR) {
            const auto* color = reinterpret_cast<const XrCompositionLayerColorScaleBiasKHR*>(link);
            snprintf(detail, sizeof(detail), " (color scale %.2f %.2f %.2f %.2f, bias %.2f %.2f %.2f %.2f)", color->colorScale.r, color->colorScale.g, color->colorScale.b, color->colorScale.a,
                     color->colorBias.r, color->colorBias.g, color->colorBias.b, color->colorBias.a);
        } else if (link->type == XR_TYPE_COMPOSITION_LAYER_DEPTH_TEST_FB) {
            const auto* test = reinterpret_cast<const XrCompositionLayerDepthTestFB*>(link);
            snprintf(detail, sizeof(detail), " (depth test: mask %u, compare %d)", (unsigned)test->depthMask, (int)test->compareOp);
        } else if (link->type == XR_TYPE_COMPOSITION_LAYER_DEPTH_INFO_KHR) {
            const auto* depth = reinterpret_cast<const XrCompositionLayerDepthInfoKHR*>(link);
            snprintf(detail, sizeof(detail), " (depth range %.2f to %.2f, near %.2f, far %.2f)", depth->minDepth, depth->maxDepth, depth->nearZ, depth->farZ);
        }
        out += " " + std::to_string((int)link->type) + detail;
    }
    return out.empty() ? " none" : out;
}

// What the game gives the compositor, said every two seconds for the first forty seconds of a session and then every half minute: how many frames, how many ended without a layer
// or were told not to render, the layers of the last one, and where the head is. It tells a black screen from a game that draws nothing apart from one the headset does not show.
void FrameCheck(const XrFrameEndInfo* info) {
    using Clock = std::chrono::steady_clock;
    static const Clock::time_point began = Clock::now();
    static std::atomic<int64_t> lastSaid{-1000000};
    g_frameCount.fetch_add(1);
    if (!info || info->layerCount == 0) g_emptyFrames.fetch_add(1);
    const int64_t now = std::chrono::duration_cast<std::chrono::milliseconds>(Clock::now() - began).count();
    if (g_countRate.load()) {
        static std::atomic<int64_t> rateSince{-1};
        g_rateFrames.fetch_add(1);
        int64_t since = rateSince.load();
        if (since < 0) rateSince.compare_exchange_strong(since, now);
        else if (now - since >= 1000 && rateSince.compare_exchange_strong(since, now)) {
            const uint32_t frames = g_rateFrames.exchange(0);
            const int shown = (int)((frames * 1000.0) / (double)(now - since) + 0.5);
            const int asked = g_displayRate.load();
            if (asked > 0) LOGI("FPS=%d/%d", shown, asked);
        }
    }
    int64_t last = lastSaid.load();
    if (now - last < (now < 40000 ? 2000 : 30000) || !lastSaid.compare_exchange_strong(last, now)) return;
    std::string layers;
    for (uint32_t i = 0; info && info->layers && i < info->layerCount && i < 8; i++) {
        const XrCompositionLayerBaseHeader* header = info->layers[i];
        char piece[112];
        if (!header) {
            snprintf(piece, sizeof(piece), " null");
        } else if (header->type == XR_TYPE_COMPOSITION_LAYER_PROJECTION) {
            const auto* projection = reinterpret_cast<const XrCompositionLayerProjection*>(header);
            snprintf(piece, sizeof(piece), " projection(%u views, flags 0x%llx, floor space %d)", projection->viewCount, (unsigned long long)header->layerFlags, (int)FloorBased(header->space));
            LOGI("frame check, projection layer: structures chained to it:%s; frame time %lld ns", ChainTypes(header->next).c_str(), info ? (long long)info->displayTime : -1LL);
            // The image the game draws, against the size the player chose: said once, at the first projection layer checked, as a fact the app can show.
            static std::atomic<bool> compared{false};
            const gp::ImageSize given{g_givenWidth.load(), g_givenHeight.load()};
            if (projection->views && projection->viewCount > 0 && given.width > 0 && !compared.exchange(true)) {
                const XrExtent2Di extent = projection->views[0].subImage.imageRect.extent;
                const gp::ImageSize drawn{(uint32_t)std::max(0, extent.width), (uint32_t)std::max(0, extent.height)};
                if (gp::DrawsOtherSize(drawn, given)) LOGI("game draws %ux%u instead of the chosen %ux%u", drawn.width, drawn.height, given.width, given.height);
                else LOGI("game draws %ux%u, the chosen %ux%u", drawn.width, drawn.height, given.width, given.height);
            }
            for (uint32_t viewIndex = 0; projection->views && viewIndex < projection->viewCount && viewIndex < 2; viewIndex++) {
                const XrCompositionLayerProjectionView& v = projection->views[viewIndex];
                LOGI("frame check, view %u: at %.2f %.2f %.2f, turned %.2f %.2f %.2f %.2f, field of view %.2f %.2f %.2f %.2f, image %dx%d at %d,%d (array index %u), structures chained to it:%s",
                     viewIndex, v.pose.position.x, v.pose.position.y, v.pose.position.z, v.pose.orientation.x, v.pose.orientation.y, v.pose.orientation.z, v.pose.orientation.w,
                     v.fov.angleLeft, v.fov.angleRight, v.fov.angleUp, v.fov.angleDown, v.subImage.imageRect.extent.width, v.subImage.imageRect.extent.height,
                     v.subImage.imageRect.offset.x, v.subImage.imageRect.offset.y, v.subImage.imageArrayIndex, ChainTypes(v.next).c_str());
            }
        } else if (header->type == XR_TYPE_COMPOSITION_LAYER_QUAD) {
            snprintf(piece, sizeof(piece), " quad(flags 0x%llx)", (unsigned long long)header->layerFlags);
        } else {
            snprintf(piece, sizeof(piece), " type %d", (int)header->type);
        }
        layers += piece;
    }
    LOGI("frame check at %.0f s: %u frames, %u without a layer, %u told not to render; the last has %u layer(s):%s; blend mode %d; head in the floor space at %.2f %.2f %.2f (position %s)",
         now / 1000.0, g_frameCount.load(), g_emptyFrames.load(), g_noRenderFrames.load(), info ? info->layerCount : 0, layers.c_str(), info ? (int)info->environmentBlendMode : -1,
         g_headX.load(), g_headY.load(), g_headZ.load(), g_headValid.load() < 0 ? "not located yet" : g_headValid.load() ? "valid" : "not valid");
}

void LogEndFrameFailure(XrResult result, const XrFrameEndInfo* info) {
    if (g_endFrameFailures.fetch_add(1) >= 12) return;
    LOGI("xrEndFrame -> %d with %u layer(s), blend mode %d", (int)result, info->layerCount, (int)info->environmentBlendMode);
    for (uint32_t i = 0; i < info->layerCount; i++) {
        const XrCompositionLayerBaseHeader* header = info->layers[i];
        if (!header) { LOGI("  layer %u: null", i); continue; }
        if (header->type == XR_TYPE_COMPOSITION_LAYER_PROJECTION) {
            const auto* projection = reinterpret_cast<const XrCompositionLayerProjection*>(header);
            LOGI("  layer %u: projection, %u views, flags 0x%llx", i, projection->viewCount, (unsigned long long)header->layerFlags);
            for (uint32_t v = 0; v < projection->viewCount; v++) {
                const XrCompositionLayerProjectionView& view = projection->views[v];
                LOGI("    view %u: rect %d,%d %dx%d array %u fov %.2f/%.2f/%.2f/%.2f", v, view.subImage.imageRect.offset.x, view.subImage.imageRect.offset.y,
                     view.subImage.imageRect.extent.width, view.subImage.imageRect.extent.height, view.subImage.imageArrayIndex,
                     view.fov.angleLeft, view.fov.angleRight, view.fov.angleUp, view.fov.angleDown);
            }
        } else if (header->type == XR_TYPE_COMPOSITION_LAYER_QUAD) {
            const auto* quad = reinterpret_cast<const XrCompositionLayerQuad*>(header);
            Size known{0, 0};
            {
                std::lock_guard<std::mutex> lock(g_mutex);
                auto it = g_swapchainSize.find(quad->subImage.swapchain);
                if (it != g_swapchainSize.end()) known = it->second;
            }
            LOGI("  layer %u: quad, rect %dx%d size %.2fx%.2f flags 0x%llx, swapchain %ux%u, visibility %d", i, quad->subImage.imageRect.extent.width,
                 quad->subImage.imageRect.extent.height, quad->size.width, quad->size.height, (unsigned long long)header->layerFlags,
                 known.width, known.height, (int)quad->eyeVisibility);
        } else {
            LOGI("  layer %u: type %d", i, (int)header->type);
        }
    }
}

// Some engines submit quads backed by a 4x4 placeholder swapchain; a Quest runtime can refuse them.
bool IsTinyQuad(const XrCompositionLayerBaseHeader* header) {
    if (!header || header->type != XR_TYPE_COMPOSITION_LAYER_QUAD) return false;
    const auto* quad = reinterpret_cast<const XrCompositionLayerQuad*>(header);
    std::lock_guard<std::mutex> lock(g_mutex);
    auto it = g_swapchainSize.find(quad->subImage.swapchain);
    if (it != g_swapchainSize.end()) return it->second.width <= 16 && it->second.height <= 16;
    // A swapchain the layer never saw created: judge by the rectangle the game submits.
    return quad->subImage.imageRect.extent.width <= 16 && quad->subImage.imageRect.extent.height <= 16;
}

bool Droppable(int mode, const XrCompositionLayerBaseHeader* header) {
    if (!header) return false;
    if (mode == 1) return IsTinyQuad(header);
    if (mode == 2) return header->type == XR_TYPE_COMPOSITION_LAYER_QUAD;
    return false;
}

std::vector<const XrCompositionLayerBaseHeader*> Without(int mode, const std::vector<const XrCompositionLayerBaseHeader*>& all) {
    std::vector<const XrCompositionLayerBaseHeader*> kept;
    for (const auto* layer : all) if (!Droppable(mode, layer)) kept.push_back(layer);
    return kept;
}

// Test files of the game's folder (see GamePortFolder), read when the layer needs them: the first line of the file, empty when there is none.
std::string TestFileText(const char* file) {
    std::string text;
    FILE* in = fopen((GamePortFolder() + file).c_str(), "r");
    if (!in) return text;
    int c;
    while ((c = fgetc(in)) != EOF && c != '\n' && c != '\r' && text.size() < 400) text += (char)c;
    fclose(in);
    return text;
}

// What the player chose for the device's graphics in this game (the hook sets the environment from GamePort's settings), or, for a test, a file of the game's folder: the image size as
// a scale (1.0 leaves it), the frame rate in hertz (empty leaves it), and the levels of the processor and the graphics chip ("cpu=50 gpu=50", empty leaves them to the system).
// The side of the image GamePort asks for, in pixels (0 leaves the size to the game); the hook sets it from the player's choice, a share of the screen's resolution.
int ChosenResolutionSide() {
    const char* chosen = getenv("GAMEPORT_XR_RESOLUTION");
    const int side = chosen ? atoi(chosen) : 0;
    return side >= 256 && side <= 4416 ? side : 0;
}

int ChosenResolutionHeight() {
    const char* chosen = getenv("GAMEPORT_XR_RESOLUTION_HEIGHT");
    const int side = chosen ? atoi(chosen) : 0;
    return side >= 64 && side <= 4416 ? side : 0;
}

double ChosenResolutionScale() {
    const std::string text = TestFileText("xr_resolution_scale.txt");
    return text.empty() ? 1.0 : atof(text.c_str());
}

// The player turned off the use of Valve's plugin for the Steam Frame: the game was offered the d-pad extension all the same (it is declared in the layer's manifest, which cannot change
// without patching the game again), so the d-pad bindings are taken out of what the game suggests. This is close to what a game that was not offered it would have done, not the same: the
// engine still believes the extension is enabled. The hook sets the
// environment from GamePort's settings; for a test, the file xr_frame_dpad.txt of the game's folder holds "off".
bool FrameDpadOff() {
    const char* chosen = getenv("GAMEPORT_XR_FRAME_DPAD");
    if (chosen) return strcmp(chosen, "0") == 0;
    return TestFileText("xr_frame_dpad.txt") == "off";
}

std::string ChosenRefreshRate() {
    const char* chosen = getenv("GAMEPORT_XR_REFRESH");
    const int rate = chosen ? atoi(chosen) : 0;
    return rate > 0 ? std::to_string(rate) : TestFileText("xr_refresh_rate.txt");
}

std::string ChosenLevels() {
    const char* cpu = getenv("GAMEPORT_XR_CPU_LEVEL");
    const char* gpu = getenv("GAMEPORT_XR_GPU_LEVEL");
    const int cpuLevel = cpu ? atoi(cpu) : -1, gpuLevel = gpu ? atoi(gpu) : -1;
    if (cpuLevel >= 0 || gpuLevel >= 0) {
        std::string text;
        if (cpuLevel >= 0) text += "cpu=" + std::to_string(cpuLevel) + " ";
        if (gpuLevel >= 0) text += "gpu=" + std::to_string(gpuLevel);
        return text;
    }
    return TestFileText("xr_perf_levels.txt");
}

// What the headset offers for showing the real world behind the game (1 opaque, 2 additive, 3 alpha blend): a game that wants its passthrough asks for the alpha blend one.
XrResult XRAPI_CALL Layer_xrEnumerateEnvironmentBlendModes(XrInstance instance, XrSystemId systemId, XrViewConfigurationType type, uint32_t capacity, uint32_t* countOut, XrEnvironmentBlendMode* modes) {
    // Test file xr_blend_opaque_only.txt: the game is told the headset has the opaque mode only.
    if (countOut && !TestFileText("xr_blend_opaque_only.txt").empty()) {
        static std::atomic<bool> told{false};
        if (!told.exchange(true)) LOGI("the environment blend modes are cut to the opaque one (test file)");
        *countOut = 1;
        if (capacity == 0) return XR_SUCCESS;
        if (modes) modes[0] = XR_ENVIRONMENT_BLEND_MODE_OPAQUE;
        return XR_SUCCESS;
    }
    if (!countOut || !g_offerAlphaBlend.load()) {
        const XrResult result = g_enumerateBlendModes(instance, systemId, type, capacity, countOut, modes);
        if (XR_SUCCEEDED(result) && countOut && modes && capacity > 0) {
            std::string list;
            for (uint32_t i = 0; i < *countOut && i < capacity; i++) list += " " + std::to_string((int)modes[i]);
            LOGI("the runtime offers the environment blend modes:%s (1 opaque, 2 additive, 3 alpha blend)", list.c_str());
        }
        return result;
    }
    // The whole list, to know what the runtime offers and to add to it.
    uint32_t count = 0;
    XrResult result = g_enumerateBlendModes(instance, systemId, type, 0, &count, nullptr);
    if (XR_FAILED(result)) return result;
    std::vector<XrEnvironmentBlendMode> list(count);
    result = g_enumerateBlendModes(instance, systemId, type, count, &count, list.data());
    if (XR_FAILED(result)) return result;
    list.resize(count);
    bool offered = false;
    for (auto mode : list) if (mode == XR_ENVIRONMENT_BLEND_MODE_ALPHA_BLEND) offered = true;
    std::string text;
    for (auto mode : list) text += " " + std::to_string((int)mode);
    if (!offered && type == XR_VIEW_CONFIGURATION_TYPE_PRIMARY_STEREO) {
        list.push_back(XR_ENVIRONMENT_BLEND_MODE_ALPHA_BLEND);
        g_alphaOffered.store(true);
        if (capacity > 0) LOGI("the runtime offers the environment blend modes:%s; the alpha blend mode is added for the game (passthrough chosen)", text.c_str());
    } else if (capacity > 0) {
        LOGI("the runtime offers the environment blend modes:%s (1 opaque, 2 additive, 3 alpha blend)", text.c_str());
    }
    *countOut = (uint32_t)list.size();
    if (capacity == 0) return XR_SUCCESS;
    if (capacity < list.size()) return XR_ERROR_SIZE_INSUFFICIENT;
    for (size_t i = 0; i < list.size(); i++) modes[i] = list[i];
    return XR_SUCCESS;
}

// GamePort's own sharpening of the centre of the view (fsr_pass.h), on a Pico: what the player chose rides in bits 8 to 14 of GAMEPORT_XR_FILTER, as a percentage of the strength (0 is off), and in bits 16 to 22 the part of the view it covers (0 leaves half).
// The test file xr_layer_fsr.txt takes precedence and is read again twice a second: a strength from 0 to 100 (or "off"), and optionally "region=60", the side of the sharpened part as a
// percentage of the view's (50 without it).
gp::FsrPass g_fsr;
// What the last frame's projection layers showed of each swapchain, as the areas to sharpen (under g_mutex).
std::map<XrSwapchain, std::vector<gp::FsrPass::Area>> g_shownAreas;
std::atomic<int> g_fsrRegion{50};

std::atomic<bool> g_fsrForced{false};  // the player keeps the sharpening whatever it costs; read with the strength

float FsrStrength() {
    static std::atomic<int64_t> readAt{-100000};
    static std::atomic<int> cached{0};
    const int64_t now = NowMs();
    if (now - readAt.load() < 500) return cached.load() / 100.0f;
    readAt.store(now);
    int percent = 0, region = 50;
    const std::string text = TestFileText("xr_layer_fsr.txt");
    // Whether the player keeps the sharpening whatever it costs the game: bit 15 of GAMEPORT_XR_FILTER, or "force" in the test file.
    const char* choice = getenv("GAMEPORT_XR_FILTER");
    g_fsrForced.store(!text.empty() ? text.find("force") != std::string::npos : choice && (strtoul(choice, nullptr, 0) & 0x8000) != 0);
    if (!text.empty()) {
        percent = atoi(text.c_str());
        const size_t at = text.find("region=");
        if (at != std::string::npos) region = atoi(text.c_str() + at + 7);
        const size_t step = text.find("stage=");
        g_fsr.stage.store(step != std::string::npos ? atoi(text.c_str() + step + 6) : gp::FsrPass::kAll);
    } else if (const char* chosen = getenv("GAMEPORT_XR_FILTER")) {
        g_fsr.stage.store(gp::FsrPass::kAll);
        percent = (int)((strtoul(chosen, nullptr, 0) >> 8) & 0x7F);
        const int area = (int)((strtoul(chosen, nullptr, 0) >> 16) & 0x7F);
        if (area > 0) region = area;
    }
    percent = percent < 0 ? 0 : (percent > 100 ? 100 : percent);
    region = region < 10 ? 10 : (region > 100 ? 100 : region);
    const bool regionChanged = region != g_fsrRegion.exchange(region);
    if (percent != cached.exchange(percent) || regionChanged) LOGI("sharpening of the centre: strength %d%%, side %d%% of the view (%s)", percent, region, text.empty() ? "chosen in GamePort" : "test file");
    return percent / 100.0f;
}

// How much the pass is asked to do: its strength times the part of the view it covers.
int FsrLoad() { return (int)(FsrStrength() * 100.0f + 0.5f) * g_fsrRegion.load(); }

// Keeps, for each swapchain a projection layer shows, the centre of each view in it: where the view looks straight ahead, from its field of view.
void NoteShownAreas(const XrFrameEndInfo* endInfo) {
    std::lock_guard<std::mutex> lock(g_mutex);
    g_shownAreas.clear();
    const float side = g_fsrRegion.load() / 100.0f;
    for (uint32_t i = 0; i < endInfo->layerCount; i++) {
        const XrCompositionLayerBaseHeader* header = endInfo->layers[i];
        if (!header || header->type != XR_TYPE_COMPOSITION_LAYER_PROJECTION) continue;
        const auto* projection = reinterpret_cast<const XrCompositionLayerProjection*>(header);
        for (uint32_t v = 0; v < projection->viewCount; v++) {
            const XrCompositionLayerProjectionView& view = projection->views[v];
            const XrRect2Di& rect = view.subImage.imageRect;
            const float left = tanf(view.fov.angleLeft), right = tanf(view.fov.angleRight), up = tanf(view.fov.angleUp), down = tanf(view.fov.angleDown);
            if (rect.extent.width <= 0 || rect.extent.height <= 0 || right - left == 0.0f || up - down == 0.0f) continue;
            gp::FsrPass::Area area{};
            area.layer = view.subImage.imageArrayIndex;
            area.centreX = rect.offset.x + rect.extent.width * (-left) / (right - left);
            area.centreY = rect.offset.y + rect.extent.height * up / (up - down);
            area.halfX = rect.extent.width * side / 2.0f;
            area.halfY = rect.extent.height * side / 2.0f;
            // The rectangle around the ellipse, held within the view's own part of the image.
            const int32_t x0 = std::max<int32_t>(rect.offset.x, (int32_t)floorf(area.centreX - area.halfX));
            const int32_t y0 = std::max<int32_t>(rect.offset.y, (int32_t)floorf(area.centreY - area.halfY));
            const int32_t x1 = std::min<int32_t>(rect.offset.x + rect.extent.width, (int32_t)ceilf(area.centreX + area.halfX));
            const int32_t y1 = std::min<int32_t>(rect.offset.y + rect.extent.height, (int32_t)ceilf(area.centreY + area.halfY));
            if (x1 <= x0 || y1 <= y0) continue;
            area.x = x0;
            area.y = y0;
            area.width = (uint32_t)(x1 - x0);
            area.height = (uint32_t)(y1 - y0);
            g_shownAreas[view.subImage.swapchain].push_back(area);
        }
    }
}

// What the pass does to the game's frame rate is watched (sharpen_guard.h): it moves to another moment of the frame, or stops, by itself. The verdict is kept in sharpen_verdict.txt of the
// game's folder ("<version> <load> <mode>", the load being the strength times the area it was found against), where the hook reads it to tell GamePort. kGuardVersion changes when the pass does, and old verdicts are then tried again.
constexpr int kGuardVersion = 5;
int g_verdictLoad = 0;                   // under g_guardMutex: what the pass was asked to do when the verdict was reached
gp::SharpenGuard g_guard;                 // under g_guardMutex
std::mutex g_guardMutex;
std::atomic<float> g_passMs{0.0f};        // time spent in the pass since the last frame
std::vector<XrSwapchain> g_pendingReleases;  // under g_mutex: images whose release waits for the end of the frame
std::mutex g_releaseMutex;                   // held from taking a held release out of the list until the runtime has it

int FsrLoad();

void KeepVerdict(int mode) {
    g_verdictLoad = FsrLoad();
    const std::string path = GamePortFolder() + "sharpen_verdict.txt";
    if (FILE* out = fopen(path.c_str(), "w")) {
        fprintf(out, "%d %d %d\n", kGuardVersion, g_verdictLoad, mode);
        fclose(out);
    }
}

void RestoreVerdict() {
    std::lock_guard<std::mutex> lock(g_guardMutex);
    g_guard = gp::SharpenGuard();
    int version = 0, load = 0, mode = 0;
    const std::string text = TestFileText("sharpen_verdict.txt");
    g_verdictLoad = 0;
    if (sscanf(text.c_str(), "%d %d %d", &version, &load, &mode) == 3 && version == kGuardVersion) {
        g_verdictLoad = load;
        g_guard.Restore(mode);
        LOGI("sharpening: what an earlier run found against the pass is taken: from mode %d (0 at release, 1 at the end of the frame, 2 off)", mode);
    } else if (!text.empty()) {
        remove((GamePortFolder() + "sharpen_verdict.txt").c_str());  // of an earlier pass: tried again
    }
}

PFN_xrReleaseSwapchainImage g_releaseSwapchainImage = nullptr;

// Sharpens one released image; the time it took is counted for the frame.
void SharpenNow(XrSwapchain swapchain, float strength) {
    std::vector<gp::FsrPass::Area> areas;
    {
        std::lock_guard<std::mutex> lock(g_mutex);
        const auto shown = g_shownAreas.find(swapchain);
        if (shown != g_shownAreas.end()) areas = shown->second;
    }
    const auto begun = std::chrono::steady_clock::now();
    // Called whatever the strength: the pass follows which image each release gives back.
    g_fsr.Sharpen(swapchain, strength, areas);
    const float ms = std::chrono::duration<float, std::milli>(std::chrono::steady_clock::now() - begun).count();
    g_passMs.store(g_passMs.load() + ms);
}

// The releases held back for the end of the frame, given to the runtime now. [only]: that swapchain alone, or every one. [sharpen]: false where nothing may be submitted on the
// game's queue (only the begin, end, acquire and release of a frame are the game's own times for it).
void FlushPendingReleases(XrSwapchain only, bool sharpen) {
    std::lock_guard<std::mutex> order(g_releaseMutex);
    std::vector<XrSwapchain> due;
    {
        std::lock_guard<std::mutex> lock(g_mutex);
        for (auto it = g_pendingReleases.begin(); it != g_pendingReleases.end();) {
            if (only == XR_NULL_HANDLE || *it == only) { due.push_back(*it); it = g_pendingReleases.erase(it); } else ++it;
        }
    }
    for (XrSwapchain swapchain : due) {
        bool apply;
        { std::lock_guard<std::mutex> lock(g_guardMutex); apply = sharpen && (g_fsrForced.load() || g_guard.Apply()); }
        SharpenNow(swapchain, apply ? FsrStrength() : 0.0f);
        const XrResult result = g_releaseSwapchainImage(swapchain, nullptr);
        if (XR_FAILED(result)) LOGI("sharpening: the release held back for the end of the frame was refused (%d)", (int)result);
    }
}

// What GamePort is told, through a file the hook reads, when the sharpening cannot be done at all in this game on this device.
void SayUnavailable(bool unavailable) {
    const std::string path = GamePortFolder() + "sharpen_unavailable.txt";
    if (!unavailable) { remove(path.c_str()); return; }
    if (FILE* out = fopen(path.c_str(), "w")) { fputs("1\n", out); fclose(out); }
}

// One frame of the game, for the guard.
void WatchFrame(const XrFrameEndInfo* endInfo) {
    static std::atomic<int64_t> lastAt{0};
    const int64_t now = std::chrono::duration_cast<std::chrono::microseconds>(std::chrono::steady_clock::now().time_since_epoch()).count();
    const int64_t before = lastAt.exchange(now);
    const float passMs = g_passMs.exchange(0.0f);
    bool shows = false;
    for (uint32_t i = 0; endInfo && i < endInfo->layerCount; i++) {
        if (endInfo->layers[i] && endInfo->layers[i]->type == XR_TYPE_COMPOSITION_LAYER_PROJECTION) shows = true;
    }
    // Whether the pass can work on anything this frame shows: the guard only judges a pass that runs.
    bool canSharpen = false;
    {
        std::vector<XrSwapchain> shown;
        {
            std::lock_guard<std::mutex> lock(g_mutex);
            for (const auto& entry : g_shownAreas) shown.push_back(entry.first);
        }
        for (XrSwapchain swapchain : shown) canSharpen = canSharpen || g_fsr.CanSharpen(swapchain);
    }
    const bool asked = FsrStrength() > 0.0f;
    std::lock_guard<std::mutex> lock(g_guardMutex);
    if (!asked) {
        // Turned off by the player: what was found against the pass is forgotten, and turning it on again tries anew.
        static bool forgotten = false;
        if (!forgotten || g_guard.mode() != gp::SharpenGuard::kAtRelease) {
            forgotten = true;
            g_guard = gp::SharpenGuard();
            remove((GamePortFolder() + "sharpen_verdict.txt").c_str());
        } else {
            g_guard.Rest();
        }
        return;
    }
    // Asked to do less than what was found against it (a lower strength, a smaller area): that no longer says anything, and it is tried again.
    if (g_verdictLoad > 0 && FsrLoad() < g_verdictLoad) {
        g_verdictLoad = 0;
        g_guard = gp::SharpenGuard();
        remove((GamePortFolder() + "sharpen_verdict.txt").c_str());
    }
    if (g_fsrForced.load()) { g_guard.Rest(); return; }
    if (!shows || before == 0) return;
    static int without = 0;
    static int said = -1;
    if (canSharpen) {
        without = 0;
        if (said != 0) { said = 0; SayUnavailable(false); }
    } else {
        // Many frames shown and none the pass can work on (a format, a multisampled image): GamePort says so on the game's page.
        if (++without == 600 && said != 1) { said = 1; SayUnavailable(true); }
        return;
    }
    const gp::SharpenGuard::Event event = g_guard.Frame((now - before) / 1000.0f, passMs);
    if (event == gp::SharpenGuard::kNothing) return;
    LOGI("sharpening guard: %s (frame %.1f ms, without the pass %.1f ms, in the pass %.2f ms), mode now %d",
         event == gp::SharpenGuard::kPassed ? "the game keeps its rate" : event == gp::SharpenGuard::kSlow ? "slow, looking without the pass" : event == gp::SharpenGuard::kStrike ? "recovered without the pass, tried again" :
         event == gp::SharpenGuard::kConfirmed ? "the pass slowed the game, moved on" : "slow without the pass too, the scene", g_guard.lastInterval(), g_guard.base(), g_guard.lastPass(), (int)g_guard.mode());
    // Kept only when something was found against the pass: a run that went well says nothing for the next one.
    if (event == gp::SharpenGuard::kConfirmed) KeepVerdict((int)g_guard.mode());
}

// The compositor's own filter (sharpening or super sampling): done by the device's compositor on the final image, at next to no cost to the game. On a Quest, "normal" sharpening (0x4) is the
// contrast adaptive sharpening that Quest Games Optimizer calls FidelityFX CAS, and "quality" (0x8) is Meta's super resolution. Quest's and Pico's compositors keep one filter only when
// several are asked for (super sampling first), so GamePort asks for one. The test file xr_layer_filter.txt of the game's folder holds the flags of XR_FB_composition_layer_settings, as a number
// (0x8 or 8) or words joined by "+": "normal-sharpen" 0x4, "quality-sharpen" 0x8, "normal-supersample" 0x1, "quality-supersample" 0x2, "0" or "off" for none. It is read again twice a second,
// so it can be changed while the game runs to compare. The extension is added to the instance whenever the runtime offers it and the game did not ask for it, and the flags are chained to each
// projection layer (settings of the game at the head of the chain give way to them).
std::atomic<bool> g_layerSettingsEnabled{false};

// What the player chose for this game (GAMEPORT_XR_FILTER, set by the hook from GamePort's settings): the same flags, as a number. The test file, when it exists, takes precedence.
uint32_t ChosenFilterFlags() {
    const char* chosen = getenv("GAMEPORT_XR_FILTER");
    return chosen ? (uint32_t)strtoul(chosen, nullptr, 0) & 0xF : 0;
}

uint32_t LayerFilterFlags() {
    static std::atomic<int64_t> readAt{-100000};
    static std::atomic<uint32_t> cached{0};
    const int64_t now = NowMs();
    if (now - readAt.load() < 500) return cached.load();
    readAt.store(now);
    const std::string text = TestFileText("xr_layer_filter.txt");
    uint32_t flags = text.empty() ? ChosenFilterFlags() : 0;
    if (!text.empty() && text != "off") {
        std::string word;
        for (char ch : text + "+") {
            if (ch == '+' || ch == ' ' || ch == ',') {
                if (word == "normal-sharpen") flags |= 0x4;
                else if (word == "quality-sharpen") flags |= 0x8;
                else if (word == "normal-supersample") flags |= 0x1;
                else if (word == "quality-supersample") flags |= 0x2;
                else if (!word.empty() && (isdigit((unsigned char)word[0]))) flags |= (uint32_t)strtoul(word.c_str(), nullptr, 0);
                word.clear();
            } else {
                word += (char)tolower((unsigned char)ch);
            }
        }
    }
    if (flags != cached.exchange(flags)) LOGI("composition layer filter: flags 0x%x (%s)", (unsigned)flags, text.empty() ? "chosen in GamePort" : "test file");
    return flags;
}

// A game that uses Application SpaceWarp hands over half of the frames the screen asks for and lets the system make the ones between, so the frames it hands over say less than the rate it
// shows. The layer says it once when it sees it: in a projection layer a view that chains the structure of the extension XR_FB_space_warp (its type is 1000171000, kept as a number because
// the headers of the layer do not hold the extension), the surest sign the game really uses it; the hook reads the line and the run says it with its figures.
constexpr int kSpaceWarpInfoType = 1000171000;
std::atomic<bool> g_spaceWarpSaid{false};
// The player turned frame generation off (GAMEPORT_XR_NO_SYNTHESIS): the motion and depth a view carries are taken off for the runtime's call, then put back.
struct WithoutSynthesis {
    std::vector<std::pair<const void**, const void*>> taken;
    explicit WithoutSynthesis(const XrFrameEndInfo* endInfo) {
        const char* off = std::getenv("GAMEPORT_XR_NO_SYNTHESIS");
        if (!off || off[0] != '1' || !endInfo || !endInfo->layers) return;
        for (uint32_t i = 0; i < endInfo->layerCount; i++) {
            const auto* layer = endInfo->layers[i];
            if (!layer || layer->type != XR_TYPE_COMPOSITION_LAYER_PROJECTION) continue;
            const auto* projection = reinterpret_cast<const XrCompositionLayerProjection*>(layer);
            for (uint32_t v = 0; v < projection->viewCount; v++) {
                const void** link = const_cast<const void**>(&projection->views[v].next);
                while (*link) {
                    const auto* next = static_cast<const XrBaseInStructure*>(*link);
                    if ((int)next->type == kSpaceWarpInfoType || (int)next->type == 1000211000) {
                        taken.emplace_back(link, *link);
                        *link = next->next;
                    } else {
                        link = const_cast<const void**>(reinterpret_cast<const void* const*>(&next->next));
                    }
                }
            }
        }
    }
    ~WithoutSynthesis() {
        for (auto it = taken.rbegin(); it != taken.rend(); ++it) *it->first = it->second;
    }
};

void NoteSpaceWarp(const XrFrameEndInfo* endInfo) {
    if (g_spaceWarpSaid.load() || !endInfo) return;
    // Turned off by the player: the game still attaches its data, which the runtime never gets. The run is counted at the rate really drawn.
    const char* off = std::getenv("GAMEPORT_XR_NO_SYNTHESIS");
    if (off && off[0] == '1') {
        if (!g_spaceWarpSaid.exchange(true)) LOGI("frame generation turned off by the player");
        return;
    }
    for (uint32_t i = 0; i < endInfo->layerCount; i++) {
        const XrCompositionLayerBaseHeader* layer = endInfo->layers[i];
        if (!layer || layer->type != XR_TYPE_COMPOSITION_LAYER_PROJECTION) continue;
        const auto* projection = reinterpret_cast<const XrCompositionLayerProjection*>(layer);
        for (uint32_t v = 0; v < projection->viewCount && projection->views; v++) {
            for (const XrBaseInStructure* next = reinterpret_cast<const XrBaseInStructure*>(projection->views[v].next); next; next = next->next) {
                if ((int)next->type == kSpaceWarpInfoType || (int)next->type == 1000211000 /* XR_TYPE_FRAME_SYNTHESIS_INFO_EXT, what a Pico is given */) {
                    if (!g_spaceWarpSaid.exchange(true)) LOGI("the game uses space warp (a projection view carries its motion and depth)");
                    return;
                }
            }
        }
    }
}

void CountLaunchFrame();

XrResult XRAPI_CALL Layer_xrEndFrame(XrSession session, const XrFrameEndInfo* endInfo) {
    CountLaunchFrame();
    g_frameCounters.End(NowMs(), endInfo ? endInfo->layerCount : 0);
    CountFrameCall();
    if (g_fsr.Attached() && endInfo) {
        NoteShownAreas(endInfo);
    }
    FlushPendingReleases(XR_NULL_HANDLE, true);
    if (g_fsr.Attached() && endInfo) WatchFrame(endInfo);
    // A pass that failed for good cannot sharpen this game: GamePort says so on its page.
    if (g_fsr.Failed()) {
        static std::atomic<bool> told{false};
        if (!told.exchange(true)) SayUnavailable(true);
    }
    // Said once, and again when it changes: how the game wants the real world to show behind its image.
    {
        static std::atomic<int> lastBlendMode{-1};
        if (endInfo && lastBlendMode.exchange((int)endInfo->environmentBlendMode) != (int)endInfo->environmentBlendMode) {
            LOGI("the game's environment blend mode is now %d (1 opaque, 2 additive, 3 alpha blend)", (int)endInfo->environmentBlendMode);
        }
    }
    FrameCheck(endInfo);
    NoteSpaceWarp(endInfo);
    const WithoutSynthesis withoutSynthesis(endInfo);
    if (!endInfo || endInfo->layerCount == 0) return g_endFrame(session, endInfo);
    gp::gpu::FrameShown();
    const bool shifting = g_offset.load() != 0.0f;

    // Copies of the layers that need changing: the shift undone for anything the game placed in a
    // floor-based space, and empty image rectangles replaced by the swapchain's real size.
    std::vector<XrCompositionLayerProjection> projections;
    std::vector<std::vector<XrCompositionLayerProjectionView>> projectionViews;
    std::vector<XrCompositionLayerQuad> quads;
    std::vector<const XrCompositionLayerBaseHeader*> layers(endInfo->layerCount);
    projections.reserve(endInfo->layerCount);
    projectionViews.reserve(endInfo->layerCount);
    quads.reserve(endInfo->layerCount);

    // Test aid: with "xr_hide_depth_test.txt" present (in the folder above), a depth test chained to the projection layer (telling the compositor how to
    // test this layer's depth against other system layers) is left out of what the runtime is given, to see whether it has anything to do with the layer
    // failing to show at all. Only the common case is handled, it being the first structure chained (the only order seen so far); a less usual chain is
    // left untouched rather than risk breaking it.
    auto stripDepthTestEnabled = []() {
        static std::atomic<int> cached{-1};
        int value = cached.load();
        if (value < 0) {
            FILE* marker = fopen((GamePortFolder() + "xr_hide_depth_test.txt").c_str(), "r");
            value = marker ? 1 : 0;
            if (marker) fclose(marker);
            cached.store(value);
        }
        return value == 1;
    };
    for (uint32_t i = 0; i < endInfo->layerCount; i++) {
        const XrCompositionLayerBaseHeader* header = endInfo->layers[i];
        layers[i] = header;
        if (!header) continue;
        if (header->type == XR_TYPE_COMPOSITION_LAYER_PROJECTION) {
            const auto* source = reinterpret_cast<const XrCompositionLayerProjection*>(header);
            std::vector<XrCompositionLayerProjectionView> views(source->views, source->views + source->viewCount);
            bool changed = false;
            const bool shift = shifting && FloorBased(header->space);
            // With another driver, frame synthesis without its motion or its depth image makes the runtime refuse the frame, or show nothing: taken off.
            for (auto& view : views) {
                const auto* link = reinterpret_cast<const XrBaseInStructure*>(view.next);
                const auto* synthesis = gp::gpu::Active() && link && link->type == XR_TYPE_FRAME_SYNTHESIS_INFO_EXT ? reinterpret_cast<const XrFrameSynthesisInfoEXT*>(link) : nullptr;
                if (synthesis && (synthesis->motionVectorSubImage.swapchain == XR_NULL_HANDLE || synthesis->depthSubImage.swapchain == XR_NULL_HANDLE)) {
                    view.next = link->next;
                    changed = true;
                }
            }
            for (auto& view : views) {
                if (FixRect(view.subImage.swapchain, view.subImage)) changed = true;
                if (shift) { AddOffset(view.pose, -1.0f); changed = true; }
            }
            const auto* firstLink = reinterpret_cast<const XrBaseInStructure*>(header->next);
            const bool stripDepth = stripDepthTestEnabled() && firstLink && firstLink->type == XR_TYPE_COMPOSITION_LAYER_DEPTH_TEST_FB;
            if (!changed && !stripDepth) continue;
            projectionViews.push_back(std::move(views));
            projections.push_back(*source);
            projections.back().views = projectionViews.back().data();
            if (stripDepth) {
                static std::atomic<bool> logged{false};
                if (!logged.exchange(true)) LOGI("the depth test chained to the projection layer is not given to the runtime (test file present)");
                projections.back().next = firstLink->next;
            }
            layers[i] = reinterpret_cast<const XrCompositionLayerBaseHeader*>(&projections.back());
        } else if (header->type == XR_TYPE_COMPOSITION_LAYER_QUAD) {
            XrCompositionLayerQuad quad = *reinterpret_cast<const XrCompositionLayerQuad*>(header);
            bool changed = FixRect(quad.subImage.swapchain, quad.subImage);
            if (shifting && FloorBased(header->space)) { AddOffset(quad.pose, -1.0f); changed = true; }
            if (!changed) continue;
            quads.push_back(quad);
            layers[i] = reinterpret_cast<const XrCompositionLayerBaseHeader*>(&quads.back());
        }
    }
    std::vector<const XrCompositionLayerBaseHeader*> submitted = Without(g_dropMode.load(), layers);
    // The game asks for the real world behind its image (the alpha blend mode): the headset's passthrough layer goes first, the game's layers over it blending by their alpha.
    XrCompositionLayerPassthroughFB passthroughLayer{XR_TYPE_COMPOSITION_LAYER_PASSTHROUGH_FB};
    std::vector<XrCompositionLayerProjection> blendedProjections;
    std::vector<XrCompositionLayerQuad> blendedQuads;
    std::vector<const XrCompositionLayerBaseHeader*> overPassthrough;
    // Only where the layer itself offered the mode: a game the runtime already gives the alpha blend mode to (Cubism) is left exactly as it was.
    const bool wantsReal = g_offerAlphaBlend.load() && g_alphaOffered.load() && endInfo->environmentBlendMode == XR_ENVIRONMENT_BLEND_MODE_ALPHA_BLEND && EnsurePassthrough(session);
    if (wantsReal) {
        passthroughLayer.flags = XR_COMPOSITION_LAYER_BLEND_TEXTURE_SOURCE_ALPHA_BIT;
        passthroughLayer.space = XR_NULL_HANDLE;
        passthroughLayer.layerHandle = g_passthroughLayer;
        blendedProjections.reserve(submitted.size());
        blendedQuads.reserve(submitted.size());
        overPassthrough.push_back(reinterpret_cast<const XrCompositionLayerBaseHeader*>(&passthroughLayer));
        for (const XrCompositionLayerBaseHeader* header : submitted) {
            if (header && header->type == XR_TYPE_COMPOSITION_LAYER_PROJECTION) {
                blendedProjections.push_back(*reinterpret_cast<const XrCompositionLayerProjection*>(header));
                blendedProjections.back().layerFlags |= XR_COMPOSITION_LAYER_BLEND_TEXTURE_SOURCE_ALPHA_BIT;
                overPassthrough.push_back(reinterpret_cast<const XrCompositionLayerBaseHeader*>(&blendedProjections.back()));
            } else if (header && header->type == XR_TYPE_COMPOSITION_LAYER_QUAD) {
                blendedQuads.push_back(*reinterpret_cast<const XrCompositionLayerQuad*>(header));
                blendedQuads.back().layerFlags |= XR_COMPOSITION_LAYER_BLEND_TEXTURE_SOURCE_ALPHA_BIT;
                overPassthrough.push_back(reinterpret_cast<const XrCompositionLayerBaseHeader*>(&blendedQuads.back()));
            } else {
                overPassthrough.push_back(header);
            }
        }
        submitted = overPassthrough;
        static std::atomic<bool> told{false};
        if (!told.exchange(true)) LOGI("passthrough: frames go out with the headset's passthrough layer under the game's (%u layer(s) in all)", (unsigned)submitted.size());
    }
    // A Pico gives the alpha blend mode to the game itself, but takes the alpha of a layer into account only when the layer says so (the source alpha bit): Unreal's
    // projection layer does not, so the game's real world stayed black. Only for a game the player chose the passthrough for, and only for the layers that lack the bit.
    std::vector<XrCompositionLayerProjection> alphaProjections;
    if (!wantsReal && g_alphaByLayerBit.load() && endInfo->environmentBlendMode == XR_ENVIRONMENT_BLEND_MODE_ALPHA_BLEND) {
        alphaProjections.reserve(submitted.size());
        for (auto& header : submitted) {
            if (!header || header->type != XR_TYPE_COMPOSITION_LAYER_PROJECTION) continue;
            const auto* projection = reinterpret_cast<const XrCompositionLayerProjection*>(header);
            if (projection->layerFlags & XR_COMPOSITION_LAYER_BLEND_TEXTURE_SOURCE_ALPHA_BIT) continue;
            alphaProjections.push_back(*projection);
            alphaProjections.back().layerFlags |= XR_COMPOSITION_LAYER_BLEND_TEXTURE_SOURCE_ALPHA_BIT;
            header = reinterpret_cast<const XrCompositionLayerBaseHeader*>(&alphaProjections.back());
            static std::atomic<bool> told{false};
            if (!told.exchange(true)) LOGI("passthrough: the projection layer of the game now says it blends by its alpha (flags 0x%x -> 0x%x)", (unsigned)projection->layerFlags, (unsigned)alphaProjections.back().layerFlags);
        }
    }
    // The compositor's filter, when the player or the test file asks for it and the extension is on: it is chained to each projection layer.
    std::vector<XrCompositionLayerProjection> filteredProjections;
    std::vector<XrCompositionLayerSettingsFB> filterSettings;
    const uint32_t filterFlags = g_layerSettingsEnabled.load() ? LayerFilterFlags() : 0;
    if (filterFlags != 0) {
        filteredProjections.reserve(submitted.size());
        filterSettings.reserve(submitted.size());
        for (auto& header : submitted) {
            if (!header || header->type != XR_TYPE_COMPOSITION_LAYER_PROJECTION) continue;
            // A game's own settings at the head of the chain give way to the player's choice (their other bits stay); settings further down cannot be replaced without copying
            // structures the layer does not know, so such a layer is left as it is.
            const auto* head = reinterpret_cast<const XrBaseInStructure*>(header->next);
            const bool ownAtHead = head && head->type == XR_TYPE_COMPOSITION_LAYER_SETTINGS_FB;
            bool ownFurther = false;
            for (const auto* link = head ? head->next : nullptr; link; link = link->next) {
                if (link->type == XR_TYPE_COMPOSITION_LAYER_SETTINGS_FB) ownFurther = true;
            }
            if (ownFurther) continue;
            filterSettings.push_back(XrCompositionLayerSettingsFB{XR_TYPE_COMPOSITION_LAYER_SETTINGS_FB});
            if (ownAtHead) {
                const auto* own = reinterpret_cast<const XrCompositionLayerSettingsFB*>(head);
                // Taken off: the four filters and the automatic choice among them (0x20).
                filterSettings.back().layerFlags = (own->layerFlags & ~(XrCompositionLayerSettingsFlagsFB)0x2F) | filterFlags;
                filterSettings.back().next = own->next;
            } else {
                filterSettings.back().layerFlags = filterFlags;
                filterSettings.back().next = header->next;
            }
            filteredProjections.push_back(*reinterpret_cast<const XrCompositionLayerProjection*>(header));
            filteredProjections.back().next = &filterSettings.back();
            header = reinterpret_cast<const XrCompositionLayerBaseHeader*>(&filteredProjections.back());
        }
        static std::atomic<uint32_t> lastTold{0};
        if (lastTold.exchange(filterFlags) != filterFlags) LOGI("composition layer filter: flags 0x%x chained to %zu projection layer(s)", (unsigned)filterFlags, filterSettings.size());
    }
    XrFrameEndInfo shifted = *endInfo;
    shifted.layers = submitted.data();
    shifted.layerCount = (uint32_t)submitted.size();
    if (wantsReal) shifted.environmentBlendMode = XR_ENVIRONMENT_BLEND_MODE_OPAQUE;
    // The alpha blend mode the layer offered: if the runtime refuses a frame in it, the frame goes out opaque (and every later one), so the game stays on screen.
    const bool alphaOffered = g_alphaOffered.load();
    if (alphaOffered && g_alphaRefused.load() && shifted.environmentBlendMode == XR_ENVIRONMENT_BLEND_MODE_ALPHA_BLEND) shifted.environmentBlendMode = XR_ENVIRONMENT_BLEND_MODE_OPAQUE;
    XrResult result = g_endFrame(session, &shifted);
    if (alphaOffered && XR_FAILED(result) && shifted.environmentBlendMode == XR_ENVIRONMENT_BLEND_MODE_ALPHA_BLEND) {
        XrFrameEndInfo opaque = shifted;
        opaque.environmentBlendMode = XR_ENVIRONMENT_BLEND_MODE_OPAQUE;
        const XrResult second = g_endFrame(session, &opaque);
        LOGI("the runtime refused a frame in the alpha blend mode (%d); sent opaque -> %d", (int)result, (int)second);
        if (XR_SUCCEEDED(second)) { g_alphaRefused.store(true); return second; }
    } else if (alphaOffered && XR_SUCCEEDED(result) && shifted.environmentBlendMode == XR_ENVIRONMENT_BLEND_MODE_ALPHA_BLEND) {
        static std::atomic<bool> told{false};
        if (!told.exchange(true)) LOGI("the runtime accepted a frame in the alpha blend mode");
    }
    if (result == XR_ERROR_LAYER_INVALID) {
        for (int mode = g_dropMode.load() + 1; mode <= 2; mode++) {
            std::vector<const XrCompositionLayerBaseHeader*> kept = Without(mode, layers);
            if (kept.size() == layers.size()) { LOGI("xrEndFrame refused the layers; mode %d has nothing to drop", mode); continue; }
            XrFrameEndInfo retry = *endInfo;
            retry.layers = kept.data();
            retry.layerCount = (uint32_t)kept.size();
            XrResult second = g_endFrame(session, &retry);
            LOGI("xrEndFrame refused the layers; mode %d (%u of %u layer(s) dropped) -> %d", mode, (unsigned)(layers.size() - kept.size()), (unsigned)layers.size(), (int)second);
            if (XR_SUCCEEDED(second)) { g_dropMode.store(mode); return second; }
        }
    }
    if (XR_FAILED(result)) LogEndFrameFailure(result, &shifted);
    return result;
}

// Once per session, measure the real head height and work out the gap to the standing eye height.
void Calibrate(XrTime time) {
    if (!g_seated || !g_calibrating || g_session == XR_NULL_HANDLE) return;
    if (g_ownStage == XR_NULL_HANDLE) {
        XrReferenceSpaceCreateInfo info{XR_TYPE_REFERENCE_SPACE_CREATE_INFO};
        info.poseInReferenceSpace = IdentityPose();
        info.referenceSpaceType = XR_REFERENCE_SPACE_TYPE_STAGE;
        if (g_createReferenceSpace(g_session, &info, &g_ownStage) != XR_SUCCESS) { g_ownStage = XR_NULL_HANDLE; return; }
        info.referenceSpaceType = XR_REFERENCE_SPACE_TYPE_VIEW;
        if (g_createReferenceSpace(g_session, &info, &g_ownView) != XR_SUCCESS) { g_ownView = XR_NULL_HANDLE; return; }
    }
    XrSpaceLocation location{XR_TYPE_SPACE_LOCATION};
    if (g_locateSpace(g_ownView, g_ownStage, time, &location) != XR_SUCCESS) return;
    if (!(location.locationFlags & XR_SPACE_LOCATION_POSITION_VALID_BIT)) return;
    g_sum += location.pose.position.y;
    if (++g_samples < kCalibrationSamples) return;

    float measured = (float)(g_sum / g_samples);
    float gap = g_targetEyeMeters - measured;
    float offset = (gap < kAlreadyStandingMeters) ? 0.0f : std::min(gap, kMaxOffsetMeters);
    g_offset.store(offset);
    g_calibrating = false;
    LOGI("seated calibration: head at %.2f m, target %.2f m, offset %.2f m", measured, g_targetEyeMeters, offset);
}

// Leaves what is known of the frame rate in a file of the game's folder, which the hook hands to GamePort: the rate asked for, whether the runtime accepted it, the rates it
// accepts, the rate the game asked for itself, and the one the frames really come at. Written when the session begins and again a little later, once the rate has settled.
void WriteRefreshReport() {
    std::string accepted;
    {
        std::lock_guard<std::mutex> lock(g_mutex);
        accepted = g_refreshAccepted;
    }
    FILE* out = fopen((GamePortFolder() + "xr_refresh.txt").c_str(), "w");
    if (!out) return;
    fprintf(out, "asked=%d\nresult=%d\naccepted=%s\ngameasked=%d\nobserved=%d\n", g_refreshAsked.load(), g_refreshResult.load(), accepted.c_str(), g_refreshGameAsked.load(), g_displayRate.load());
    fclose(out);
}

// A game that asks for a frame rate of its own: said, and passed on as it is.
XrResult XRAPI_CALL Layer_xrRequestDisplayRefreshRateFB(XrSession session, float rate) {
    if (!g_refreshRequest) return XR_ERROR_FUNCTION_UNSUPPORTED;
    g_refreshGameAsked.store((int)(rate + 0.5f));
    const XrResult result = g_refreshRequest(session, rate);
    LOGI("the game asked for a display refresh rate of %.1f -> %d", rate, (int)result);
    return result;
}

// After the runtime announced a recentering: where the head is, and which way it looks, in each space the game made (the view space against each of the others), now and twice more a second
// apart. It tells whether a space follows the recentering and turns with it. The forward direction is on the floor plane, x to the right and z behind, as in the game's own spaces.
void LogRecenterPoses(XrTime time) {
    if (g_poseLogsLeft.load() <= 0 || !g_locateSpace) return;
    const long long now = NowMs();
    if (now < g_nextPoseLogMs.load()) return;
    g_nextPoseLogMs.store(now + 1000);
    g_poseLogsLeft.fetch_sub(1);
    // Held for the whole look: xrDestroySpace takes the lock before it destroys, so no handle seen here is freed meanwhile. Three looks per recentering, and a locate is quick.
    std::lock_guard<std::mutex> lock(g_mutex);
    std::vector<std::pair<XrSpace, int>> spaces;
    for (const auto& [space, type] : g_spaceTypes) spaces.push_back({space, type});
    XrSpace view = XR_NULL_HANDLE;
    for (const auto& [space, type] : spaces) if (type == (int)XR_REFERENCE_SPACE_TYPE_VIEW) view = space;
    if (view == XR_NULL_HANDLE) return;
    for (const auto& [space, type] : spaces) {
        if (type == (int)XR_REFERENCE_SPACE_TYPE_VIEW) continue;
        XrSpaceLocation location{XR_TYPE_SPACE_LOCATION};
        if (XR_FAILED(g_locateSpace(view, space, time, &location)) || !(location.locationFlags & XR_SPACE_LOCATION_ORIENTATION_VALID_BIT)) continue;
        const XrQuaternionf q = location.pose.orientation;
        const float fx = -2.0f * (q.x * q.z + q.w * q.y), fz = -(1.0f - 2.0f * (q.x * q.x + q.y * q.y));
        LOGI("after the recentering: the head in a space of type %d (3000 is a stage swapped for a local floor) is at %.2f %.2f %.2f and looks towards %.2f %.2f (x right, z behind)", type,
             location.pose.position.x, location.pose.position.y, location.pose.position.z, fx, fz);
    }
}

XrResult XRAPI_CALL Layer_xrBeginFrame(XrSession session, const XrFrameBeginInfo* info) {
    if (!g_beginFrame) return XR_ERROR_FUNCTION_UNSUPPORTED;
    g_frameCounters.Begin(NowMs());
    CountFrameCall();
    return g_beginFrame(session, info);
}

XrResult XRAPI_CALL Layer_xrWaitFrame(XrSession session, const XrFrameWaitInfo* info, XrFrameState* state) {
    g_frameCounters.Wait(NowMs());
    CountFrameCall();
    XrResult result = g_waitFrame(session, info, state);
    if (XR_SUCCEEDED(result) && state) LogRecenterPoses(state->predictedDisplayTime);
    // The rate the frames come at is read some seconds after the session began, then once more: it says whether what was asked for held.
    if (g_refreshAsked.load() > 0) {
        const long long since = NowMs() - g_sessionStartMs.load();
        const int stage = g_refreshStage.load();
        if ((stage == 0 && since > 8000) || (stage == 1 && since > 60000)) {
            g_refreshStage.store(stage + 1);
            WriteRefreshReport();
        }
    }
    if (XR_SUCCEEDED(result) && state && state->predictedDisplayPeriod > 0) g_displayRate.store((int)(1e9 / (double)state->predictedDisplayPeriod + 0.5));
    if (XR_SUCCEEDED(result) && state) Calibrate(state->predictedDisplayTime);
    if (XR_SUCCEEDED(result) && state && !state->shouldRender) g_noRenderFrames.fetch_add(1);
    return result;
}

// --- Unity's own image scale ------------------------------------------------------------
// A Unity game can multiply the size of image it is given by a scale of its own (XRSettings.eyeTextureResolutionScale, renderViewportScale, or the display subsystem's
// scaleOfAllRenderTargets): Unity's OpenXR plugin then makes its images that much larger or smaller, whatever the runtime recommends. When the player chose a size, that size
// is the one to draw: on an IL2CPP build the three setters are replaced, through the engine's own table of internal calls, by ones that pass 1 to Unity's. Nothing is done
// when nothing was chosen, and anything unexpected leaves the game alone with one line saying why.
namespace unityscale {

using Il2CppMethodPointer = void (*)();
using ResolveIcall = Il2CppMethodPointer (*)(const char*);
using AddInternalCall = void (*)(const char*, Il2CppMethodPointer);
using SetScale = void (*)(float);
using SetScaleOfSelf = void (*)(void*, float);

constexpr const char* kEyeScale = "UnityEngine.XR.XRSettings::set_eyeTextureResolutionScale(System.Single)";
constexpr const char* kViewportScale = "UnityEngine.XR.XRSettings::set_renderViewportScaleInternal(System.Single)";
constexpr const char* kAllTargetsScale = "UnityEngine.XR.XRDisplaySubsystem::set_scaleOfAllRenderTargets_Injected(System.IntPtr,System.Single)";

std::atomic<SetScale> g_realEyeScale{nullptr};
std::atomic<SetScale> g_realViewportScale{nullptr};
std::atomic<SetScaleOfSelf> g_realAllTargetsScale{nullptr};
std::atomic<bool> g_tried{false};
std::atomic<int> g_toldScales{0};

// One line when a game asks for another scale than 1 (a few at most, and only when the value changes: some games set it at every frame).
void TellKept(const char* what, float asked) {
    if (!gp::OtherScale(asked)) return;
    static std::atomic<float> lastEye{1.0f}, lastViewport{1.0f}, lastAllTargets{1.0f};
    std::atomic<float>& last = what[0] == 'e' ? lastEye : what[0] == 'r' ? lastViewport : lastAllTargets;
    if (last.exchange(asked) == asked || g_toldScales.fetch_add(1) >= 8) return;
    LOGI("Unity image scale: the game asked for %s %.3f; 1.0 was kept, so the chosen size is drawn", what, asked);
}

void EyeScale(float asked) {
    TellKept("eyeTextureResolutionScale", asked);
    if (SetScale real = g_realEyeScale.load()) real(1.0f);
}

void ViewportScale(float asked) {
    TellKept("renderViewportScale", asked);
    if (SetScale real = g_realViewportScale.load()) real(1.0f);
}

void AllTargetsScale(void* self, float asked) {
    TellKept("scaleOfAllRenderTargets", asked);
    if (SetScaleOfSelf real = g_realAllTargetsScale.load()) real(self, 1.0f);
}

// Puts the override in place, once per process, when the player chose a size; called when the game's instance is made (Unity has started its XR then, before any of the
// game's own scripts ran).
// The engine registers its internal calls under the short name, without the signature: adding under that name replaces the entry that is there, no new one is inserted
// into a table the engine reads without a lock.
std::string ShortName(const char* full) {
    std::string name(full);
    return name.substr(0, name.find('('));
}

// A game that called a setter before the override was in place has the engine's own pointer kept in a word of the generated code's data (each internal call is resolved once,
// at its first call, and the pointer kept). Those words are found in the writable data of libil2cpp.so and given ours: only data is written, no code, and Unity is not called.
// A reader sees the old pointer or the new one, both valid.
struct Redirect {
    uintptr_t from[3];
    uintptr_t to[3];
    int redirected[3];
};

int RedirectKeptPointers(const Il2CppMethodPointer real[3], const Il2CppMethodPointer ours[3], int counts[3]) {
#ifndef GP_HAS_PHDR
    (void)real; (void)ours;
    counts[0] = counts[1] = counts[2] = 0;
    return 0;
#else
    Redirect job{};
    for (int i = 0; i < 3; i++) {
        job.from[i] = reinterpret_cast<uintptr_t>(real[i]);
        job.to[i] = reinterpret_cast<uintptr_t>(ours[i]);
    }
    dl_iterate_phdr(
        [](dl_phdr_info* info, size_t, void* data) -> int {
            if (!info->dlpi_name || !strstr(info->dlpi_name, "libil2cpp.so")) return 0;
            Redirect* job = static_cast<Redirect*>(data);
            for (int h = 0; h < info->dlpi_phnum; h++) {
                const ElfW(Phdr)& header = info->dlpi_phdr[h];
                if (header.p_type != PT_LOAD || !(header.p_flags & PF_W) || (header.p_flags & PF_X)) continue;
                auto* words = reinterpret_cast<std::atomic<uintptr_t>*>(info->dlpi_addr + header.p_vaddr);
                const size_t count = header.p_memsz / sizeof(uintptr_t);
                for (size_t w = 0; w < count; w++) {
                    const uintptr_t value = words[w].load(std::memory_order_relaxed);
                    if (value == 0) continue;
                    for (int i = 0; i < 3; i++) {
                        if (job->from[i] != 0 && value == job->from[i] && words[w].compare_exchange_strong(const_cast<uintptr_t&>(value), job->to[i])) job->redirected[i]++;
                    }
                }
            }
            return 1;
        },
        &job);
    for (int i = 0; i < 3; i++) counts[i] = job.redirected[i];
    return counts[0] + counts[1] + counts[2];
#endif
}

void Install() {
    if (ChosenResolutionSide() <= 0 || g_tried.exchange(true)) return;
    void* il2cpp = dlopen("libil2cpp.so", RTLD_NOLOAD | RTLD_LAZY);
    if (!il2cpp) {
        if (dlopen("libmonobdwgc-2.0.so", RTLD_NOLOAD | RTLD_LAZY) || dlopen("libmono.so", RTLD_NOLOAD | RTLD_LAZY)) {
            LOGI("Unity image scale: this Unity game runs on Mono, its own scale cannot be overridden; it may draw another size than the chosen one");
        } else {
            LOGI("Unity image scale: no libil2cpp.so in the game, nothing to override");
        }
        return;
    }
    auto resolve = reinterpret_cast<ResolveIcall>(dlsym(il2cpp, "il2cpp_resolve_icall"));
    auto add = reinterpret_cast<AddInternalCall>(dlsym(il2cpp, "il2cpp_add_internal_call"));
    if (!resolve || !add) {
        LOGI("Unity image scale: not overridden, libil2cpp.so has no il2cpp_resolve_icall or il2cpp_add_internal_call");
        return;
    }
    // The engine's own functions first: without all of them in place nothing is replaced. A function that is not in a loaded library (the entry of a layer an earlier instance
    // loaded and the loader unloaded) is not the engine's: it is not kept, and not called.
    auto inLoadedLibrary = [](Il2CppMethodPointer function) -> Il2CppMethodPointer {
        Dl_info where;
        return function && dladdr(reinterpret_cast<void*>(function), &where) != 0 ? function : nullptr;
    };
    const Il2CppMethodPointer eye = inLoadedLibrary(resolve(kEyeScale));
    const Il2CppMethodPointer viewport = inLoadedLibrary(resolve(kViewportScale));
    const Il2CppMethodPointer allTargets = inLoadedLibrary(resolve(kAllTargetsScale));
    if (!eye && !viewport && !allTargets) {
        LOGI("Unity image scale: not overridden, the engine has none of the scale setters (another version of Unity)");
        return;
    }
    std::string replaced;
    if (eye) {
        g_realEyeScale.store(reinterpret_cast<SetScale>(eye));
        add(ShortName(kEyeScale).c_str(), reinterpret_cast<Il2CppMethodPointer>(EyeScale));
        replaced += " eyeTextureResolutionScale";
    }
    if (viewport) {
        g_realViewportScale.store(reinterpret_cast<SetScale>(viewport));
        add(ShortName(kViewportScale).c_str(), reinterpret_cast<Il2CppMethodPointer>(ViewportScale));
        replaced += " renderViewportScale";
    }
    if (allTargets) {
        g_realAllTargetsScale.store(reinterpret_cast<SetScaleOfSelf>(allTargets));
        add(ShortName(kAllTargetsScale).c_str(), reinterpret_cast<Il2CppMethodPointer>(AllTargetsScale));
        replaced += " scaleOfAllRenderTargets";
    }
    LOGI("Unity image scale: override installed (IL2CPP), the game's own scale is kept at 1.0 for:%s", replaced.c_str());
    const Il2CppMethodPointer real[3] = {eye, viewport, allTargets};
    const Il2CppMethodPointer ours[3] = {reinterpret_cast<Il2CppMethodPointer>(EyeScale), reinterpret_cast<Il2CppMethodPointer>(ViewportScale),
                                         reinterpret_cast<Il2CppMethodPointer>(AllTargetsScale)};
    int counts[3] = {0, 0, 0};
    const int total = RedirectKeptPointers(real, ours, counts);
    LOGI("Unity image scale: %d cached call(s) redirected (eye %d, viewport %d, allTargets %d)", total, counts[0], counts[1], counts[2]);
}

}  // namespace unityscale

// A game that picks how it signs in from the graphics chip's name takes the Steam way only on a Steam Frame. For a game the workaround is on for, Unity's own answer to its
// scripts (SystemInfo.graphicsDeviceName) is replaced by that name: no code of the game changes, so an update of the game keeps it working, and the engine's rendering, which
// does not ask through this call, sees the real chip. Only IL2CPP builds with the form of the call used up to Unity 2022; anything else is left alone, with a line saying why.
namespace framegpu {

constexpr const char* kDeviceName = "UnityEngine.SystemInfo::GetGraphicsDeviceName()";
constexpr const char* kFrameName = "Turnip Adreno (TM) 750";

using NewString = void* (*)(const char*);
std::atomic<NewString> g_newString{nullptr};
std::atomic<bool> g_tried{false};

void* DeviceName() { return g_newString.load()(kFrameName); }

void Install() {
    if (!gp::HasWorkaround(getenv("GAMEPORT_XR_WORKAROUNDS"), "steam_frame_gpu") || g_tried.exchange(true)) return;
    void* il2cpp = dlopen("libil2cpp.so", RTLD_NOLOAD | RTLD_LAZY);
    if (!il2cpp) {
        LOGI("Steam Frame graphics name: no libil2cpp.so in the game, not done");
        return;
    }
    auto resolve = reinterpret_cast<unityscale::ResolveIcall>(dlsym(il2cpp, "il2cpp_resolve_icall"));
    auto add = reinterpret_cast<unityscale::AddInternalCall>(dlsym(il2cpp, "il2cpp_add_internal_call"));
    auto newString = reinterpret_cast<NewString>(dlsym(il2cpp, "il2cpp_string_new"));
    const unityscale::Il2CppMethodPointer real = resolve ? resolve(kDeviceName) : nullptr;
    if (!add || !newString || !real) {
        LOGI("Steam Frame graphics name: not done, this version of Unity does not offer the call that is replaced");
        return;
    }
    g_newString.store(newString);
    const auto ours = reinterpret_cast<unityscale::Il2CppMethodPointer>(DeviceName);
    add(unityscale::ShortName(kDeviceName).c_str(), ours);
    const unityscale::Il2CppMethodPointer before[3] = {real, nullptr, nullptr};
    const unityscale::Il2CppMethodPointer after[3] = {ours, nullptr, nullptr};
    int counts[3] = {0, 0, 0};
    unityscale::RedirectKeptPointers(before, after, counts);
    LOGI("Steam Frame graphics name: the game's scripts are answered \"%s\" (%d cached call(s) redirected)", kFrameName, counts[0]);
}

}  // namespace framegpu

XrResult XRAPI_CALL Layer_xrBeginSession(XrSession session, const XrSessionBeginInfo* info) {
    XrResult result = g_beginSession(session, info);
    LOGI("xrBeginSession(view configuration %d) -> %d", info ? (int)info->primaryViewConfigurationType : -1, (int)result);
    if (XR_SUCCEEDED(result)) {
        g_session = session;
        g_samples = 0;
        g_sum = 0.0;
        g_calibrating = g_seated;
        g_offset.store(0.0f);
        // Test files xr_perf_levels.txt ("cpu=50 gpu=50": 0 power saving, 25 sustained low, 50 sustained high, 75 boost) and xr_refresh_rate.txt (72 or 90): asked of the runtime
        // as the session begins, to see what they change of the picture and of the frame rate.
        const std::string levels = ChosenLevels();
        if (!levels.empty() && g_perfLevel) {
            const char* cpu = strstr(levels.c_str(), "cpu=");
            const char* gpu = strstr(levels.c_str(), "gpu=");
            if (cpu) LOGI("performance level of the cpu set to %d (test file) -> %d", atoi(cpu + 4), (int)g_perfLevel(session, XR_PERF_SETTINGS_DOMAIN_CPU_EXT, (XrPerfSettingsLevelEXT)atoi(cpu + 4)));
            if (gpu) LOGI("performance level of the gpu set to %d (test file) -> %d", atoi(gpu + 4), (int)g_perfLevel(session, XR_PERF_SETTINGS_DOMAIN_GPU_EXT, (XrPerfSettingsLevelEXT)atoi(gpu + 4)));
        } else if (!levels.empty()) {
            LOGI("performance levels asked for (test file) and the runtime has no function for them (the extension is not enabled)");
        }
        const std::string refresh = ChosenRefreshRate();
        if (!refresh.empty() && g_refreshRequest) {
            const float rate = (float)atof(refresh.c_str());
            const XrResult asked = g_refreshRequest(session, rate);
            LOGI("display refresh rate %.1f asked for (test file) -> %d", rate, (int)asked);
            g_refreshAsked.store((int)(rate + 0.5f));
            g_refreshResult.store((int)asked);
            g_sessionStartMs.store(NowMs());
            g_refreshStage.store(0);
            // The rates the runtime accepts: what GamePort offers the player is made of them.
            if (g_refreshEnumerate) {
                uint32_t count = 0;
                if (XR_SUCCEEDED(g_refreshEnumerate(session, 0, &count, nullptr)) && count > 0 && count < 64) {
                    std::vector<float> rates(count);
                    if (XR_SUCCEEDED(g_refreshEnumerate(session, count, &count, rates.data()))) {
                        std::string list;
                        for (uint32_t i = 0; i < count && i < rates.size(); i++) list += (i ? "," : "") + std::to_string((int)(rates[i] + 0.5f));
                        LOGI("display refresh rates the runtime accepts: %s", list.c_str());
                        std::lock_guard<std::mutex> lock(g_mutex);
                        g_refreshAccepted = list;
                    }
                }
            }
            WriteRefreshReport();
        } else if (!refresh.empty()) {
            LOGI("a refresh rate asked for (test file) and the runtime has no function for it (the extension is not enabled)");
        }
    }
    return result;
}

// Size of the last eye swapchain the runtime accepted. Some games pick a plugin written for another
// headset, which then asks for swapchains of 0x0; the runtime refuses those and the game quits.
uint32_t g_lastEyeWidth = 0;
uint32_t g_lastEyeHeight = 0;

bool OnPico();

// Whether this device has the driver that crashes on images whose density map can be moved (density_offset.h).
bool HasDensityOffsetFault(bool pico) {
    if (!pico) return false;
    static const std::string platform = [] {
#ifdef __ANDROID__
        // The names Android's Vulkan loader takes the driver's file name from, then the board itself, which GamePort's reports show.
        for (const char* key : {"ro.hardware.vulkan", "ro.board.platform", "ro.product.board"}) {
            char value[PROP_VALUE_MAX] = {0};
            if (__system_property_get(key, value) > 0 && gp::HasDensityOffsetFault(true, value)) return std::string(value);
        }
        return std::string();
#else
        const char* value = getenv("GAMEPORT_TEST_BOARD_PLATFORM");
        return std::string(value ? value : "");
#endif
    }();
    return gp::HasDensityOffsetFault(pico, platform);
}

// The game enabled the foveation that follows the eyes and the runtime was not given it (Layer_xrCreateApiLayerInstance): the game still believes it is enabled.
std::atomic<bool> g_eyeFoveationWithheld{false};

#ifdef GP_HAS_PHDR
// Said once, for the report: the Vulkan driver in the process, and for the build whose fault is known the instruction that leads to it. Only reads, and only what is mapped readable.
int LogVulkanDriver(struct dl_phdr_info* info, size_t, void*) {
    const char* name = info->dlpi_name ? info->dlpi_name : "";
    const char* file = strrchr(name, '/');
    file = file ? file + 1 : name;
    const size_t length = strlen(file);
    if (strncmp(file, "vulkan.", 7) != 0 || length < 3 || strcmp(file + length - 3, ".so") != 0) return 0;
    auto readable = [](uintptr_t address, size_t size) {
        if (size == 0) return false;
        FILE* maps = fopen("/proc/self/maps", "r");
        if (!maps) return false;
        bool found = false;
        char line[512];
        while (!found && fgets(line, sizeof(line), maps)) {
            uintptr_t from = 0, to = 0;
            char perms[8] = {0};
            if (sscanf(line, "%" SCNxPTR "-%" SCNxPTR " %7s", &from, &to, perms) != 3) continue;
            found = perms[0] == 'r' && address >= from && address < to && size <= to - address;
        }
        fclose(maps);
        return found;
    };
    std::string id;
    bool holdsBranch = false;
    for (int i = 0; i < info->dlpi_phnum; i++) {
        const auto& part = info->dlpi_phdr[i];
        const uintptr_t at = info->dlpi_addr + part.p_vaddr;
        if (part.p_type == PT_NOTE && id.empty() && readable(at, part.p_memsz)) id = gp::BuildIdOfNotes((const unsigned char*)at, part.p_memsz);
        if (part.p_type == PT_LOAD && part.p_filesz >= 4 && gp::kFaultyDriverBranch >= part.p_vaddr && gp::kFaultyDriverBranch - part.p_vaddr <= part.p_filesz - 4) holdsBranch = true;
    }
    LOGI("vulkan driver: %s, build id %s", name, id.empty() ? "not known" : id.c_str());
    if (id != gp::kFaultyDriverBuildId) return 0;
    const uintptr_t branch = info->dlpi_addr + gp::kFaultyDriverBranch;
    if (!holdsBranch || !readable(branch, 4)) {
        LOGI("vulkan driver: the instruction at 0x%llx cannot be read", (unsigned long long)gp::kFaultyDriverBranch);
        return 0;
    }
    unsigned char bytes[4];
    memcpy(bytes, (const void*)branch, sizeof(bytes));
    LOGI("vulkan driver: bytes at 0x%llx: %02x %02x %02x %02x (%s)", (unsigned long long)gp::kFaultyDriverBranch, bytes[0], bytes[1], bytes[2], bytes[3], gp::DriverBranchMeaning(bytes));
    return 0;
}
#endif

// The launches of the game on such a device, in a small file of GamePort's folder (launch_list.h): each launch says the ones before it in its log, so the report of the last one tells
// them all. Null on any other device, and until the game asks for its images.
std::mutex g_launchMutex;
gp::LaunchList* g_launch = nullptr;  // under g_launchMutex, never freed: images may still be sent while the process ends
std::atomic<bool> g_launchCounted{false};

std::string LaunchFile() {
#ifdef __ANDROID__
    static const std::string folder = GamePortFolder();
    return folder.empty() ? "" : folder + "xr_launches.txt";
#else
    const char* file = getenv("GAMEPORT_TEST_LAUNCH_FILE");
    return file ? file : "";
#endif
}

void BeginLaunch(uint32_t asked, uint32_t given) {
    std::lock_guard<std::mutex> lock(g_launchMutex);
    if (g_launch) return;
    const std::string path = LaunchFile();
    std::string text;
    if (FILE* in = path.empty() ? nullptr : fopen(path.c_str(), "r")) {
        char part[1024];
        size_t read;
        while (text.size() < 64 * 1024 && (read = fread(part, 1, sizeof(part), in)) > 0) text.append(part, read);
        fclose(in);
    }
    g_launch = new gp::LaunchList(text);
    for (const std::string& line : g_launch->before()) LOGI("earlier %s", line.c_str());
    const time_t now = time(nullptr);
    struct tm local = {};
    char clock[32] = "";
    if (localtime_r(&now, &local)) strftime(clock, sizeof(clock), "%Y-%m-%d %H:%M:%S", &local);
    g_launch->Begin(clock, asked, given, NowMs());
    LOGI("this is launch %d of the game with these images", g_launch->number());
    if (!path.empty() && !WriteFileAtomically(path, g_launch->Text())) LOGI("the list of launches could not be written");
    g_launchCounted.store(true);
}

void CountLaunchFrame() {
    if (!g_launchCounted.load(std::memory_order_acquire)) return;
    std::lock_guard<std::mutex> lock(g_launchMutex);
    if (!g_launch->Frame(NowMs())) return;
    const std::string path = LaunchFile();
    if (!path.empty()) WriteFileAtomically(path, g_launch->Text());
}

// The swapchain as the runtime is asked for it. With another driver than the device's, its image must not take more memory than the device's driver gives it, or a Pico's runtime
// refuses it (measured with Turnip): sides in steps of 64, no list of view formats, a color image mutable and a depth image not (with the driver's own settings, GpuDriver.debug).
// What the game asked for stays what the layer keeps of the swapchain.
XrResult RuntimeSwapchain(XrSession session, const XrSwapchainCreateInfo* info, XrSwapchain* swapchain) {
    if (!info || !gp::gpu::Active()) return g_createSwapchain(session, info, swapchain);
    XrSwapchainCreateInfo shaped = *info;
    shaped.width = (info->width + 63) & ~63u;
    shaped.height = (info->height + 63) & ~63u;
    const bool depth = info->format >= VK_FORMAT_D16_UNORM && info->format <= VK_FORMAT_D32_SFLOAT_S8_UINT;
    if (depth) shaped.usageFlags &= ~(XrSwapchainUsageFlags)XR_SWAPCHAIN_USAGE_MUTABLE_FORMAT_BIT;
    else shaped.usageFlags |= XR_SWAPCHAIN_USAGE_MUTABLE_FORMAT_BIT;
    // The list of view formats, taken out of the chain for this call only: the game's memory is put back.
    while (shaped.next && reinterpret_cast<const XrBaseInStructure*>(shaped.next)->type == XR_TYPE_VULKAN_SWAPCHAIN_FORMAT_LIST_CREATE_INFO_KHR) {
        shaped.next = reinterpret_cast<const XrBaseInStructure*>(shaped.next)->next;
    }
    std::vector<std::pair<XrBaseInStructure*, const XrBaseInStructure*>> unlinked;
    for (auto* link = const_cast<XrBaseInStructure*>(reinterpret_cast<const XrBaseInStructure*>(shaped.next)); link && link->next;) {
        if (link->next->type == XR_TYPE_VULKAN_SWAPCHAIN_FORMAT_LIST_CREATE_INFO_KHR) {
            unlinked.push_back({link, link->next});
            link->next = link->next->next;
        } else {
            link = const_cast<XrBaseInStructure*>(link->next);
        }
    }
    const XrResult result = g_createSwapchain(session, &shaped, swapchain);
    for (auto it = unlinked.rbegin(); it != unlinked.rend(); ++it) it->first->next = it->second;
    return result;
}

XrResult XRAPI_CALL Layer_xrCreateSwapchain(XrSession session, const XrSwapchainCreateInfo* info, XrSwapchain* swapchain) {
    // On a device whose driver crashes on them, the images are not made for a density map that moves when the runtime was not given the foveation that moves it (density_offset.h).
    const bool offsetFault = info && HasDensityOffsetFault(OnPico());
    gp::ChainWithoutDensityOffset withoutOffset(offsetFault ? info->next : nullptr);
    XrSwapchainCreateInfo still;
    if (offsetFault) {
#ifdef GP_HAS_PHDR
        static std::atomic<bool> driverTold{false};
        if (!driverTold.exchange(true)) dl_iterate_phdr(LogVulkanDriver, nullptr);
#endif
        using Outcome = gp::ChainWithoutDensityOffset::Outcome;
        const bool withheld = g_eyeFoveationWithheld.load();
        const bool removed = withheld && withoutOffset.outcome() == Outcome::kRemoved;
        if (removed) {
            still = *info;
            still.next = withoutOffset.Chain();
            info = &still;
        }
        if (withoutOffset.present()) {
            const char* why = removed ? "the density map does not move: this driver crashes on images made for it"
                              : withoutOffset.outcome() == Outcome::kNotAsked ? "nothing to take off"
                              : !withheld ? "kept, the foveation that follows the eyes is enabled"
                                          : "kept, a structure before it is not known";
            LOGI("swapchain image flags: the game asks 0x%x, the runtime is given 0x%x (%s)", withoutOffset.asked(), removed ? withoutOffset.given() : withoutOffset.asked(), why);
            if (withheld && withoutOffset.outcome() == Outcome::kUnknown) LOGI("swapchain image flags: the structure that is not known is of type %d", (int)withoutOffset.unknownType());
            BeginLaunch(withoutOffset.asked(), removed ? withoutOffset.given() : withoutOffset.asked());
        }
    }
    XrSwapchainCreateInfo fixed;
    XrSwapchainCreateInfo masked;
    // Test file xr_swapchain_usage_clear.txt (a hexadecimal mask): these usages are taken off every swapchain before the runtime sees it, as OVRPort's loader does for 0xdc.
    if (info) {
        const std::string clear = TestFileText("xr_swapchain_usage_clear.txt");
        if (!clear.empty()) {
            const unsigned long long mask = strtoull(clear.c_str(), nullptr, 16);
            if (mask != 0 && (info->usageFlags & mask) != 0) {
                masked = *info;
                masked.usageFlags &= ~(XrSwapchainUsageFlags)mask;
                LOGI("xrCreateSwapchain: usage 0x%llx made 0x%llx (test file, mask 0x%llx)", (unsigned long long)info->usageFlags, (unsigned long long)masked.usageFlags, mask);
                info = &masked;
            }
        }
    }
    if (info && (info->width == 0 || info->height == 0) && g_lastEyeWidth > 0 && g_lastEyeHeight > 0) {
        fixed = *info;
        fixed.width = g_lastEyeWidth;
        fixed.height = g_lastEyeHeight;
        LOGI("xrCreateSwapchain asked for %ux%u; using the eye size %ux%u instead", info->width, info->height, fixed.width, fixed.height);
        info = &fixed;
    }
    // GamePort's own sharpening reads the image back: every color swapchain of a game it runs in gets the transfer source usage, whatever the strength is now (the player may turn it on
    // while the game runs, and a game makes new swapchains while it is off). Left out if the runtime refuses it.
    XrSwapchainCreateInfo withCopy;
    bool copyAdded = false;
    if (info && g_fsr.Attached() && (info->usageFlags & XR_SWAPCHAIN_USAGE_COLOR_ATTACHMENT_BIT) &&
        !(info->usageFlags & (XR_SWAPCHAIN_USAGE_DEPTH_STENCIL_ATTACHMENT_BIT | XR_SWAPCHAIN_USAGE_TRANSFER_SRC_BIT)) && info->sampleCount == 1) {
        withCopy = *info;
        withCopy.usageFlags |= XR_SWAPCHAIN_USAGE_TRANSFER_SRC_BIT;
        copyAdded = true;
    }
    XrResult result = copyAdded ? RuntimeSwapchain(session, &withCopy, swapchain) : RuntimeSwapchain(session, info, swapchain);
    if (copyAdded && XR_FAILED(result)) {
        LOGI("sharpening: the runtime refused the transfer source usage on a swapchain (%d): made without it, so it is not sharpened", (int)result);
        copyAdded = false;
        result = RuntimeSwapchain(session, info, swapchain);
    }
    if (copyAdded && XR_SUCCEEDED(result)) info = &withCopy;
    // A choice above the largest image the runtime announced may be refused by it: the swapchain is then asked for again at that largest size, so the game has an image.
    XrSwapchainCreateInfo clamped;
    const uint32_t runtimeMaxW = g_runtimeMaxWidth.load(), runtimeMaxH = g_runtimeMaxHeight.load();
    if (XR_FAILED(result) && info && swapchain && runtimeMaxW > 0 && runtimeMaxH > 0 && info->arraySize <= 2 && (info->width > runtimeMaxW || info->height > runtimeMaxH)) {
        clamped = *info;
        clamped.width = info->width > runtimeMaxW ? runtimeMaxW : info->width;
        clamped.height = info->height > runtimeMaxH ? runtimeMaxH : info->height;
        const XrResult again = RuntimeSwapchain(session, &clamped, swapchain);
        LOGI("xrCreateSwapchain refused size %ux%u (%d): asked again at the runtime's largest, %ux%u -> %d", info->width, info->height, (int)result, clamped.width, clamped.height, (int)again);
        if (XR_SUCCEEDED(again)) {
            result = again;
            info = &clamped;
        }
    }
    // A runtime may refuse a usage the game asks for out of habit (Pico's: "contains invalid flags" for an input attachment, which Metro Awakening asks for), and the game is
    // then left with no image at all. Only after a refusal, the swapchain is asked for again with fewer usages: first without the input attachment, then also without the
    // copies and the unordered access. What the game really needs (color, depth, sampling) stays.
    XrSwapchainCreateInfo reduced;
    if (XR_FAILED(result) && info && swapchain) {
        constexpr XrSwapchainUsageFlags kInputAttachment = 0x80;
        constexpr XrSwapchainUsageFlags kCopies = 0x04 | 0x08 | 0x10;  // unordered access, transfer source, transfer destination
        const XrSwapchainUsageFlags steps[] = {info->usageFlags & ~kInputAttachment, info->usageFlags & ~(kInputAttachment | kCopies)};
        XrSwapchainUsageFlags last = info->usageFlags;
        for (XrSwapchainUsageFlags usage : steps) {
            if (usage == last || usage == 0) continue;
            last = usage;
            reduced = *info;
            reduced.usageFlags = usage;
            const XrResult again = RuntimeSwapchain(session, &reduced, swapchain);
            LOGI("xrCreateSwapchain refused usage 0x%llx (%d): asked again with 0x%llx -> %d", (unsigned long long)info->usageFlags, (int)result,
                 (unsigned long long)usage, (int)again);
            if (XR_SUCCEEDED(again)) {
                result = again;
                info = &reduced;
                break;
            }
        }
    }
    if (XR_SUCCEEDED(result) && info && swapchain) {
        std::lock_guard<std::mutex> lock(g_mutex);
        g_swapchainSize[*swapchain] = {info->width, info->height};
    }
    if (XR_SUCCEEDED(result) && info && swapchain) g_fsr.NoteSwapchain(*swapchain, *info);
    if (XR_SUCCEEDED(result) && info && swapchain && gp::gpu::OwnDensity()) gp::gpu::density::Swapchain(*swapchain, session, info->arraySize);
    if (XR_SUCCEEDED(result) && info && swapchain) g_frameCounters.Swapchain(NowMs(), info->width, info->height, (int64_t)info->format, info->arraySize, info->sampleCount);
    if (XR_SUCCEEDED(result) && info && info->arraySize == 2 && info->width > 64 && info->height > 64) {
        g_lastEyeWidth = info->width;
        g_lastEyeHeight = info->height;
    }
    if (info) {
        LOGI("xrCreateSwapchain -> %d: usage=0x%llx format=%lld samples=%u size=%ux%u faces=%u array=%u mips=%u flags=0x%llx",
             (int)result, (unsigned long long)info->usageFlags, (long long)info->format, info->sampleCount, info->width, info->height,
             info->faceCount, info->arraySize, info->mipCount, (unsigned long long)info->createFlags);
    }
    return result;
}

PFN_xrCreateFoveationProfileFB g_createFoveationProfile = nullptr;
PFN_xrDestroyFoveationProfileFB g_destroyFoveationProfile = nullptr;
PFN_xrUpdateSwapchainFB g_updateSwapchain = nullptr;

// The foveation the game asks for, followed by GamePort's own density map: a game that turns it off gets a map that draws every pixel.
XrResult XRAPI_CALL Layer_xrCreateFoveationProfileFB(XrSession session, const XrFoveationProfileCreateInfoFB* info, XrFoveationProfileFB* profile) {
    if (!g_createFoveationProfile) return XR_ERROR_FUNCTION_UNSUPPORTED;
    // The player's level (GAMEPORT_XR_FOVEATION, 0 to 3) takes the place of the one the game asks for, on the device's driver as on another.
    int chosen = -1;
    if (const char* said = std::getenv("GAMEPORT_XR_FOVEATION")) {
        const int value = std::atoi(said);
        if (said[0] >= '0' && said[0] <= '9' && value <= 100 && (value <= 3 || value >= 10)) chosen = value;
    }
    XrFoveationProfileCreateInfoFB given{};
    XrFoveationLevelProfileCreateInfoFB levelled{};
    const XrFoveationProfileCreateInfoFB* passed = info;
    if (chosen >= 0 && info && info->next && reinterpret_cast<const XrBaseInStructure*>(info->next)->type == XR_TYPE_FOVEATION_LEVEL_PROFILE_CREATE_INFO_FB) {
        levelled = *reinterpret_cast<const XrFoveationLevelProfileCreateInfoFB*>(info->next);
        levelled.level = static_cast<XrFoveationLevelFB>(chosen <= 3 ? chosen : chosen < 40 ? 1 : chosen < 70 ? 2 : 3);
        levelled.dynamic = XR_FOVEATION_DYNAMIC_DISABLED_FB;
        given = *info;
        given.next = &levelled;
        passed = &given;
    }
    const XrResult result = g_createFoveationProfile(session, passed, profile);
    if (XR_SUCCEEDED(result) && info && profile) {
        for (auto* link = reinterpret_cast<const XrBaseInStructure*>(info->next); link; link = link->next) {
            if (link->type != XR_TYPE_FOVEATION_LEVEL_PROFILE_CREATE_INFO_FB) continue;
            const int level = reinterpret_cast<const XrFoveationLevelProfileCreateInfoFB*>(link)->level;
            // Said at each new level only: a game may make a profile at every frame. GamePort's hook reads this line to tell what the game asks for.
            static std::atomic<int> said{-1};
            if (said.exchange(level) != level) LOGI("foveation level %d asked for by the game", level);
            static std::atomic<int> replaced{-1};
            if (passed != info && replaced.exchange(chosen) != chosen) LOGI("foveation: the player's level %d is given in place of %d", chosen, level);
            if (gp::gpu::OwnDensity()) gp::gpu::density::Profile(*profile, passed == info ? level : chosen);
        }
    }
    return result;
}

XrResult XRAPI_CALL Layer_xrDestroyFoveationProfileFB(XrFoveationProfileFB profile) {
    if (!g_destroyFoveationProfile) return XR_ERROR_FUNCTION_UNSUPPORTED;
    gp::gpu::density::ForgetProfile(profile);
    return g_destroyFoveationProfile(profile);
}

XrResult XRAPI_CALL Layer_xrUpdateSwapchainFB(XrSwapchain swapchain, const XrSwapchainStateBaseHeaderFB* state) {
    if (!g_updateSwapchain) return XR_ERROR_FUNCTION_UNSUPPORTED;
    const XrResult result = g_updateSwapchain(swapchain, state);
    if (XR_SUCCEEDED(result) && state && state->type == XR_TYPE_SWAPCHAIN_STATE_FOVEATION_FB && gp::gpu::OwnDensity()) {
        gp::gpu::density::Update(swapchain, reinterpret_cast<const XrSwapchainStateFoveationFB*>(state)->profile);
    }
    return result;
}

XrResult XRAPI_CALL Layer_xrDestroySwapchain(XrSwapchain swapchain) {
    {
        std::lock_guard<std::mutex> lock(g_mutex);
        g_swapchainSize.erase(swapchain);
        g_shownAreas.erase(swapchain);
        g_pendingReleases.erase(std::remove(g_pendingReleases.begin(), g_pendingReleases.end(), swapchain), g_pendingReleases.end());
    }
    g_fsr.Forget(swapchain);
    gp::gpu::density::Forget(swapchain);
    return g_destroySwapchain(swapchain);
}

PFN_xrEnumerateSwapchainImages g_enumerateSwapchainImages = nullptr;
PFN_xrAcquireSwapchainImage g_acquireSwapchainImage = nullptr;
PFN_xrCreateSession g_createSession = nullptr;
PFN_xrWaitSwapchainImage g_waitSwapchainImage = nullptr;
// Whether this device is one GamePort sharpens itself on (a Pico), set when the session is made.
bool SharpensItself();

XrResult XRAPI_CALL Layer_xrCreateSession(XrInstance instance, const XrSessionCreateInfo* createInfo, XrSession* session) {
    gp::gpu::Install();
    const XrResult result = g_createSession(instance, createInfo, session);
    bool vulkanSession = false;
    for (const auto* link = createInfo ? reinterpret_cast<const XrBaseInStructure*>(createInfo->next) : nullptr; link; link = link->next) {
        if (link->type == XR_TYPE_GRAPHICS_BINDING_VULKAN_KHR) vulkanSession = true;
    }
    if (XR_SUCCEEDED(result) && !vulkanSession) gp::gpu::NoteNoVulkan();
    for (const auto* link = createInfo ? reinterpret_cast<const XrBaseInStructure*>(createInfo->next) : nullptr; XR_SUCCEEDED(result) && link; link = link->next) {
        if (link->type != XR_TYPE_GRAPHICS_BINDING_VULKAN_KHR) continue;
        const auto* binding = reinterpret_cast<const XrGraphicsBindingVulkanKHR*>(link);
        gp::gpu::NoteDevice(binding->instance, binding->physicalDevice);
        if (gp::gpu::OwnDensity()) gp::gpu::density::Bound(*session, *binding, gp::gpu::Loader());
        break;
    }
    if (XR_SUCCEEDED(result) && createInfo && SharpensItself()) {
        bool vulkan = false;
        for (const auto* link = reinterpret_cast<const XrBaseInStructure*>(createInfo->next); link; link = link->next) {
            if (link->type == XR_TYPE_GRAPHICS_BINDING_VULKAN_KHR) {
                const bool ok = g_fsr.Attach(*reinterpret_cast<const XrGraphicsBindingVulkanKHR*>(link), gp::gpu::Loader());
                LOGI("sharpening: the game renders with Vulkan; GamePort's pass is %s", ok ? "ready" : "not available");
                if (ok) RestoreVerdict();
                vulkan = ok;
                break;
            }
        }
        SayUnavailable(!vulkan);
    }
    return result;
}

XrResult XRAPI_CALL Layer_xrEnumerateSwapchainImages(XrSwapchain swapchain, uint32_t capacity, uint32_t* countOut, XrSwapchainImageBaseHeader* images) {
    const XrResult result = g_enumerateSwapchainImages(swapchain, capacity, countOut, images);
    if (XR_SUCCEEDED(result) && images && countOut && images->type == XR_TYPE_SWAPCHAIN_IMAGE_VULKAN_KHR) {
        // With a driver that needs it, the runtime's density map (foveation) is replaced by one made on that driver (gpu_density.h).
        for (uint32_t i = 0; gp::gpu::OwnDensity() && i < *countOut && i < capacity; i++) {
            for (auto* link = reinterpret_cast<XrBaseOutStructure*>(reinterpret_cast<XrSwapchainImageVulkanKHR*>(images)[i].next); link; link = link->next) {
                if (link->type != XR_TYPE_SWAPCHAIN_IMAGE_FOVEATION_VULKAN_FB) continue;
                auto* map = reinterpret_cast<XrSwapchainImageFoveationVulkanFB*>(link);
                if (VkImage own = gp::gpu::density::ImageFor(swapchain, map->width, map->height)) map->image = own;
            }
        }
        g_fsr.NoteImages(swapchain, reinterpret_cast<const XrSwapchainImageVulkanKHR*>(images), *countOut < capacity ? *countOut : capacity);
    }
    return result;
}

XrResult XRAPI_CALL Layer_xrAcquireSwapchainImage(XrSwapchain swapchain, const XrSwapchainImageAcquireInfo* info, uint32_t* index) {
    g_frameCounters.Acquire(NowMs());
    CountFrameCall();
    // An image still held back goes to the runtime before the game takes another: the order the runtime knows.
    FlushPendingReleases(swapchain, true);
    const XrResult result = g_acquireSwapchainImage(swapchain, info, index);
    if (XR_SUCCEEDED(result) && index) g_fsr.NoteAcquire(swapchain, *index);
    return result;
}

// A game may wait for its next image before it acquires again: a release still held back goes first, or the runtime would refuse the wait. Nothing is submitted here.
XrResult XRAPI_CALL Layer_xrWaitSwapchainImage(XrSwapchain swapchain, const XrSwapchainImageWaitInfo* info) {
    FlushPendingReleases(swapchain, false);
    return g_waitSwapchainImage(swapchain, info);
}

// The game is done with the image: it is sharpened here, before the runtime takes it, or its release waits for the end of the frame (the guard decides which).
XrResult XRAPI_CALL Layer_xrReleaseSwapchainImage(XrSwapchain swapchain, const XrSwapchainImageReleaseInfo* info) {
    g_frameCounters.Release(NowMs());
    if (g_fsr.Attached()) {
        const float strength = FsrStrength();
        bool apply, atEnd;
        {
            std::lock_guard<std::mutex> lock(g_guardMutex);
            apply = g_fsrForced.load() || g_guard.Apply();
            // Kept always on, the pass is not stopped; the moment found to suit the game stays the one used.
            atEnd = g_fsrForced.load() ? g_guard.mode() != gp::SharpenGuard::kAtRelease : g_guard.mode() == gp::SharpenGuard::kAtEndFrame;
        }
        if (strength > 0.0f && apply && atEnd) {
            std::lock_guard<std::mutex> lock(g_mutex);
            if (g_shownAreas.count(swapchain)) {
                g_pendingReleases.push_back(swapchain);
                return XR_SUCCESS;
            }
        }
        SharpenNow(swapchain, apply ? strength : 0.0f);
    }
    return g_releaseSwapchainImage(swapchain, info);
}
// Report what the runtime recommends, and never let a view size be zero.
XrResult XRAPI_CALL Layer_xrEnumerateViewConfigurationViews(XrInstance instance, XrSystemId systemId, XrViewConfigurationType type,
                                                            uint32_t capacity, uint32_t* countOut, XrViewConfigurationView* views) {
    // What the game chained behind each view is checked before the runtime follows it (next_chain.h): Pico's walks it to its end.
    for (uint32_t i = 0; views && i < capacity; i++) {
        static std::atomic<bool> told{false};
        if (gp::CutBrokenChain(&views[i]) && !told.exchange(true)) LOGI("view %u: a next of the game's chain led to no structure, the chain ends before it", i);
    }
    XrResult result = g_enumerateViews(instance, systemId, type, capacity, countOut, views);
    if (XR_SUCCEEDED(result) && views && countOut) {
        for (uint32_t i = 0; i < *countOut && i < capacity; i++) {
            // Some games ask at every frame: a line is written the first time a size is seen, not each time (it filled most of the start of the log).
            char line[200];
            snprintf(line, sizeof(line), "view configuration %d view %u: recommended %ux%u, max %ux%u, samples %u/%u", (int)type, i, views[i].recommendedImageRectWidth,
                     views[i].recommendedImageRectHeight, views[i].maxImageRectWidth, views[i].maxImageRectHeight,
                     views[i].recommendedSwapchainSampleCount, views[i].maxSwapchainSampleCount);
            static std::mutex seenMutex;
            static std::set<std::string> seen;
            bool first;
            {
                std::lock_guard<std::mutex> lock(seenMutex);
                first = seen.insert(line).second;
            }
            if (first) LOGI("%s", line);
            if (views[i].recommendedImageRectWidth == 0) views[i].recommendedImageRectWidth = views[i].maxImageRectWidth;
            if (views[i].recommendedImageRectHeight == 0) views[i].recommendedImageRectHeight = views[i].maxImageRectHeight;
            // The image size given to the game is the one the player chose, in pixels (the hook gives the width, and the height when GamePort knows the screen's), or for a test the
            // recommended one times the scale of the file xr_resolution_scale.txt. The maximum the runtime announces is not held to: it accepted a swapchain of 3072 by 3072 in a game
            // while announcing 2560, so only a margin of 4416 a side keeps a choice from asking for the impossible.
            const int chosenSide = ChosenResolutionSide(), chosenHeight = ChosenResolutionHeight();
            const uint32_t recW = views[i].recommendedImageRectWidth, recH = views[i].recommendedImageRectHeight;
            const uint32_t maxW = views[i].maxImageRectWidth, maxH = views[i].maxImageRectHeight;
            const bool chosen = chosenSide > 0 && recW > 0;
            const gp::ImageSize given = chosen ? gp::GivenImageSize(chosenSide, chosenHeight, recW, recH) : gp::ScaledImageSize(ChosenResolutionScale(), recW, recH);
            if (chosen) {
                // The largest image is the choice as well (each side rounded up to a multiple of 4): an engine that multiplies the size by a density of its own and holds the
                // result to the largest (Unreal) draws the chosen size, and no runtime's announced largest cuts the choice short.
                const gp::ImageSize largest = gp::LargestImageForChoice(given);
                views[i].maxImageRectWidth = largest.width;
                views[i].maxImageRectHeight = largest.height;
                g_givenWidth.store(given.width);
                g_givenHeight.store(given.height);
                g_runtimeMaxWidth.store(maxW);
                g_runtimeMaxHeight.store(maxH);
                static std::atomic<bool> told{false};
                if (!told.exchange(true)) {
                    LOGI("the size given to the game is %ux%u, the largest %ux%u (the player's choice); the runtime recommends %ux%u, the largest %ux%u", given.width, given.height,
                         largest.width, largest.height, recW, recH, maxW, maxH);
                }
            } else if (given.width != recW || given.height != recH) {
                static std::atomic<bool> told{false};
                if (!told.exchange(true)) LOGI("the size given to the game is %ux%u instead of %ux%u (a test file)", given.width, given.height, recW, recH);
            }
            views[i].recommendedImageRectWidth = given.width;
            views[i].recommendedImageRectHeight = given.height;
        }
    }
    return result;
}

// Test aid: a game that writes an already gamma-corrected image into a swapchain the runtime made sRGB gets it gamma-corrected a second time by the
// hardware, which can crush a dim scene to black with no error anywhere (the layer, the runtime and the game all do exactly what they were asked). With
// "xr_hide_srgb_formats.txt" present (in the folder above, empty or not, only its presence matters) the sRGB formats are not offered, so the game is left
// to pick a plain one instead.
XrResult XRAPI_CALL Layer_xrEnumerateSwapchainFormats(XrSession session, uint32_t capacity, uint32_t* countOut, int64_t* formats) {
    XrResult result = g_enumerateSwapchainFormats(session, capacity, countOut, formats);
    if (!XR_SUCCEEDED(result) || !countOut) return result;
    FILE* marker = fopen((GamePortFolder() + "xr_hide_srgb_formats.txt").c_str(), "r");
    if (!marker) return result;
    fclose(marker);
    // Only R8G8B8A8_SRGB, the one the game actually picks on this device: hiding every sRGB format at once made it crash instead of falling back to a
    // plain one, so the engine needs at least one of them; this leaves it the others (its own order of preference may still land on another sRGB format).
    auto isSrgb = [](int64_t f) { return f == 43; };
    // First call (capacity 0): report the count without the hidden ones. Second call: the runtime already wrote the full list into formats; compact it
    // in place, dropping the hidden ones, and correct the count handed back.
    if (capacity == 0 || !formats) {
        uint32_t full = 0;
        std::vector<int64_t> probe(*countOut);
        if (*countOut > 0) g_enumerateSwapchainFormats(session, (uint32_t)probe.size(), &full, probe.data());
        uint32_t kept = 0;
        for (int64_t f : probe) if (!isSrgb(f)) kept++;
        *countOut = kept;
        return result;
    }
    uint32_t kept = 0;
    std::string removed;
    for (uint32_t i = 0; i < *countOut; i++) {
        if (isSrgb(formats[i])) { removed += " " + std::to_string(formats[i]); continue; }
        formats[kept++] = formats[i];
    }
    static std::atomic<bool> logged{false};
    if (!removed.empty() && !logged.exchange(true)) LOGI("swapchain formats: sRGB ones not offered (test file present), the game is left with a plain one instead:%s", removed.c_str());
    *countOut = kept;
    return result;
}

// --- Controller emulation -----------------------------------------------------------------------
//
// A game may know no controller profile of the device it runs on: a Steam Frame build knows Valve's, a
// Quest game knows Meta's, a Pico game knows Pico's. Once the game has told the runtime everything it
// knows (right before its action sets are attached), the layer decides, in this order:
//   1. the game has bindings for a profile of this device: nothing to do (the log says how its Steam Frame table compares, when it has one);
//   2. else the game has bindings for the Meta (Touch) controllers: they are translated onto the device;
//   3. else the game has bindings for the Steam Frame's controllers: they are translated onto the device.
// A translation moves each control (a hand and a group: "left:thumbstick", "right:a") onto the device's
// own; the player can override any control per game (GAMEPORT_XR_MAP, filled from GamePort's controller
// page): "left:dpad_up=left:y+left:x;right:menu=left:menu;left:view=none" (a control may go to several, joined by +). The game is told that the profile it
// knows is the active one, so it keeps reading the controllers.
// The device family comes from GamePort (GAMEPORT_XR_FAMILY, from its VrPlatform: "meta" or "pico"), else
// from the runtime's name.

enum class Family { Unknown, Meta, Pico };

const char* const kMetaProfiles[] = {"/interaction_profiles/meta/touch_controller_plus", "/interaction_profiles/facebook/touch_controller_pro",
                                     "/interaction_profiles/oculus/touch_controller"};
const char* const kPicoProfiles[] = {"/interaction_profiles/bytedance/pico4_controller", "/interaction_profiles/bytedance/pico_neo3_controller"};

Family g_family = Family::Unknown;
// Not with another graphics driver: that was never run, and the pass changes the images in a way the runtime may then refuse.
bool SharpensItself() { return g_family == Family::Pico && !gp::gpu::Active(); }
bool OnPico() { return g_family == Family::Pico; }
std::unordered_map<std::string, std::vector<XrActionSuggestedBinding>> g_stash;  // every suggestion of the game, by profile (g_mutex)
std::atomic<bool> g_emulating{false};
std::atomic<bool> g_gameHasBoth{false};  // the game has its own controls for the device's controllers and the Steam Frame's
std::atomic<bool> g_preferFrame{false};  // the player asked for the Steam Frame's controls even when the game has its own for the device (GAMEPORT_XR_PREFER_FRAME)
// The controllers the player chose to present to the game (GAMEPORT_XR_PRESENT): "auto" is the layer's own choice (what it did before the player could choose), "frame" the
// Steam Frame's controls (the same path as GAMEPORT_XR_PREFER_FRAME), "touch" the Touch controls translated onto a Pico's when the game has none of its own for it.
enum class Present { Auto, Frame, Touch };
std::atomic<int> g_present{static_cast<int>(Present::Auto)};
std::string g_usedKind;    // the kind of table a translation succeeded for ("valve" or "touch"), empty when none did (the thread that attaches the game's actions)
std::string g_usedSource;  // and its profile
bool g_defaultTouchFailed = false;  // the Quest's controls were tried by default on a Pico and the runtime refused them: they are not tried again by the fallback below

// Strict: only "auto", "frame" and "touch" count; absent, empty or anything else is "auto" ([unknown] says the value was not empty and not understood).
Present ParsePresent(const char* text, bool* unknown) {
    if (unknown) *unknown = false;
    if (!text || !text[0]) return Present::Auto;
    if (strcmp(text, "auto") == 0) return Present::Auto;
    if (strcmp(text, "frame") == 0) return Present::Frame;
    if (strcmp(text, "touch") == 0) return Present::Touch;
    if (unknown) *unknown = true;
    return Present::Auto;
}

const char* PresentName(Present present) { return present == Present::Frame ? "frame" : present == Present::Touch ? "touch" : "auto"; }

// The strings the game gave xrStringToPath for interaction profiles: a runtime may not give a profile it does not know back (g_namesMutex).
std::mutex g_namesMutex;
std::unordered_map<XrPath, std::string> g_pathNames;
XrPath g_emulatedSourcePath = XR_NULL_PATH;  // the profile the game knows and is told is active
std::string g_toldName;                      // and its name, for the log and the report (g_mutex)
std::unordered_map<std::string, XrPath> g_profileHandles;  // by profile name, the handle the game itself used for it (g_mutex)

std::string PathText(XrInstance instance, XrPath path) {
    char text[XR_MAX_PATH_LENGTH] = {0};
    uint32_t written = 0;
    if (g_pathToString && path != XR_NULL_PATH) g_pathToString(instance, path, sizeof(text), &written, text);
    if (text[0] == 0 && path != XR_NULL_PATH) {
        std::lock_guard<std::mutex> lock(g_namesMutex);
        auto known = g_pathNames.find(path);
        if (known != g_pathNames.end()) return known->second;
    }
    return text;
}

std::string Lower(std::string text) {
    for (auto& c : text) c = (char)tolower((unsigned char)c);
    return text;
}

bool IsNativeProfile(const std::string& profile) {
    if (g_family == Family::Meta) return profile.find("touch_controller") != std::string::npos;
    if (g_family == Family::Pico) return profile.find("pico") != std::string::npos;
    return false;
}

struct Control { std::string hand, group, sub; bool palm = false; };  // palm: the game's grip_surface/pose, taken for a palm pose

bool ParseInput(const std::string& path, Control& out) {
    for (const char* hand : {"left", "right"}) {
        const std::string prefix = std::string("/user/hand/") + hand + "/input/";
        if (path.compare(0, prefix.size(), prefix) != 0) continue;
        const std::string rest = path.substr(prefix.size());
        const size_t slash = rest.find('/');
        out.hand = hand;
        out.group = rest.substr(0, slash);
        out.sub = slash == std::string::npos ? "" : rest.substr(slash + 1);
        // The Steam Frame's controllers also give the pose of the surface of the grip, which a game that follows the palm (Unity's palm pose) binds to an action of its own: a Meta or
        // Pico controller has no such pose, and its grip pose is the nearest one. Taken for it, the pose is a pose like the others (not a control to share out) and is not left
        // without a binding, which left such a game's hands where they started.
        // A test file (xr_palm_pose_off.txt, read once) puts the earlier behaviour back, to tell this change from another when a game's controls are in doubt.
        static const bool kept = !TestFileText("xr_palm_pose_off.txt").empty();
        if (!kept && out.group == "grip_surface" && out.sub == "pose") {
            out.group = "grip";
            out.palm = true;
        }
        return true;
    }
    return false;
}

// Meta and Pico controllers share this layout: trigger, grip, joystick, thumb rest, X/Y and menu on the
// left, A/B on the right.
bool DeviceHasGroup(const std::string& hand, const std::string& group) { return gp::DeviceHasControl(hand, group); }

// The sub-input the device offers for a source sub-input: true with [out] set ("" meaning the group
// itself, as the joystick's two-axis value has no sub-input), or false when it has nothing for it.
bool DeviceSub(const std::string& group, const std::string& sub, std::string& out) { return gp::DeviceSubFor(group, sub, g_family == Family::Pico, out); }

bool IsValveProfile(const std::string& profile) { return profile.find("valve/frame_controller") != std::string::npos; }

// The controls ("hand:group") the game binds in [bindings], the poses left out.
std::vector<std::string> ControlsOf(XrInstance instance, const std::vector<XrActionSuggestedBinding>& bindings) {
    std::vector<std::string> keys;
    for (const XrActionSuggestedBinding& binding : bindings) {
        Control control;
        if (!ParseInput(PathText(instance, binding.binding), control) || control.group == "grip" || control.group == "aim") continue;
        const std::string key = control.hand + ":" + control.group;
        if (std::find(keys.begin(), keys.end(), key) == keys.end()) keys.push_back(key);
    }
    return keys;
}

// The folder GamePort reads what the layer leaves for it: the game's own files folder, "gameport" in it.
std::string GamePortFolder() {
    char cmd[256] = {0};
    FILE* in = fopen("/proc/self/cmdline", "r");
    if (!in) return "";
    size_t n = fread(cmd, 1, sizeof(cmd) - 1, in);
    fclose(in);
    cmd[n] = 0;
    return std::string("/storage/emulated/0/Android/data/") + cmd + "/files/gameport/";
}

// Test aid: the extensions named in "xr_hide_extensions.txt" (in the folder above, separated by commas or lines) are not passed on to the runtime, to find which optional extension a
// game's black screen depends on.
std::set<std::string> HiddenExtensions() {
    std::set<std::string> names;
    FILE* in = fopen((GamePortFolder() + "xr_hide_extensions.txt").c_str(), "r");
    if (!in) return names;
    std::string name;
    int c;
    while ((c = fgetc(in)) != EOF) {
        if (c == ',' || c == '\n' || c == '\r' || c == ' ' || c == ';') {
            if (!name.empty()) names.insert(name);
            name.clear();
        } else {
            name += (char)c;
        }
    }
    if (!name.empty()) names.insert(name);
    fclose(in);
    return names;
}

std::atomic<uint32_t> g_actionPolls{0};
std::atomic<uint32_t> g_actionActive{0};
std::atomic<int64_t> g_firstPollMs{0};
std::atomic<bool> g_silentChecked{false};
std::atomic<bool> g_silentMarked{false};

// Counts what the runtime answers when the game asks for the state of its actions. A game whose actions are all inactive after half a minute cannot hear the
// controllers: a marker is left for GamePort (and taken back if an action ever becomes active).
void NoteActionAnswer(bool active) {
    const int64_t now = std::chrono::duration_cast<std::chrono::milliseconds>(std::chrono::steady_clock::now().time_since_epoch()).count();
    int64_t zero = 0;
    g_firstPollMs.compare_exchange_strong(zero, now);
    const uint32_t polls = g_actionPolls.fetch_add(1) + 1;
    const uint32_t actives = active ? g_actionActive.fetch_add(1) + 1 : g_actionActive.load();
    if (active && g_silentMarked.exchange(false)) {
        LOGI("an action of the game became active: the marker that the game cannot hear the controllers is taken back");
        remove((GamePortFolder() + "xr_silent.txt").c_str());
    remove((GamePortFolder() + "xr_stage_fallback.txt").c_str());
    }
    const int64_t elapsed = now - g_firstPollMs.load();
    if (!g_silentChecked.load() && elapsed >= 30000 && !g_silentChecked.exchange(true)) {
        const bool silent = gp::ActionsLookSilent(polls, actives, elapsed);
        LOGI("input check after %lld s: %u answers about the game's actions, %u active%s", (long long)(elapsed / 1000), polls, actives,
             silent ? ": none, the game cannot hear the controllers" : "");
        if (silent) {
            FILE* out = fopen((GamePortFolder() + "xr_silent.txt").c_str(), "w");
            if (out) {
                fputs("1\n", out);
                fclose(out);
                g_silentMarked.store(true);
            }
        }
    }
}

// What each action of the game answered, kept for the report (see action_trace.h): written to xr_actions.txt about every 10 seconds, and when the instance goes. It only counts what the
// runtime answered: nothing the game is told is changed.
gp::ActionTrace g_actionTrace;
std::atomic<int64_t> g_actionsWrittenMs{0};
void (*g_writeActionsText)(const std::string&) = nullptr;  // test seam: where the text goes instead of the file, when set
bool WriteFileAtomically(const std::string& path, const std::string& text);

void WriteActionsText() {
    const std::string text = g_actionTrace.Format();
    if (g_writeActionsText) {
        g_writeActionsText(text);
        return;
    }
    const std::string folder = GamePortFolder();
    if (!folder.empty()) WriteFileAtomically(folder + "xr_actions.txt", text);
}

// The tables in the order their bindings are written in the report: the table in use, then the device's own (set when the game attaches its actions, g_mutex).
std::vector<std::string> g_tablesFirst;
void (*g_writeTablesText)(const std::string&) = nullptr;  // test seams: where the texts go instead of the files, when set
void (*g_writeUsageText)(const std::string&) = nullptr;

// How an action is written in controller-usage.txt: its id in controller-tables.txt and its name ("a17|leftappmenu").
std::string UsageLabel(uint64_t action) {
    std::string id = g_tables.ActionId(action), name = g_tables.ActionName(action);
    if (name.empty()) {
        std::lock_guard<std::mutex> lock(g_actionNamesMutex);
        auto known = g_actionNames.find(action);
        if (known != g_actionNames.end()) name = gp::ReportField(known->second, 64);
    }
    return (id.empty() ? std::string("?") : id) + "|" + (name.empty() ? std::string("?") : name);
}

// Writes controller-usage (and controller-tables when they changed, or when [tablesToo]) for the hook, whole or not at all.
void WriteControllerFiles(bool tablesToo) {
    const std::string folder = GamePortFolder();
    if (g_tablesDirty.exchange(false) || tablesToo) {
        std::vector<std::string> first;
        {
            std::lock_guard<std::mutex> lock(g_mutex);
            first = g_tablesFirst;
        }
        const std::string text = g_tables.Format(first);
        if (g_writeTablesText) g_writeTablesText(text);
        else if (!folder.empty()) WriteFileAtomically(folder + "xr_controller_tables.txt", text);
    }
    const std::string usage = g_usage.Format(UsageLabel);
    if (g_writeUsageText) g_writeUsageText(usage);
    else if (!folder.empty()) WriteFileAtomically(folder + "xr_controller_usage.txt", usage);
}

// One answer about an action: [value] for the old table (a stick by its larger axis), [x] and [y] for the new one.
void NoteActionState(XrAction action, char kind, bool active, float value, float x, float y) {
    g_actionTrace.Note((uint64_t)action, kind, active, value);
    const int64_t now = std::chrono::duration_cast<std::chrono::milliseconds>(std::chrono::steady_clock::now().time_since_epoch()).count();
    g_usage.Note((uint64_t)action, kind, active, x, y, now);
    int64_t last = g_actionsWrittenMs.load();
    if (last == 0) {
        g_actionsWrittenMs.compare_exchange_strong(last, now);
        return;
    }
    if (now - last >= 10000 && g_actionsWrittenMs.compare_exchange_strong(last, now)) {
        WriteActionsText();
        WriteControllerFiles(false);
    }
}

// The hand a subaction path names ("left", "right", "-" for none or another path), remembered by path so that a boolean read costs no call to the runtime after the first one.
static std::string HoldHandOf(XrPath path) {
    if (path == XR_NULL_PATH || g_instance == XR_NULL_HANDLE) return "-";
    static std::mutex mutex;
    static std::unordered_map<XrPath, std::string> known;
    {
        std::lock_guard<std::mutex> lock(mutex);
        auto found = known.find(path);
        if (found != known.end()) return found->second;
    }
    const std::string text = PathText(g_instance, path);
    const std::string hand = text.compare(0, 11, "/user/hand/") == 0 ? text.substr(11) : "-";
    std::lock_guard<std::mutex> lock(mutex);
    if (known.size() < 64) known[path] = hand;
    return hand;
}

// The buttons the layer moved to the other hand than the game's control (see cross_hand.h), for each game action: the hand the game's control is on, and the layer's action
// that hears the device's button. When the layer could not make its action (a runtime without the functions), the button stays bound to the game's action, and [to] is
// the hand it went to, whose answer is then read for the game's hand as before.
struct CrossMove {
    std::string fromHand;
    XrAction moved;
    XrPath to;
};
std::mutex g_crossMutex;
std::map<uint64_t, std::vector<CrossMove>> g_crossHand;
std::atomic<bool> g_anyCross{false};
std::atomic<int> g_crossTold{0};
// The layer's own set and its on/off actions, one for each device path a button was moved to (g_crossMutex). Made before the game attaches its sets, attached with them.
XrActionSet g_movedSet = XR_NULL_HANDLE;
std::map<std::string, XrAction> g_movedActions;
std::atomic<bool> g_movedReady{false};
// Set when the runtime refused to attach the layer's set: the buttons are then bound to the game's actions, as before the layer had its own.
std::atomic<bool> g_movedOff{false};
// Set when the game gives one of its sets a priority: the runtime could then silence, on a shared button, the game's set or the layer's, so the buttons stay with the game's actions.
std::atomic<bool> g_setPriorities{false};
// What the layer knows of each game action: its set, whether it is an on/off action, and whether the game made it for each hand apart (both hands named) (g_crossMutex).
struct ActionKind {
    uint64_t set;
    bool isBool;
    bool bothHands;
};
std::unordered_map<uint64_t, ActionKind> g_actionKinds;
// The sets the game made active at its last sync, with the hand it named for each (g_crossMutex).
gp::ActiveSets g_activeSets;

bool IsBoolAction(uint64_t action) {
    std::lock_guard<std::mutex> lock(g_crossMutex);
    auto found = g_actionKinds.find(action);
    return found != g_actionKinds.end() && found->second.isBool;
}

// The actions of [bindings] the game made for each hand apart, for the rule on copies (DropCopies in controller_allocation.h).
std::set<unsigned long long> HandedActions(const std::vector<XrActionSuggestedBinding>& bindings) {
    std::set<unsigned long long> handed;
    std::lock_guard<std::mutex> lock(g_crossMutex);
    for (const XrActionSuggestedBinding& binding : bindings) {
        auto found = g_actionKinds.find((uint64_t)binding.action);
        if (found != g_actionKinds.end() && found->second.bothHands) handed.insert((unsigned long long)binding.action);
    }
    return handed;
}

// The layer's action that hears the device's button [path], made the first time in the layer's own set. XR_NULL_HANDLE when it cannot be made (the button is then bound to
// the game's action, as before).
XrAction MovedActionFor(XrInstance instance, const std::string& path) {
    if (g_movedOff.load() || g_setPriorities.load()) return XR_NULL_HANDLE;
    std::lock_guard<std::mutex> lock(g_crossMutex);
    auto found = g_movedActions.find(path);
    if (found != g_movedActions.end()) return found->second;
    static bool setRefused = false;
    // Nothing can be added to a set once it is attached.
    if (!g_createActionSet || !g_createAction || g_movedReady.load() || setRefused || g_movedActions.size() >= 64) return XR_NULL_HANDLE;
    if (g_movedSet == XR_NULL_HANDLE) {
        XrActionSetCreateInfo setInfo{XR_TYPE_ACTION_SET_CREATE_INFO};
        strcpy(setInfo.actionSetName, "gpmoved");
        strcpy(setInfo.localizedActionSetName, "GamePort moved buttons");
        if (XR_FAILED(g_createActionSet(instance, &setInfo, &g_movedSet))) {
            g_movedSet = XR_NULL_HANDLE;
            setRefused = true;
            LOGI("moved buttons: the runtime refused the layer's action set, they stay bound to the game's actions");
            return XR_NULL_HANDLE;
        }
    }
    XrActionCreateInfo info{XR_TYPE_ACTION_CREATE_INFO};
    snprintf(info.actionName, sizeof(info.actionName), "m%02d", (int)g_movedActions.size());
    snprintf(info.localizedActionName, sizeof(info.localizedActionName), "%s", path.c_str());
    info.actionType = XR_ACTION_TYPE_BOOLEAN_INPUT;
    XrAction action = XR_NULL_HANDLE;
    if (XR_FAILED(g_createAction(g_movedSet, &info, &action))) return XR_NULL_HANDLE;
    g_movedActions[path] = action;
    return action;
}

// The action a binding is given to the runtime with: the layer's action for a button of an on/off action moved to the other hand, the game's own for any other.
XrAction RoutedAction(XrInstance instance, const XrActionSuggestedBinding& binding, bool crossHand) {
    if (!gp::RoutesThroughLayer(IsBoolAction((uint64_t)binding.action), crossHand)) return binding.action;
    const XrAction moved = MovedActionFor(instance, PathText(instance, binding.binding));
    return moved != XR_NULL_HANDLE ? moved : binding.action;
}

// Adds [binding] to [table] unless it is already there: a path the game binds on its own hand and a button moved there from the other hand can meet in one action.
void AddOnce(std::vector<XrActionSuggestedBinding>& table, const XrActionSuggestedBinding& binding) {
    for (const XrActionSuggestedBinding& have : table) if (have.action == binding.action && have.binding == binding.binding) return;
    table.push_back(binding);
}

// Remembers that the game's [action], whose control is on [fromHand], hears the device's button at [devicePath] through [routed] (the layer's action, or the game's own when
// none could be made). Called with g_crossMutex held.
void NoteMoveLocked(XrInstance instance, uint64_t action, const std::string& fromHand, XrAction routed, const std::string& devicePath) {
    if (fromHand != "left" && fromHand != "right") return;
    CrossMove move{fromHand, XR_NULL_HANDLE, XR_NULL_PATH};
    if ((uint64_t)routed != action) {
        move.moved = routed;
    } else {
        const size_t input = devicePath.find("/input/");
        if (input == std::string::npos || XR_FAILED(g_stringToPath(instance, devicePath.substr(0, input).c_str(), &move.to))) return;
    }
    auto& list = g_crossHand[action];
    for (const CrossMove& have : list) if (have.fromHand == move.fromHand && have.moved == move.moved && have.to == move.to) return;
    list.push_back(move);
    g_anyCross.store(true);
}

// An on/off action asked for the hand its control was on (or for no hand), when the layer moved that control to the other hand: the moved button's answer counts too (see
// cross_hand.h). Nothing is kept between calls: the answers are the runtime's own, put together.
void MergeCrossHand(XrSession session, const XrActionStateGetInfo* info, XrActionStateBoolean* state) {
    const std::string asked = info->subactionPath == XR_NULL_PATH ? "" : HoldHandOf(info->subactionPath);
    std::vector<CrossMove> moves;
    {
        std::lock_guard<std::mutex> lock(g_crossMutex);
        auto found = g_crossHand.find((uint64_t)info->action);
        if (found == g_crossHand.end()) return;
        auto kind = g_actionKinds.find((uint64_t)info->action);
        for (const CrossMove& move : found->second) {
            if (!gp::MovedAnswersFor(asked, move.fromHand)) continue;
            // A button still bound to the game's action is already in the runtime's answer for no hand.
            if (move.moved == XR_NULL_HANDLE && asked.empty()) continue;
            // The layer's own set is always active: its button is heard only while the game's set of the action is active for that hand.
            if (move.moved != XR_NULL_HANDLE && (kind == g_actionKinds.end() || !gp::SetActiveFor(g_activeSets, kind->second.set, move.fromHand))) continue;
            moves.push_back(move);
        }
    }
    for (const CrossMove& move : moves) {
        XrActionStateGetInfo moved = *info;
        if (move.moved != XR_NULL_HANDLE) {
            if (!g_movedReady.load()) continue;
            moved.action = move.moved;
            moved.subactionPath = XR_NULL_PATH;
        } else {
            moved.subactionPath = move.to;
        }
        XrActionStateBoolean other{XR_TYPE_ACTION_STATE_BOOLEAN};
        if (XR_FAILED(g_getActionBoolean(session, &moved, &other)) || other.isActive != XR_TRUE) continue;
        const bool wasPressed = state->isActive == XR_TRUE && state->currentState == XR_TRUE;
        if (!gp::WholeAnswerCounts(wasPressed, true, other.currentState == XR_TRUE) && !(other.changedSinceLastSync == XR_TRUE && other.currentState == XR_FALSE)) {
            // A moved button that is the action's only control for this hand still makes the action active, released.
            if (move.moved != XR_NULL_HANDLE && state->isActive != XR_TRUE) {
                state->isActive = XR_TRUE;
                state->currentState = XR_FALSE;
                state->changedSinceLastSync = XR_FALSE;
                state->lastChangeTime = other.lastChangeTime;
            }
            continue;
        }
        // The moved button's answer is put with the asked one: pressed if either is, changed if either changed, the latest change time.
        const bool pressed = wasPressed || other.currentState == XR_TRUE;
        const bool changed = state->changedSinceLastSync == XR_TRUE || other.changedSinceLastSync == XR_TRUE;
        state->isActive = XR_TRUE;
        state->currentState = pressed ? XR_TRUE : XR_FALSE;
        state->changedSinceLastSync = changed ? XR_TRUE : XR_FALSE;
        if (other.lastChangeTime > state->lastChangeTime) state->lastChangeTime = other.lastChangeTime;
        if (g_crossTold.fetch_add(1) < 5) LOGI("a button moved to the other hand answered for the hand the game bound it on (action %llu)", (unsigned long long)info->action);
    }
}

XrResult XRAPI_CALL Layer_xrGetActionStateBoolean(XrSession session, const XrActionStateGetInfo* info, XrActionStateBoolean* state) {
    XrResult result = g_getActionBoolean(session, info, state);
    if (XR_SUCCEEDED(result) && info && state && g_anyCross.load()) MergeCrossHand(session, info, state);
    if (XR_SUCCEEDED(result) && state) {
        NoteActionAnswer(state->isActive == XR_TRUE);
        if (info) {
            const float value = state->currentState == XR_TRUE ? 1.0f : 0.0f;
            NoteActionState(info->action, 'b', state->isActive == XR_TRUE, value, value, 0.0f);
            // How long it stays pressed, for the hand the game asked for.
            g_usage.NoteHold((uint64_t)info->action, HoldHandOf(info->subactionPath), state->isActive == XR_TRUE && state->currentState == XR_TRUE,
                             std::chrono::duration_cast<std::chrono::milliseconds>(std::chrono::steady_clock::now().time_since_epoch()).count());
        }
    }
    return result;
}

XrResult XRAPI_CALL Layer_xrGetActionStateFloat(XrSession session, const XrActionStateGetInfo* info, XrActionStateFloat* state) {
    XrResult result = g_getActionFloat(session, info, state);
    if (XR_SUCCEEDED(result) && state) {
        NoteActionAnswer(state->isActive == XR_TRUE);
        if (info) NoteActionState(info->action, 'f', state->isActive == XR_TRUE, state->currentState, state->currentState, 0.0f);
    }
    return result;
}

// Not counted among the answers of the silent check, which was written before this one existed (a stick alone does not say the controllers are heard): only kept for the report.
XrResult XRAPI_CALL Layer_xrGetActionStateVector2f(XrSession session, const XrActionStateGetInfo* info, XrActionStateVector2f* state) {
    XrResult result = g_getActionVector2(session, info, state);
    if (XR_SUCCEEDED(result) && state && info) {
        NoteActionState(info->action, 'v', state->isActive == XR_TRUE, std::max(std::fabs(state->currentState.x), std::fabs(state->currentState.y)), state->currentState.x,
                        state->currentState.y);
    }
    return result;
}

// "left" or "right" (or the short form of another path) for a subaction path, kept once per path: a pose is asked for every frame.
std::string HandOf(XrPath path) {
    if (path == XR_NULL_PATH) return "";
    static std::mutex mutex;
    static std::unordered_map<XrPath, std::string> known;
    {
        std::lock_guard<std::mutex> lock(mutex);
        auto found = known.find(path);
        if (found != known.end()) return found->second;
    }
    const std::string text = gp::ReportPath(PathText(g_instance, path));
    std::lock_guard<std::mutex> lock(mutex);
    if (known.size() < 64) known[path] = text;
    return text;
}

// The poses of the controllers, for the report: whether the game's pose actions are bound (active), and, through the spaces made from them (see Layer_xrLocateSpace),
// whether the runtime gives them a place. Nothing is changed.
PFN_xrGetActionStatePose g_getActionPose = nullptr;
PFN_xrCreateActionSpace g_createActionSpace = nullptr;

void PalmStateGuard(XrSession session, const XrActionStateGetInfo* info, XrActionStatePose* state);
void PalmNoteSpace(XrSpace space, XrAction action, const std::string& hand);

XrResult XRAPI_CALL Layer_xrGetActionStatePose(XrSession session, const XrActionStateGetInfo* info, XrActionStatePose* state) {
    if (!g_getActionPose) return XR_ERROR_FUNCTION_UNSUPPORTED;
    XrResult result = g_getActionPose(session, info, state);
    if (XR_SUCCEEDED(result) && info && state) PalmStateGuard(session, info, state);
    if (XR_SUCCEEDED(result) && info && state) g_usage.NotePose((uint64_t)info->action, HandOf(info->subactionPath), state->isActive == XR_TRUE, NowMs());
    return result;
}

XrResult XRAPI_CALL Layer_xrCreateActionSpace(XrSession session, const XrActionSpaceCreateInfo* info, XrSpace* space) {
    if (!g_createActionSpace) return XR_ERROR_FUNCTION_UNSUPPORTED;
    XrResult result = g_createActionSpace(session, info, space);
    if (XR_SUCCEEDED(result) && info && space) g_usage.Space((uint64_t)*space, (uint64_t)info->action, HandOf(info->subactionPath));
    if (XR_SUCCEEDED(result) && info && space) PalmNoteSpace(*space, info->action, HandOf(info->subactionPath));
    return result;
}

// ---- The palm pose of a game that follows the hand ----------------------------------------------------------------------------------------------------------------------------------
// A game made for the Steam Frame binds its palm pose action (Unity's "palmpose") to the Frame's grip_surface/pose, which a Meta or Pico controller has no path for under that name.
// The layer gives the action the nearest pose the device accepts, trying in turn palm_ext/pose (XR_EXT_palm_pose, the palm's pose, the one the game means), the device's own
// grip_surface/pose, and last the grip pose (palm_tilt.h, ChoosePalmPath); a trial binding tells which the device accepts, and a game that never asks for the palm is not touched.
// Everything here is optional:
//   - a test file xr_palm_pose_off.txt turns it all off (the Frame's pose is then left without a binding, as before it existed), xr_palm_path.txt ("palm", "surface" or "grip") forces the
//     pose bound, xr_palm_tilt.txt ("pitch,yaw,roll", degrees) forces the player's tilt;
//   - the player's tilt (GAMEPORT_XR_HAND_TILT, which the hook updates while the game runs) is applied only to the spaces made from the palm action, in the grip's own frame; none, or a value
//     that cannot be read, or a tilt of zero, leaves the pose bit for bit as the runtime gave it;
//   - when the pose bound is not the grip pose and the runtime still gives no place for it, the game's own grip pose is given in its stead, so a path the device accepts but does not serve
//     can never leave the hands where they started (the state of the action is made active in the same way).
struct PalmSpaceInfo { std::string hand; };
std::mutex g_palmMutex;
std::set<uint64_t> g_palmActions;                          // the game's actions bound to a palm pose (g_palmMutex)
std::set<uint64_t> g_gripActions;                          // the game's own grip pose actions (g_palmMutex)
std::unordered_map<uint64_t, PalmSpaceInfo> g_palmSpaces;  // spaces made from a palm action (g_palmMutex)
std::map<std::string, uint64_t> g_gripSpaceOfHand;         // a space of the game's own grip pose, by hand (g_palmMutex)
std::map<std::string, uint64_t> g_gripActionOfHand;        // and its action (g_palmMutex)
std::atomic<bool> g_gameHasPalm{false};                    // the game binds grip_surface/pose: told to GamePort as "palm=1" in xr_controls.txt
std::atomic<int> g_palmPath{(int)gp::PalmPath::Grip};      // the pose the palm action is bound to
std::atomic<bool> g_palmGuard{false};                      // the pose bound is not the grip pose: what the runtime serves is watched

// The tilt the player chose, read again every half second (the hook changes the environment while the game runs): the test file first, else GAMEPORT_XR_HAND_TILT. Anything that cannot be
// read is no tilt.
gp::Tilt CurrentTilt() {
    static std::mutex mutex;
    static gp::Tilt tilt;
    static std::atomic<int64_t> readAt{-1000000};
    static std::atomic<float> shown[3];  // the tilt as last read, for the calls that come between two readings (no lock for them)
    static std::string told = "0.0,0.0,0.0";
    const int64_t now = NowMs();
    if (now - readAt.load(std::memory_order_relaxed) < 500) {
        gp::Tilt fast;
        fast.pitch = shown[0].load(std::memory_order_relaxed);
        fast.yaw = shown[1].load(std::memory_order_relaxed);
        fast.roll = shown[2].load(std::memory_order_relaxed);
        return fast;
    }
    std::lock_guard<std::mutex> lock(mutex);
    if (now - readAt.load() < 500) return tilt;
    readAt.store(now);
    gp::Tilt read;
    std::string text = TestFileText("xr_palm_tilt.txt");
    if (text.empty()) {
        const char* chosen = getenv("GAMEPORT_XR_HAND_TILT");
        if (chosen) text = std::string(chosen, strnlen(chosen, 200));
    }
    if (!text.empty() && !gp::ParseTilt(text.c_str(), read)) {
        read = gp::Tilt{};
        static std::atomic<int> refused{0};
        if (refused.fetch_add(1) < 3) LOGI("palm pose: the tilt '%.40s' is not understood, no tilt is applied", text.c_str());
    }
    tilt = read;
    shown[0].store(tilt.pitch);
    shown[1].store(tilt.yaw);
    shown[2].store(tilt.roll);
    const std::string now_text = gp::FormatTilt(tilt);
    if (now_text != told) {
        told = now_text;
        LOGI("palm pose: the hand tilt is now %s (pitch, yaw, roll in degrees)", now_text.c_str());
    }
    return tilt;
}

// The measure of the palm space in the game's grip space, for each hand: about ten seconds of samples, then one line for the usage file ("palm|hand=...").
struct PalmProbe {
    gp::RotationMean mean;
    int64_t firstMs = -1, lastMs = -1, palmSeenMs = -1;
    bool done = false;
};
std::map<std::string, PalmProbe> g_palmProbes;  // by hand (g_palmMutex)
int64_t g_palmMeasureMs = 10000;  // how long a hand is measured, the gap between two samples and the least number of samples (variables so that a host test does not wait)
int64_t g_palmSampleGapMs = 100;
int g_palmMinSamples = 20;

void WriteControllerFiles(bool tablesToo);

// One sample of the palm space in the grip space of the same hand, and the line when the time is up. Called with g_palmMutex held; [gripSpace] 0 when the game has none.
void PalmMeasure(const std::string& hand, uint64_t palmSpace, uint64_t gripSpace, XrTime time) {
    if (hand.empty()) return;
    PalmProbe& probe = g_palmProbes[hand];
    if (probe.done) return;
    const int64_t now = NowMs();
    if (probe.palmSeenMs < 0) probe.palmSeenMs = now;
    std::string line;
    if (gripSpace != 0 && now - probe.lastMs >= g_palmSampleGapMs) {
        probe.lastMs = now;
        XrSpaceLocation relative{XR_TYPE_SPACE_LOCATION};
        if (XR_SUCCEEDED(g_locateSpace(reinterpret_cast<XrSpace>(palmSpace), reinterpret_cast<XrSpace>(gripSpace), time, &relative)) && (relative.locationFlags & XR_SPACE_LOCATION_ORIENTATION_VALID_BIT)) {
            probe.mean.Add({relative.pose.orientation.x, relative.pose.orientation.y, relative.pose.orientation.z, relative.pose.orientation.w});
            if (probe.firstMs < 0) probe.firstMs = now;
        }
    }
    const bool measured = probe.firstMs >= 0 && now - probe.firstMs >= g_palmMeasureMs && probe.mean.Count() >= g_palmMinSamples;
    const bool noGrip = gripSpace == 0 && now - probe.palmSeenMs >= g_palmMeasureMs;
    if (!measured && !noGrip) return;
    probe.done = true;
    const char* bound = gp::PalmPathName((gp::PalmPath)g_palmPath.load());
    if (measured) {
        const gp::Quat q = probe.mean.Mean();
        const gp::Tilt angles = gp::ToTilt(q);
        char text[256];
        snprintf(text, sizeof(text), "bound=%s|n=%d|pitch=%.1f|yaw=%.1f|roll=%.1f|q=%.4f,%.4f,%.4f,%.4f", bound, probe.mean.Count(), (double)angles.pitch, (double)angles.yaw, (double)angles.roll,
                 (double)q.x, (double)q.y, (double)q.z, (double)q.w);
        line = text;
    } else {
        line = std::string("bound=") + bound + "|n=0|reason=no_grip_space";
    }
    LOGI("palm pose, %s hand: %s", hand.c_str(), line.c_str());
    g_usage.NotePalm(hand, line);
    g_tablesDirty.store(true);
}

void ForgetPalmSpace(XrSpace space) {
    if (g_palmSpaceCount.load() == 0 && !g_gameHasPalm.load()) return;
    std::lock_guard<std::mutex> lock(g_palmMutex);
    if (g_palmSpaces.erase((uint64_t)space) > 0) g_palmSpaceCount.store((int)g_palmSpaces.size());
    for (auto it = g_gripSpaceOfHand.begin(); it != g_gripSpaceOfHand.end();) it = it->second == (uint64_t)space ? g_gripSpaceOfHand.erase(it) : std::next(it);
}

void PalmNoteSpace(XrSpace space, XrAction action, const std::string& hand) {
    if (!g_gameHasPalm.load()) return;
    std::lock_guard<std::mutex> lock(g_palmMutex);
    const uint64_t key = (uint64_t)action;
    if (g_palmActions.count(key)) {
        g_palmSpaces[(uint64_t)space] = PalmSpaceInfo{hand};
        g_palmSpaceCount.store((int)g_palmSpaces.size());
        LOGI("palm pose: a space for the %s hand was made from the palm action", hand.empty() ? "unnamed" : hand.c_str());
    } else if (g_gripActions.count(key) && !hand.empty() && !g_gripSpaceOfHand.count(hand)) {
        g_gripSpaceOfHand[hand] = (uint64_t)space;
        g_gripActionOfHand[hand] = key;
    }
}

// The answer for a palm space: the pose of the device's palm (or grip), turned by the player's tilt. Returns whether the pose was changed.
bool PalmFix(XrSpace space, XrSpace baseSpace, XrTime time, XrSpaceLocationFlags* flags, XrPosef* pose) {
    if (!flags || !pose) return false;
    uint64_t gripSpace = 0;
    std::string hand;
    {
        std::lock_guard<std::mutex> lock(g_palmMutex);
        auto known = g_palmSpaces.find((uint64_t)space);
        if (known == g_palmSpaces.end()) return false;
        hand = known->second.hand;
        auto grip = g_gripSpaceOfHand.find(hand);
        if (grip != g_gripSpaceOfHand.end()) gripSpace = grip->second;
        const bool viaGrip = g_palmPath.load() == (int)gp::PalmPath::Grip;
        // A pose bound to the palm that the runtime does not serve: the game's own grip pose is given in its place.
        if (!viaGrip && !(*flags & XR_SPACE_LOCATION_ORIENTATION_VALID_BIT) && gripSpace != 0) {
            XrSpaceLocation substitute{XR_TYPE_SPACE_LOCATION};
            if (XR_SUCCEEDED(g_locateSpace(reinterpret_cast<XrSpace>(gripSpace), baseSpace, time, &substitute)) && (substitute.locationFlags & XR_SPACE_LOCATION_ORIENTATION_VALID_BIT)) {
                *flags = substitute.locationFlags;
                *pose = substitute.pose;
                static std::atomic<int> said{0};
                if (said.fetch_add(1) == 0) LOGI("palm pose: the runtime gives no place for the pose bound to the palm, the game's grip pose is given instead");
                const gp::Tilt total = gp::TotalTilt(CurrentTilt(), true);
                if (!total.IsZero()) {
                    const gp::Quat turned = gp::ApplyLocal({pose->orientation.x, pose->orientation.y, pose->orientation.z, pose->orientation.w}, total);
                    pose->orientation = {turned.x, turned.y, turned.z, turned.w};
                }
                return true;
            }
        }
        if (!(*flags & XR_SPACE_LOCATION_ORIENTATION_VALID_BIT)) return false;
        if (!viaGrip) PalmMeasure(hand, (uint64_t)space, gripSpace, time);
    }
    const gp::Tilt total = gp::TotalTilt(CurrentTilt(), g_palmPath.load() == (int)gp::PalmPath::Grip);
    if (total.IsZero()) return false;
    const gp::Quat turned = gp::ApplyLocal({pose->orientation.x, pose->orientation.y, pose->orientation.z, pose->orientation.w}, total);
    pose->orientation = {turned.x, turned.y, turned.z, turned.w};
    return true;
}

// The state of a palm action that the runtime says is inactive while the game's grip pose of the same hand is active is made active (the game does not look for the place of a pose it
// is told is not there), only when the pose bound is not the grip pose.
void PalmStateGuard(XrSession session, const XrActionStateGetInfo* info, XrActionStatePose* state) {
    if (!g_palmGuard.load(std::memory_order_relaxed) || state->isActive == XR_TRUE) return;
    uint64_t gripAction = 0;
    {
        std::lock_guard<std::mutex> lock(g_palmMutex);
        if (!g_palmActions.count((uint64_t)info->action)) return;
        auto grip = g_gripActionOfHand.find(HandOf(info->subactionPath));
        if (grip != g_gripActionOfHand.end()) gripAction = grip->second;
    }
    if (gripAction == 0 || !g_getActionPose) return;
    XrActionStateGetInfo other{XR_TYPE_ACTION_STATE_GET_INFO};
    other.action = reinterpret_cast<XrAction>(static_cast<uintptr_t>(gripAction));
    other.subactionPath = info->subactionPath;
    XrActionStatePose gripState{XR_TYPE_ACTION_STATE_POSE};
    if (XR_SUCCEEDED(g_getActionPose(session, &other, &gripState)) && gripState.isActive == XR_TRUE) state->isActive = XR_TRUE;
}

// The controls the runtime really binds to each action of the game (xrEnumerateBoundSourcesForAction), read once the session has the focus and again when the runtime says
// the controllers in use changed: the truth of what reaches the game on this device. At most 200 actions, a few times per run.
PFN_xrEnumerateBoundSourcesForAction g_enumerateBoundSources = nullptr;
std::atomic<bool> g_sourcesDue{false};
std::atomic<int> g_sourcesPasses{0};

// The controls bound to [action] as the runtime tells them, all of them whatever their number.
XrResult RuntimeSources(XrSession session, const XrBoundSourcesForActionEnumerateInfo& info, std::vector<XrPath>& sources) {
    sources.clear();
    uint32_t count = 0;
    XrResult result = g_enumerateBoundSources(session, &info, 0, &count, nullptr);
    if (XR_FAILED(result) || count == 0) return result;
    sources.resize(count, XR_NULL_PATH);
    uint32_t written = 0;
    result = g_enumerateBoundSources(session, &info, count, &written, sources.data());
    sources.resize(XR_SUCCEEDED(result) && written < count ? written : (XR_SUCCEEDED(result) ? count : 0));
    return result;
}

// The controls bound to an action of the game. A button moved to the other hand is bound to the layer's action (see cross_hand.h), which the game does not know: its control is added to the
// game's action, so that a game that draws the button to press still finds it. An action with no such button gets the runtime's own answer, untouched.
XrResult XRAPI_CALL Layer_xrEnumerateBoundSourcesForAction(XrSession session, const XrBoundSourcesForActionEnumerateInfo* info, uint32_t capacity, uint32_t* count, XrPath* sources) {
    std::vector<XrAction> moved;
    if (info && count && g_movedReady.load() && g_anyCross.load()) {
        std::lock_guard<std::mutex> lock(g_crossMutex);
        auto found = g_crossHand.find((uint64_t)info->action);
        if (found != g_crossHand.end()) for (const CrossMove& move : found->second) if (move.moved != XR_NULL_HANDLE) moved.push_back(move.moved);
    }
    if (moved.empty()) return g_enumerateBoundSources(session, info, capacity, count, sources);
    std::vector<XrPath> all;
    const XrResult result = RuntimeSources(session, *info, all);
    if (XR_FAILED(result)) return result;
    for (XrAction action : moved) {
        XrBoundSourcesForActionEnumerateInfo own{XR_TYPE_BOUND_SOURCES_FOR_ACTION_ENUMERATE_INFO};
        own.action = action;
        std::vector<XrPath> more;
        if (XR_FAILED(RuntimeSources(session, own, more))) continue;
        for (XrPath path : more) if (std::find(all.begin(), all.end(), path) == all.end()) all.push_back(path);
    }
    *count = (uint32_t)all.size();
    if (capacity == 0) return result;
    if (capacity < all.size()) return XR_ERROR_SIZE_INSUFFICIENT;
    if (!sources) return XR_ERROR_VALIDATION_FAILURE;
    std::copy(all.begin(), all.end(), sources);
    return result;
}

void ReadBoundSources(XrSession session) {
    if (!g_enumerateBoundSources || !g_sourcesDue.load() || !g_sourcesDue.exchange(false) || g_sourcesPasses.fetch_add(1) >= 12) return;
    size_t read = 0;
    for (uint64_t handle : g_tables.ActionHandles(200)) {
        XrBoundSourcesForActionEnumerateInfo info{XR_TYPE_BOUND_SOURCES_FOR_ACTION_ENUMERATE_INFO};
        info.action = reinterpret_cast<XrAction>(static_cast<uintptr_t>(handle));
        uint32_t count = 0;
        if (XR_FAILED(Layer_xrEnumerateBoundSourcesForAction(session, &info, 0, &count, nullptr))) continue;
        std::vector<std::string> paths;
        if (count > 0 && count <= 64) {
            std::vector<XrPath> sources(count, XR_NULL_PATH);
            uint32_t written = 0;
            if (XR_SUCCEEDED(Layer_xrEnumerateBoundSourcesForAction(session, &info, count, &written, sources.data()))) {
                for (uint32_t i = 0; i < written && i < count; i++) paths.push_back(gp::ReportPath(PathText(g_instance, sources[i])));
            }
        }
        g_usage.Sources(handle, paths, count);
        read++;
    }
    static std::atomic<int> logged{0};
    if (logged.fetch_add(1) < 4) LOGI("controller profile: the controls bound to %zu actions of the game were read from the runtime", read);
    WriteControllerFiles(false);
}

// The controllers the runtime has in use, read when it says they changed (a game is not obliged to ask), for the report.
void NoteActiveProfiles(XrSession session) {
    if (!g_getCurrentProfile || !g_stringToPath || session == XR_NULL_HANDLE) return;
    std::string names[2];
    const char* hands[2] = {"/user/hand/left", "/user/hand/right"};
    for (int i = 0; i < 2; i++) {
        XrPath hand = XR_NULL_PATH;
        if (XR_FAILED(g_stringToPath(g_instance, hands[i], &hand))) continue;
        XrInteractionProfileState state{XR_TYPE_INTERACTION_PROFILE_STATE};
        if (XR_SUCCEEDED(g_getCurrentProfile(session, hand, &state)) && state.interactionProfile != XR_NULL_PATH) names[i] = gp::ReportField(PathText(g_instance, state.interactionProfile), 150);
    }
    g_usage.ActiveProfile(names[0], names[1], NowMs());
    static std::atomic<int> logged{0};
    if (logged.fetch_add(1) < 20) LOGI("controllers in use now: left %s, right %s", names[0].empty() ? "none" : names[0].c_str(), names[1].empty() ? "none" : names[1].c_str());
    g_sourcesDue.store(true);
}

// Tells GamePort which family the game was translated from and which controls it uses, so the controller page is offered for this game; and which
// controls of the device take more than one control of the game. "none" as the family says there is nothing to remap, so an old offer goes. "both":
// the game has its own controls for the device and the Steam Frame's, and the player may choose the second.
// Test seam: where the text goes instead of the file, when set.
void (*g_writeControlsText)(const std::string&) = nullptr;

void WriteDetectedControls(const char* source, const std::vector<std::string>& groups, const std::vector<std::string>& shared) {
    std::string text = std::string("source=") + source + "\n";
    // Said every time the file is written, whoever writes it: a file that forgot it would take the choice away from the player.
    if (g_gameHasBoth.load()) text += "both=1\n";
    // The game has a palm pose action: GamePort may then offer a tilt of the hand (the same: said every time the file is written).
    if (g_gameHasPalm.load()) text += "palm=1\n";
    for (const auto& s : shared) text += "shared=" + s + "\n";
    for (const auto& g : groups) text += g + "\n";
    if (g_writeControlsText) {
        g_writeControlsText(text);
        return;
    }
    const std::string folder = GamePortFolder();
    if (folder.empty()) return;
    FILE* out = fopen((folder + "xr_controls.txt").c_str(), "w");
    if (!out) return;
    fputs(text.c_str(), out);
    fclose(out);
}

XrResult SuggestTolerant(XrInstance instance, const XrInteractionProfileSuggestedBinding* suggested, const char* profile);

// Whether the runtime accepts [path] for [action] on the device's primary profile, tried with a binding of its own: the suggestion that follows replaces it (a profile keeps the last one).
bool PalmPathAccepted(XrInstance instance, XrAction action, const std::string& path) {
    XrPath bound = XR_NULL_PATH, profile = XR_NULL_PATH;
    if (!g_stringToPath || !g_suggestBindings) return false;
    if (XR_FAILED(g_stringToPath(instance, path.c_str(), &bound))) return false;
    if (XR_FAILED(g_stringToPath(instance, g_family == Family::Pico ? kPicoProfiles[0] : "/interaction_profiles/oculus/touch_controller", &profile))) return false;
    XrActionSuggestedBinding one{action, bound};
    XrInteractionProfileSuggestedBinding trial{XR_TYPE_INTERACTION_PROFILE_SUGGESTED_BINDING};
    trial.interactionProfile = profile;
    trial.countSuggestedBindings = 1;
    trial.suggestedBindings = &one;
    return XR_SUCCEEDED(g_suggestBindings(instance, &trial));
}

// The pose of the device the game's palm pose action is bound to (decided once): nothing changes for a game that has none. The decision, and why, go to the log.
gp::PalmPath DecidePalmPath(XrInstance instance, const std::vector<XrActionSuggestedBinding>& given) {
    static std::atomic<int> decided{-1};
    if (decided.load() >= 0) return (gp::PalmPath)decided.load();
    XrAction palmAction = XR_NULL_HANDLE;
    std::set<uint64_t> palmActions, gripActions;
    for (const XrActionSuggestedBinding& binding : given) {
        Control control;
        if (!ParseInput(PathText(instance, binding.binding), control) || control.sub != "pose") continue;
        if (control.palm) {
            palmActions.insert((uint64_t)binding.action);
            if (palmAction == XR_NULL_HANDLE) palmAction = binding.action;
        } else if (control.group == "grip") {
            gripActions.insert((uint64_t)binding.action);
        }
    }
    if (palmActions.empty()) return gp::PalmPath::Grip;  // no palm pose in this table (and nothing decided: another table may have one)
    {
        std::lock_guard<std::mutex> lock(g_palmMutex);
        g_palmActions.insert(palmActions.begin(), palmActions.end());
        g_gripActions.insert(gripActions.begin(), gripActions.end());
    }
    g_gameHasPalm.store(true);
    const int forced = gp::ForcedPalmPath(TestFileText("xr_palm_path.txt"));
    bool palmOk = false, surfaceOk = false;
    if (forced < 0) {
        palmOk = PalmPathAccepted(instance, palmAction, gp::PalmPathText(gp::PalmPath::Palm, "left"));
        if (!palmOk) surfaceOk = PalmPathAccepted(instance, palmAction, gp::PalmPathText(gp::PalmPath::Surface, "left"));
    }
    const gp::PalmPath chosen = gp::ChoosePalmPath(forced, palmOk, surfaceOk);
    g_palmPath.store((int)chosen);
    g_palmGuard.store(chosen != gp::PalmPath::Grip);
    decided.store((int)chosen);
    LOGI("palm pose: the game's grip_surface/pose is bound to %s on the device (%s; palm_ext accepted %d, grip_surface accepted %d)", gp::PalmPathName(chosen),
         forced >= 0 ? "forced by a test file" : "tried with the runtime", (int)palmOk, (int)surfaceOk);
    return chosen;
}

// Translates the game's bindings for [source] onto the device's primary profile.
bool EmulateFrom(XrInstance instance, const std::string& sourceProfile, const char* sourceKind, const std::vector<XrActionSuggestedBinding>& given) {
    const auto overrides = gp::ParseOverrides(getenv("GAMEPORT_XR_MAP"));
    std::string dropped;
    int droppedCount = 0;
    std::map<std::string, std::vector<std::string>> sharedMap;
    std::string tableText;  // where each control of the game went, for the log

    struct Built { XrActionSuggestedBinding binding; bool crossHand; std::string from; bool palm = false; };
    const gp::PalmPath palmPath = DecidePalmPath(instance, given);
    auto build = [&](bool useOverrides) {
        std::vector<Built> built;
        dropped.clear();
        droppedCount = 0;
        // The controls that compete for the device's: those the game binds.
        std::set<std::string> used;
        for (const XrActionSuggestedBinding& binding : given) {
            Control control;
            if (ParseInput(PathText(instance, binding.binding), control) && control.group != "grip" && control.group != "aim") used.insert(control.hand + ":" + control.group);
        }
        auto allocation = gp::Allocate(used, overrides, useOverrides);
        std::map<std::string, std::set<unsigned long long>> actionsOf;
        for (const XrActionSuggestedBinding& binding : given) {
            Control control;
            if (ParseInput(PathText(instance, binding.binding), control) && control.group != "grip" && control.group != "aim") actionsOf[control.hand + ":" + control.group].insert((unsigned long long)binding.action);
        }
        gp::DropCopies(allocation, actionsOf, overrides, useOverrides, HandedActions(given));
        sharedMap = gp::SharedTargets(allocation);
        tableText.clear();
        for (const auto& [source, targets] : allocation) {
            tableText += " " + source + "->";
            if (targets.empty()) tableText += "nothing";
            for (size_t i = 0; i < targets.size(); i++) tableText += (i ? "+" : "") + targets[i];
        }
        for (const XrActionSuggestedBinding& binding : given) {
            const std::string source = PathText(instance, binding.binding);
            std::vector<std::pair<std::string, bool>> mapped;  // the device's paths for this one, and whether each moves to the other hand
            std::string from = gp::ReportPath(source);         // the game's control it comes from, for the report
            Control control;
            bool palmBinding = false;
            if (ParseInput(source, control) && control.palm && control.sub == "pose") {
                // The game's palm pose: the pose of the device chosen for it (DecidePalmPath), on the same hand.
                from = control.hand + ":grip";
                palmBinding = true;
                mapped.push_back({gp::PalmPathText(palmPath, control.hand), false});
            } else if (ParseInput(source, control)) {
                const std::string key = control.hand + ":" + control.group;
                from = key;
                std::vector<std::string> targets;
                if (control.group == "grip" || control.group == "aim") {
                    targets = {key};
                } else {
                    auto it = allocation.find(key);
                    if (it != allocation.end()) targets = it->second;
                }
                for (const std::string& target : targets) {
                    std::string thand, tgroup, tsub;
                    if (!gp::SplitKey(target, thand, tgroup) || !DeviceHasGroup(thand, tgroup) || !DeviceSub(tgroup, control.sub, tsub)) continue;
                    mapped.push_back({"/user/hand/" + thand + "/input/" + tgroup + (tsub.empty() ? "" : "/" + tsub), thand != control.hand});
                }
            } else if (source == "/user/hand/left/output/haptic" || source == "/user/hand/right/output/haptic") {
                mapped.push_back({source, false});
            }
            bool any = false;
            for (const auto& [path, cross] : mapped) {
                XrPath mappedPath = XR_NULL_PATH;
                if (XR_FAILED(g_stringToPath(instance, path.c_str(), &mappedPath))) continue;
                any = true;
                // A path the game binds on this hand and the same path moved here from the other hand are kept apart: they answer for different hands.
                bool duplicate = false;
                for (const auto& existing : built) if (existing.binding.action == binding.action && existing.binding.binding == mappedPath && existing.crossHand == cross) duplicate = true;
                if (!duplicate) built.push_back({{binding.action, mappedPath}, cross, from, palmBinding});
            }
            if (!any && droppedCount++ < 24) dropped += " " + source;
        }
        return built;
    };

    XrPath target = XR_NULL_PATH;
    g_stringToPath(instance, g_family == Family::Pico ? kPicoProfiles[0] : "/interaction_profiles/oculus/touch_controller", &target);
    XrInteractionProfileSuggestedBinding remapped{XR_TYPE_INTERACTION_PROFILE_SUGGESTED_BINDING};
    remapped.interactionProfile = target;

    // With everything the player and the defaults ask for; if the runtime refuses (an action limited to one
    // hand cannot take a control of the other), without the moves between hands; last, the plain defaults.
    XrResult result = XR_ERROR_VALIDATION_FAILURE;
    for (int attempt = 0; attempt < 3 && XR_FAILED(result); attempt++) {
        std::vector<Built> built = build(attempt < 2);
        // The action each binding is given with (the layer's for a moved button, see cross_hand.h), XR_NULL_HANDLE for one left out.
        std::vector<XrAction> routed(built.size(), XR_NULL_HANDLE);
        std::vector<XrActionSuggestedBinding> bindings;
        for (size_t i = 0; i < built.size(); i++) {
            if (attempt == 1 && built[i].crossHand) continue;
            routed[i] = RoutedAction(instance, built[i].binding, built[i].crossHand);
            AddOnce(bindings, {routed[i], built[i].binding.binding});
        }
        remapped.countSuggestedBindings = (uint32_t)bindings.size();
        remapped.suggestedBindings = bindings.data();
        // One action the runtime no longer knows is enough for it to refuse the whole table (-12): the others are given, as for the game's own profile.
        result = SuggestTolerant(instance, &remapped, g_family == Family::Pico ? kPicoProfiles[0] : "/interaction_profiles/oculus/touch_controller");
        // What was bound on the device for each action, for the report of what each answered (the last table given is the one that counts).
        if (XR_SUCCEEDED(result)) {
            {
                std::lock_guard<std::mutex> lock(g_crossMutex);
                g_crossHand.clear();
                g_anyCross.store(false);
                for (size_t i = 0; i < built.size(); i++) {
                    if (routed[i] == XR_NULL_HANDLE || !built[i].crossHand) continue;
                    // The hand the game's control is on ("right:x" -> right).
                    NoteMoveLocked(instance, (uint64_t)built[i].binding.action, built[i].from.substr(0, built[i].from.find(':')), routed[i], PathText(instance, built[i].binding.binding));
                }
            }
            for (const auto& item : built) if (attempt != 1 || !item.crossHand) g_actionTrace.ClearDevice((uint64_t)item.binding.action);
            for (const auto& item : built) if (attempt != 1 || !item.crossHand) g_actionTrace.Bind((uint64_t)item.binding.action, PathText(instance, item.binding.binding), true);
            // And in the report's tables: where each control of the game went on the device, on which of the device's profiles.
            const char* targetName = g_family == Family::Pico ? kPicoProfiles[0] : "/interaction_profiles/oculus/touch_controller";
            g_tables.ClearDevice();
            for (const auto& item : built) {
                if (attempt != 1 || !item.crossHand) g_tables.Device((uint64_t)item.binding.action, PathText(instance, item.binding.binding), item.from, targetName);
            }
            g_tables.Target(targetName, std::to_string((int)result));
            // A Pico's runtime makes active the profile of the controllers it has: a Neo 3's are not a Pico 4's. The same table is given for them too, so the game hears its
            // controls whichever the device has; a runtime whose device has not those controllers only keeps the table unused.
            if (g_family == Family::Pico && g_stringToPath) {
                XrInteractionProfileSuggestedBinding other = remapped;
                // The other profile is not tried for the palm's pose: its palm bindings are the grip pose (as before the palm was looked for), which every profile has.
                std::vector<XrActionSuggestedBinding> otherBindings;
                if (palmPath != gp::PalmPath::Grip) {
                    for (size_t i = 0; i < built.size(); i++) {
                        const auto& item = built[i];
                        if (routed[i] == XR_NULL_HANDLE) continue;
                        XrActionSuggestedBinding one{routed[i], item.binding.binding};
                        const size_t colon = item.from.find(':');
                        XrPath gripPath = XR_NULL_PATH;
                        if (item.palm && colon != std::string::npos && XR_SUCCEEDED(g_stringToPath(instance, gp::PalmPathText(gp::PalmPath::Grip, item.from.substr(0, colon)).c_str(), &gripPath))) one.binding = gripPath;
                        AddOnce(otherBindings, one);
                    }
                    other.countSuggestedBindings = (uint32_t)otherBindings.size();
                    other.suggestedBindings = otherBindings.data();
                }
                if (XR_SUCCEEDED(g_stringToPath(instance, kPicoProfiles[1], &other.interactionProfile))) {
                    const XrResult also = SuggestTolerant(instance, &other, kPicoProfiles[1]);
                    g_tables.Target(kPicoProfiles[1], std::to_string((int)also));
                    LOGI("controller profile: the translated table is also given for %s: %d", kPicoProfiles[1], (int)also);
                }
            }
            g_tablesDirty.store(true);
        }
        LOGI("%s controls translated %s: %u binding(s) for the device (%u given, %d without an equivalent:%s) -> %d", sourceKind,
             attempt == 0 ? "with the overrides" : attempt == 1 ? "without moves between hands" : "with the defaults only",
             (unsigned)bindings.size(), (unsigned)given.size(), droppedCount, dropped.c_str(), (int)result);
    }
    LOGI("%s controls, where each went:%s", sourceKind, tableText.c_str());
    // What each control is for, by the name the game gave its action (so a report says which control opens a menu).
    {
        std::lock_guard<std::mutex> lock(g_actionNamesMutex);
        int shown = 0;
        for (const XrActionSuggestedBinding& binding : given) {
            if (shown++ >= 80) break;
            auto name = g_actionNames.find((uint64_t)binding.action);
            LOGI("%s action '%s' is bound to %s", sourceKind, name == g_actionNames.end() ? "?" : name->second.c_str(), PathText(instance, binding.binding).c_str());
        }
    }
    std::vector<std::string> shared;
    for (const auto& [device, sources] : sharedMap) {
        std::string line;
        for (const auto& s : sources) line += " " + s;
        LOGI("the device's %s takes %zu controls of the game, so its actions fire together:%s", device.c_str(), sources.size(), line.c_str());
        shared.push_back(device);
    }
    // What the page is told the game uses: the first table tried, and the table that really got used when it is another one (a Pico that refuses the Quest's controls and accepts the
    // Steam Frame's must not go on saying "touch").
    static std::string reportedKind;
    if (reportedKind.empty() || (XR_SUCCEEDED(result) && reportedKind != sourceKind)) {
        reportedKind = sourceKind;
        WriteDetectedControls(sourceKind, ControlsOf(instance, given), shared);
    }
    if (XR_SUCCEEDED(result)) {
        // The game is told the profile with the very handle it used to suggest its bindings: it compares handles, and a name read back or guessed may not be
        // the one it made (the runtime cannot always give it back).
        {
            std::lock_guard<std::mutex> lock(g_mutex);
            auto known = g_profileHandles.find(sourceProfile);
            if (known != g_profileHandles.end()) g_emulatedSourcePath = known->second;
            else g_stringToPath(instance, sourceProfile.c_str(), &g_emulatedSourcePath);
            g_toldName = sourceProfile;
        }
        g_emulating.store(true);
        g_usedKind = sourceKind;
        g_usedSource = sourceProfile;
    }
    return XR_SUCCEEDED(result);
}

// A runtime may refuse a whole table for the sake of one binding (an action it no longer knows, a path the profile does not have), and the game is then left
// with no control at all. The bindings are tried one at a time, to find which it refuses, and the others are given together. Only runs after a refusal.
XrResult SuggestTolerant(XrInstance instance, const XrInteractionProfileSuggestedBinding* suggested, const char* profile) {
    XrResult whole = g_suggestBindings(instance, suggested);
    // "Path unsupported" for the whole table of a profile the device does not have is left as it is (the table is translated later, see below). For the device's own
    // profile it means one path of the table is not one the profile has (Pavlov binds a thumbrest force the Touch controllers do not report): the others are given.
    const bool ownProfile = profile != nullptr && IsNativeProfile(profile);
    if (XR_SUCCEEDED(whole) || (whole == XR_ERROR_PATH_UNSUPPORTED && !ownProfile) || !suggested || suggested->countSuggestedBindings < 2) return whole;
    std::vector<XrActionSuggestedBinding> accepted;
    std::vector<std::string> refused;
    size_t mended = 0;
    for (uint32_t i = 0; i < suggested->countSuggestedBindings; i++) {
        XrInteractionProfileSuggestedBinding one = *suggested;
        one.countSuggestedBindings = 1;
        one.suggestedBindings = &suggested->suggestedBindings[i];
        if (XR_SUCCEEDED(g_suggestBindings(instance, &one))) {
            accepted.push_back(suggested->suggestedBindings[i]);
            continue;
        }
        const std::string name = PathText(instance, suggested->suggestedBindings[i].binding);
        // A trigger or a squeeze bound without saying which of its values is the game's slip: it means the analog value.
        auto endsWith = [&name](const char* tail) { const size_t n = strlen(tail); return name.size() > n && name.compare(name.size() - n, n, tail) == 0; };
        if (g_stringToPath && (endsWith("/input/trigger") || endsWith("/input/squeeze"))) {
            XrActionSuggestedBinding fixed = suggested->suggestedBindings[i];
            one.suggestedBindings = &fixed;
            if (XR_SUCCEEDED(g_stringToPath(instance, (name + "/value").c_str(), &fixed.binding)) && XR_SUCCEEDED(g_suggestBindings(instance, &one))) {
                accepted.push_back(fixed);
                mended++;
                LOGI("%s has no value named: given as %s/value", name.c_str(), name.c_str());
                continue;
            }
        }
        refused.push_back(name);
        g_tables.Refused(profile ? profile : "", name);
    }
    // Nothing accepted alone, or nothing refused or mended: there is no other table to give than the one that was refused.
    if (accepted.empty() || (refused.empty() && mended == 0)) return whole;
    XrInteractionProfileSuggestedBinding rest = *suggested;
    rest.countSuggestedBindings = (uint32_t)accepted.size();
    rest.suggestedBindings = accepted.data();
    const XrResult result = g_suggestBindings(instance, &rest);
    std::string names, essential, plus, dispensable;
    for (const std::string& name : refused) {
        names += " " + name;
        std::string& tier = gp::ClassifyControl(name) == gp::ControlTier::Essential ? essential : gp::ClassifyControl(name) == gp::ControlTier::EssentialPlus ? plus : dispensable;
        tier += " " + gp::ShortControlName(name);
    }
    LOGI("the runtime refused the %u bindings of %s (%d); %zu of them are refused one by one:%s, %zu mended; the %zu left are given: %d", suggested->countSuggestedBindings,
         profile, (int)whole, refused.size(), names.c_str(), mended, accepted.size(), (int)result);
    // Which of the controls left out matter: the essential ones are those of a Quest 3 or a Pico 4, "plus" those of the Quest 3's Touch Plus profile.
    LOGI("controls left out of %s: essential [%s ] | essential plus [%s ] | dispensable [%s ]", profile, essential.c_str(), plus.c_str(), dispensable.c_str());
    return result;
}

// The game's own bindings for the device's controllers, given to the runtime after all (they were kept back, see Layer_xrSuggestInteractionProfileBindings).
void ReplayDeviceProfiles(XrInstance instance, const std::unordered_map<std::string, std::vector<XrActionSuggestedBinding>>& stash) {
    for (const auto& [profile, bindings] : stash) {
        if (!IsNativeProfile(profile) || bindings.empty()) continue;
        XrInteractionProfileSuggestedBinding suggestion{XR_TYPE_INTERACTION_PROFILE_SUGGESTED_BINDING};
        if (XR_FAILED(g_stringToPath(instance, profile.c_str(), &suggestion.interactionProfile))) continue;
        suggestion.countSuggestedBindings = (uint32_t)bindings.size();
        suggestion.suggestedBindings = bindings.data();
        LOGI("kept-back bindings for %s given to the runtime: %u -> %d", profile.c_str(), suggestion.countSuggestedBindings, (int)SuggestTolerant(instance, &suggestion, profile.c_str()));
    }
}

// A line that is logged once per process, whatever the number of times the game attaches its actions.
void LogOnce(const std::string& text) {
    static std::set<std::string> said;
    if (said.insert(text).second) LOGI("%s", text.c_str());
}

// The richest suggestion of the profiles [profiles] among the game's, or "".
std::string RichestOf(const std::unordered_map<std::string, std::vector<XrActionSuggestedBinding>>& stash, const char* const* profiles, size_t count) {
    std::string best;
    size_t size = 0;
    for (size_t i = 0; i < count; i++) {
        auto it = stash.find(profiles[i]);
        if (it != stash.end() && it->second.size() > size) { best = profiles[i]; size = it->second.size(); }
    }
    return best;
}

// The Quest's table of a game, and with it the Steam Frame's controls that the Quest's table leaves out (see frame_extras.h): the Steam Frame's bindings of those controls are added
// to the ones given, so the game hears its X and Y (and its d-pad) as on the Steam Frame. Nothing is added when the game has no table for the Steam Frame.
std::vector<XrActionSuggestedBinding> TouchWithFrameOnly(XrInstance instance, const std::unordered_map<std::string, std::vector<XrActionSuggestedBinding>>& stash, const std::string& touch) {
    std::vector<XrActionSuggestedBinding> given = stash.at(touch);
    std::string valve;
    for (const auto& [profile, bindings] : stash) {
        if (IsValveProfile(profile) && (valve.empty() || bindings.size() > stash.at(valve).size())) valve = profile;
    }
    if (valve.empty()) return given;
    std::set<std::string> touchKeys;
    for (const XrActionSuggestedBinding& binding : given) {
        Control control;
        if (ParseInput(PathText(instance, binding.binding), control)) touchKeys.insert(control.hand + ":" + control.group);
    }
    std::string added;
    for (const XrActionSuggestedBinding& binding : stash.at(valve)) {
        Control control;
        if (!ParseInput(PathText(instance, binding.binding), control)) continue;
        if (!gp::FrameOnlyControlWanted(touchKeys, control.hand + ":" + control.group)) continue;
        bool known = false;
        for (const XrActionSuggestedBinding& have : given) known = known || (have.action == binding.action && have.binding == binding.binding);
        if (known) continue;
        given.push_back(binding);
        added += " " + PathText(instance, binding.binding);
    }
    if (!added.empty()) LOGI("the Quest's table leaves out controls the Steam Frame's has; they are added to it:%s", added.c_str());
    return given;
}

// The player chose the Touch controls (GAMEPORT_XR_PRESENT=touch). Only a Pico gives them a meaning: its runtime has no table of its own for a game made for the Meta's
// (nor for the Steam Frame's), so the Touch's is translated before the Steam Frame's gets its turn. True when that was done; false leaves the automatic path to go on,
// with whatever was kept back given to the runtime again if the translation failed.
// [byDefault]: nobody chose, but a Pico has no table of its own for a game made for the Meta's, and a game that has the Quest's controls is read through them, as on a Quest, instead
// of through the Steam Frame's: only the Touch's table is looked for then, and nothing is said when there is none (the automatic path goes on as it always did).
bool PresentedFirst(XrInstance instance, const std::unordered_map<std::string, std::vector<XrActionSuggestedBinding>>& stash, const std::string& native, bool byDefault = false) {
    if (!byDefault && g_present.load() != static_cast<int>(Present::Touch)) return false;  // "frame" goes through the existing preference (g_preferFrame)
    if (g_family != Family::Pico) {
        if (!byDefault) LogOnce("the player chose the Touch controls: this device has no use for that choice, it is ignored");
        return false;
    }
    if (!native.empty()) {
        if (!byDefault) LogOnce("the player chose the Touch controls, but the game has its own for this device: the choice is ignored");
        return false;
    }
    const std::string touch = RichestOf(stash, kMetaProfiles, sizeof(kMetaProfiles) / sizeof(*kMetaProfiles));
    if (touch.empty()) {
        if (!byDefault) LogOnce("the player chose the Touch controls, but the game has no table for them: the automatic choice is used");
        return false;
    }
    if (EmulateFrom(instance, touch, "touch", TouchWithFrameOnly(instance, stash, touch))) {
        LogOnce(byDefault ? "the game has the Quest's controls and this device has none of its own for them: they are used, as on a Quest" : "the game uses the Touch controls, as the player asked");
        return true;
    }
    LogOnce(byDefault ? "the Quest's controls could not be translated: the game's tables are given back to the runtime and the Steam Frame's are tried" : "the Touch controls could not be translated: the game's tables are given back to the runtime and the automatic choice is used");
    if (byDefault) g_defaultTouchFailed = true;
    ReplayDeviceProfiles(instance, stash);
    return false;
}

// A game read through the table of this device's own controllers (nothing to translate: a Quest, or a Pico with a game made for it) can still lack the Steam Frame's controls that table
// leaves out, when its Steam Frame table binds them (the d-pad of Red Matter 2 and of STARVAULT VR, which its tutorial and its actions wait for). The same completion as the one made on the
// translated Quest table (TouchWithFrameOnly): each control of the Frame's table that the device's table lacks is given to the device's X or Y by the usual allocation, and only when that
// table binds nothing on the device's X and Y (Moss II is left as it is). The table is given again to the runtime, which keeps the last one a profile is given; nothing is done for a device
// whose runtime refuses it: the game's own table is then given back as it was. No brand is looked at: any profile IsNativeProfile calls the device's own is completed.
void CompleteNativeTables(XrInstance instance, const std::unordered_map<std::string, std::vector<XrActionSuggestedBinding>>& stash) {
    if (!g_stringToPath || !g_pathToString || !g_suggestBindings) return;
    const auto overrides = gp::ParseOverrides(getenv("GAMEPORT_XR_MAP"));
    for (const auto& [profile, original] : stash) {
        if (!IsNativeProfile(profile) || original.empty()) continue;
        XrPath profilePath = XR_NULL_PATH;
        {
            std::lock_guard<std::mutex> lock(g_mutex);
            auto known = g_profileHandles.find(profile);
            if (known != g_profileHandles.end()) profilePath = known->second;
        }
        if (profilePath == XR_NULL_PATH && XR_FAILED(g_stringToPath(instance, profile.c_str(), &profilePath))) continue;
        const std::vector<XrActionSuggestedBinding> completed = TouchWithFrameOnly(instance, stash, profile);
        if (completed.size() <= original.size()) continue;
        std::set<std::string> used;
        std::map<std::string, std::set<unsigned long long>> actionsOf;
        for (const XrActionSuggestedBinding& binding : completed) {
            Control control;
            if (!ParseInput(PathText(instance, binding.binding), control) || control.group == "grip" || control.group == "aim") continue;
            used.insert(control.hand + ":" + control.group);
            actionsOf[control.hand + ":" + control.group].insert((unsigned long long)binding.action);
        }
        auto allocation = gp::Allocate(used, overrides, true);
        gp::DropCopies(allocation, actionsOf, overrides, true, HandedActions(completed));
        struct Added { XrActionSuggestedBinding binding; bool crossHand; std::string fromHand; };
        std::vector<Added> added;
        for (size_t i = original.size(); i < completed.size(); i++) {
            Control control;
            if (!ParseInput(PathText(instance, completed[i].binding), control)) continue;
            auto it = allocation.find(control.hand + ":" + control.group);
            if (it == allocation.end()) continue;
            for (const std::string& target : it->second) {
                std::string thand, tgroup, tsub;
                if (!gp::SplitKey(target, thand, tgroup) || !DeviceHasGroup(thand, tgroup) || !DeviceSub(tgroup, control.sub, tsub)) continue;
                XrPath path = XR_NULL_PATH;
                if (XR_FAILED(g_stringToPath(instance, ("/user/hand/" + thand + "/input/" + tgroup + (tsub.empty() ? "" : "/" + tsub)).c_str(), &path))) continue;
                bool duplicate = false;
                for (const XrActionSuggestedBinding& have : original) duplicate = duplicate || (have.action == completed[i].action && have.binding == path);
                for (const Added& have : added) duplicate = duplicate || (have.binding.action == completed[i].action && have.binding.binding == path);
                if (!duplicate) added.push_back({{completed[i].action, path}, thand != control.hand, control.hand});
            }
        }
        if (added.empty()) continue;
        // With the moves between hands (the right X on the left X), then without them if the runtime refuses (an action limited to one hand), then the game's own table as it was.
        // A moved button of an on/off action goes through the layer's action for it (see cross_hand.h).
        XrResult result = XR_ERROR_VALIDATION_FAILURE;
        bool crossKept = true;
        std::vector<XrAction> routed(added.size(), XR_NULL_HANDLE);
        for (int attempt = 0; attempt < 2 && XR_FAILED(result); attempt++) {
            crossKept = attempt == 0;
            std::vector<XrActionSuggestedBinding> table = original;
            for (size_t i = 0; i < added.size(); i++) {
                routed[i] = XR_NULL_HANDLE;
                if (!crossKept && added[i].crossHand) continue;
                routed[i] = RoutedAction(instance, added[i].binding, added[i].crossHand);
                AddOnce(table, {routed[i], added[i].binding.binding});
            }
            if (table.size() == original.size()) break;
            XrInteractionProfileSuggestedBinding suggestion{XR_TYPE_INTERACTION_PROFILE_SUGGESTED_BINDING};
            suggestion.interactionProfile = profilePath;
            suggestion.countSuggestedBindings = (uint32_t)table.size();
            suggestion.suggestedBindings = table.data();
            result = SuggestTolerant(instance, &suggestion, profile.c_str());
            LOGI("the game's table for %s lacks controls the Steam Frame's has; %zu binding(s) added to it%s -> %d", profile.c_str(), table.size() - original.size(),
                 crossKept ? "" : " (without moves between hands)", (int)result);
        }
        if (XR_FAILED(result)) {
            XrInteractionProfileSuggestedBinding back{XR_TYPE_INTERACTION_PROFILE_SUGGESTED_BINDING};
            back.interactionProfile = profilePath;
            back.countSuggestedBindings = (uint32_t)original.size();
            back.suggestedBindings = original.data();
            LOGI("the completed table of %s was refused: the game's own is given back: %d", profile.c_str(), (int)SuggestTolerant(instance, &back, profile.c_str()));
            continue;
        }
        std::string told;
        for (size_t i = 0; i < added.size(); i++) {
            const Added& item = added[i];
            if (!crossKept && item.crossHand) continue;
            g_actionTrace.Bind((uint64_t)item.binding.action, PathText(instance, item.binding.binding), false);
            told += " " + gp::ShortControlName(PathText(instance, item.binding.binding));
            if (!item.crossHand || routed[i] == XR_NULL_HANDLE) continue;
            std::lock_guard<std::mutex> lock(g_crossMutex);
            NoteMoveLocked(instance, (uint64_t)item.binding.action, item.fromHand, routed[i], PathText(instance, item.binding.binding));
        }
        g_tablesDirty.store(true);
        LogOnce("the game's table for " + profile + " was completed with the Steam Frame's controls it lacks, now on:" + told);
    }
}

// Runs once the game has said everything it knows, right before it attaches its action sets.
void EmulateCore(XrInstance instance) {
    if (g_family == Family::Unknown || !g_stringToPath || !g_pathToString) return;
    std::unordered_map<std::string, std::vector<XrActionSuggestedBinding>> stash;
    {
        std::lock_guard<std::mutex> lock(g_mutex);
        stash = g_stash;
    }
    // The device's own profile the game has the most bindings for, and the Steam Frame's.
    std::string native, valve;
    for (const auto& [profile, bindings] : stash) {
        if (IsNativeProfile(profile) && (native.empty() || bindings.size() > stash[native].size())) native = profile;
        if (IsValveProfile(profile) && (valve.empty() || bindings.size() > stash[valve].size())) valve = profile;
    }
    // The controllers the player chose to present (not "automatic"): decided first, the rest below stays as it was. When nobody chose, a Pico reads the Quest's controls of a game that has
    // them rather than the Steam Frame's, unless the player asked for the Steam Frame's.
    const bool touchByDefault = g_present.load() == static_cast<int>(Present::Auto) && g_family == Family::Pico && native.empty() && !g_preferFrame.load();
    // The game has the Quest's controls and the Steam Frame's, whichever is read: the player may choose between them, and the silence of the controls is told to them (same as a game with its
    // own table). Said whatever the choice, so that choosing the Steam Frame's does not take it away.
    if (g_family == Family::Pico && native.empty() && !valve.empty() && !RichestOf(stash, kMetaProfiles, sizeof(kMetaProfiles) / sizeof(*kMetaProfiles)).empty()) g_gameHasBoth.store(true);
    if ((g_present.load() != static_cast<int>(Present::Auto) || touchByDefault) && PresentedFirst(instance, stash, native, touchByDefault)) return;
    if (!native.empty()) {
        g_emulating.store(false);
        // The game has controls for the device's controllers: nothing to translate. When it also has the Steam Frame's, the log says how the two compare. Unity
        // and Unreal make their own actions for each profile (a few shared ones aside), so the Steam Frame's are not missing on the device's: they are
        // read when that profile is the active one.
        if (!valve.empty()) {
            // The player may choose the Steam Frame's controls for this game: the page is offered, and the choice is read from GAMEPORT_XR_PREFER_FRAME.
            g_gameHasBoth.store(true);
            static bool offered = false;
            if (!offered) {
                offered = true;
                WriteDetectedControls("valve", ControlsOf(instance, stash[valve]), {});
            }
            std::set<XrAction> frameActions;
            for (const auto& binding : stash[valve]) frameActions.insert(binding.action);
            std::vector<std::set<XrAction>> deviceTables;
            for (const auto& [profile, bindings] : stash) {
                if (!IsNativeProfile(profile)) continue;
                deviceTables.emplace_back();
                for (const auto& binding : bindings) deviceTables.back().insert(binding.action);
            }
            const gp::Gaps<XrAction> gaps = gp::FindGaps(frameActions, deviceTables);
            LOGI("the game has bindings for %zu profile(s) of this device's controllers (the richest: %s) and for the Steam Frame's (%s: %zu actions): %zu actions in common, the others are its own to that profile: nothing to translate",
                 deviceTables.size(), native.c_str(), valve.c_str(), frameActions.size(), gaps.shared);
        } else {
            LOGI("the game has its own bindings for this device's controllers (%s): nothing to translate", native.c_str());
        }
        if (!valve.empty() && g_preferFrame.load() && EmulateFrom(instance, valve, "valve", stash[valve])) {
            LOGI("the game uses the Steam Frame's controls, as the player asked");
            return;
        }
        // The game's own table, completed with the Steam Frame's controls it leaves out (any device; the player's choice of the Steam Frame's controls above comes first).
        if (!valve.empty() && !g_preferFrame.load()) CompleteNativeTables(instance, stash);
        if (valve.empty()) {
            static bool reported = false;
            if (!reported) {
                reported = true;
                WriteDetectedControls("none", {}, {});
            }
        }
        // What was kept back for the Steam Frame's controls goes to the runtime after all.
        if (g_preferFrame.load()) ReplayDeviceProfiles(instance, stash);
        return;
    }
    // The device's own family first, then the Steam Frame's. The richest suggestion of a family is the source.
    auto richest = [&](const char* const* profiles, size_t count) -> std::string {
        std::string best;
        size_t size = 0;
        for (size_t i = 0; i < count; i++) {
            auto it = stash.find(profiles[i]);
            if (it != stash.end() && it->second.size() > size) { best = profiles[i]; size = it->second.size(); }
        }
        return best;
    };
    if (g_family == Family::Pico) {
        // The game has the Steam Frame's controls: they are the ones read. A game made for the Steam Frame makes its own actions for that profile (Moss), which a table
        // translated from the Touch's would leave without a binding, and the player would find the game deaf to the controllers. Nothing is detected or asked: a Pico has
        // no profile the game knows, so both tables have to be translated and the one the game was made for goes first. The Touch's is the fallback.
        if (!valve.empty() && EmulateFrom(instance, valve, "valve", stash[valve])) {
            LOGI("the game has the Steam Frame's controls: they are translated onto this device's controllers%s", g_preferFrame.load() ? ", as the player asked" : "");
            return;
        }
        const std::string touch = richest(kMetaProfiles, sizeof(kMetaProfiles) / sizeof(*kMetaProfiles));
        if (!touch.empty() && !g_defaultTouchFailed && EmulateFrom(instance, touch, "touch", stash[touch])) return;
    }
    if (!valve.empty()) EmulateFrom(instance, valve, "valve", stash[valve]);
}

// What became of the player's choice: "applied" (also said when there was no choice to make), "fallback" (the game has what was asked for, but it could not be
// used) or "ignored" (the choice has no meaning for this device or this game).
const char* PresentedOutcome(Present present, Family family, bool native, bool valve, const std::string& used) {
    // A device whose family is unknown has nothing translated at all: the choice has no meaning there.
    if (present == Present::Frame) return !valve || family == Family::Unknown ? "ignored" : used == "frame" ? "applied" : "fallback";
    if (present == Present::Touch) return family != Family::Pico || native ? "ignored" : used == "touch" ? "applied" : "fallback";
    return "applied";
}

// A text that goes in a line of the report: no separator of the format, no control character, a sane length.
bool ReportableProfile(const std::string& name) {
    // A table whose profile could not be named ("?unnamed#1") is in the report's tables (xr_controller_tables.txt), not among the profiles the page offers.
    if (name.empty() || name.size() > 150 || name[0] == '?') return false;
    for (unsigned char c : name) if (c < 0x21 || c > 0x7e || c == '|' || c == ':') return false;
    return true;
}

// The lines of xr_profiles.txt: every profile the game gave bindings for, what the player chose, what became of it and which table is in use.
std::string ProfilesFileText(const std::vector<std::pair<std::string, size_t>>& profiles, Present present, const char* presented, const char* used,
                             const std::string& table = "", const std::vector<std::string>& tableControls = {}, const std::vector<std::string>& frameControls = {},
                             const std::vector<std::string>& touchControls = {}, const std::vector<std::string>& nativeControls = {}) {
    std::string text;
    int shown = 0;
    for (const auto& [name, count] : profiles) {
        if (shown++ >= 16) break;
        text += "profile=" + name + "|" + std::to_string(count) + "\n";
    }
    text += std::string("present=") + PresentName(present) + "\n";
    text += std::string("presented=") + presented + "\n";
    text += std::string("used=") + used + "\n";
    // The table the game is read through when it is not the Steam Frame's: its profile and the controls it binds, for the page that shows what the game really uses.
    if (!table.empty()) {
        text += "table=" + table + "\n";
        int controls = 0;
        for (const std::string& control : tableControls) {
            if (controls++ >= 40) break;
            text += "control=" + control + "\n";
        }
    }
    // The controls of the Steam Frame's table of the game, whichever table is in use: the page shows them as soon as the player chooses the Steam Frame's controls, from what the game
    // proposed at an earlier start, without another start being needed.
    int frame = 0;
    for (const std::string& control : frameControls) {
        if (frame++ >= 60) break;
        text += "frame=" + control + "\n";
    }
    // The same for the Quest's table and for the device's own, which the page needs to tell what each choice does without a start made with it.
    int touch = 0;
    for (const std::string& control : touchControls) {
        if (touch++ >= 60) break;
        text += "touch=" + control + "\n";
    }
    int own = 0;
    for (const std::string& control : nativeControls) {
        if (own++ >= 60) break;
        text += "native=" + control + "\n";
    }
    return text;
}

// Test seam: where the text goes instead of the file, when set.
void (*g_writeProfilesText)(const std::string&) = nullptr;

// Written whole or not at all: a temporary file in the same folder, then renamed over the real one, so that a reader never sees half a file.
bool WriteFileAtomically(const std::string& path, const std::string& text) {
    const std::string temporary = path + ".tmp";
    FILE* out = fopen(temporary.c_str(), "w");
    if (!out) return false;
    const bool written = fputs(text.c_str(), out) >= 0;
    const bool closed = fclose(out) == 0;
    if (!written || !closed || rename(temporary.c_str(), path.c_str()) != 0) {
        remove(temporary.c_str());
        return false;
    }
    return true;
}

// A new run starts without the report of the last one: a hook that reads it before this run wrote its own must not take an old answer for the new choice.
void RemoveStaleProfilesText(const std::string& folder) {
    if (!folder.empty()) remove((folder + "xr_profiles.txt").c_str());
}

void WriteProfilesText(const std::string& text) {
    if (g_writeProfilesText) {
        g_writeProfilesText(text);
        return;
    }
    const std::string folder = GamePortFolder();
    if (folder.empty()) return;
    WriteFileAtomically(folder + "xr_profiles.txt", text);
}

// Tells GamePort (a file of its own, next to xr_controls.txt, which is left as it was) which profiles the game gave bindings for, what the player chose and what became of it,
// and which table is used. The log gets a line for each table that was not translated (the translated one has its own, per action). Written again only when it changed.
void ReportProfiles(XrInstance instance) {
    std::unordered_map<std::string, std::vector<XrActionSuggestedBinding>> stash;
    {
        std::lock_guard<std::mutex> lock(g_mutex);
        stash = g_stash;
    }
    std::vector<std::pair<std::string, size_t>> profiles;
    bool native = false, valve = false;
    for (const auto& [profile, bindings] : stash) {
        if (IsNativeProfile(profile)) native = true;
        if (IsValveProfile(profile)) valve = true;
        if (!ReportableProfile(profile)) continue;
        profiles.push_back({profile, bindings.size()});
        if (profile != g_usedSource) {
            std::set<XrAction> distinct;
            for (const auto& binding : bindings) distinct.insert(binding.action);
            LogOnce("controller profile: " + profile + ", " + std::to_string(bindings.size()) + " binding(s), " + std::to_string(distinct.size()) + " distinct action(s)");
        }
    }
    std::sort(profiles.begin(), profiles.end());
    const std::string used = g_usedKind == "valve" ? "frame" : !g_usedKind.empty() ? g_usedKind : native ? "native" : "none";
    const Present present = static_cast<Present>(g_present.load());
    const char* outcome = PresentedOutcome(present, g_family, native, valve, used);
    // When the game is read through its own table (or the Touch's, translated), say which profile and which controls it binds: the richest profile of that kind, the same one every run.
    std::string table;
    std::vector<std::string> tableControls;
    if (used == "native" || used == "touch") {
        for (const auto& [profile, bindings] : stash) {
            const bool wanted = used == "touch" ? profile.find("touch_controller") != std::string::npos : IsNativeProfile(profile);
            if (!wanted || !ReportableProfile(profile)) continue;
            const auto better = table.empty() || bindings.size() > stash[table].size() || (bindings.size() == stash[table].size() && profile < table);
            if (better) table = profile;
        }
        if (!table.empty()) {
            tableControls = ControlsOf(instance, stash[table]);
            std::sort(tableControls.begin(), tableControls.end());
        }
    }
    std::vector<std::string> frameControls;
    {
        std::string richest;
        for (const auto& [profile, bindings] : stash) {
            if (IsValveProfile(profile) && ReportableProfile(profile) && (richest.empty() || bindings.size() > stash[richest].size() || (bindings.size() == stash[richest].size() && profile < richest))) richest = profile;
        }
        if (!richest.empty()) {
            frameControls = ControlsOf(instance, stash[richest]);
            std::sort(frameControls.begin(), frameControls.end());
        }
    }
    // The controls each of the game's tables binds (the richest profile of the kind), whatever the table in use: what each choice would read is told from them, with no start made with it.
    auto controlsOfKind = [&](bool (*wanted)(const std::string&)) {
        std::string richest;
        for (const auto& [profile, bindings] : stash) {
            if (wanted(profile) && ReportableProfile(profile) && (richest.empty() || bindings.size() > stash[richest].size() || (bindings.size() == stash[richest].size() && profile < richest))) richest = profile;
        }
        std::vector<std::string> keys;
        if (!richest.empty()) {
            keys = ControlsOf(instance, stash[richest]);
            std::sort(keys.begin(), keys.end());
        }
        return keys;
    };
    const std::vector<std::string> touchControls = controlsOfKind([](const std::string& p) { return p.find("touch_controller") != std::string::npos; });
    const std::vector<std::string> nativeControls = controlsOfKind([](const std::string& p) { return IsNativeProfile(p); });
    const std::string text = ProfilesFileText(profiles, present, outcome, used.c_str(), table, tableControls, frameControls, touchControls, nativeControls);
    LogOnce(std::string("controller profile: present=") + PresentName(present) + " presented=" + outcome + " used=" + used);
    static std::string written;
    if (text == written) return;
    written = text;
    WriteProfilesText(text);
}

// What became of each table of the game, and why, for the report (the "verdict" and "why" of controller-tables.txt), and the tables whose bindings are written first.
// Decided from what EmulateCore did: it changes nothing.
void RecordVerdicts() {
    std::unordered_map<std::string, std::vector<XrActionSuggestedBinding>> stash;
    {
        std::lock_guard<std::mutex> lock(g_mutex);
        stash = g_stash;
    }
    std::string native;
    for (const auto& [profile, bindings] : stash) {
        if (IsNativeProfile(profile) && (native.empty() || bindings.size() > stash[native].size() || (bindings.size() == stash[native].size() && profile < native))) native = profile;
    }
    const bool translated = !g_usedKind.empty();
    const std::string present = PresentName(static_cast<Present>(g_present.load()));
    for (const auto& [profile, bindings] : stash) {
        std::string verdict, why;
        if (translated && profile == g_usedSource) {
            verdict = "translated";
            why = std::string("kind=") + g_usedKind + ",present=" + present + (g_preferFrame.load() ? ",player_asked_frame" : "") + (native.empty() ? ",no_table_of_this_device" : "");
        } else if (IsNativeProfile(profile)) {
            if (translated) {
                verdict = "not_used";
                why = "another_table_translated(" + g_usedSource + ")";
            } else {
                verdict = profile == native ? "native_used" : "native_offered";
                why = profile == native ? "richest_of_this_device(" + std::to_string(bindings.size()) + ")" : "smaller_than(" + native + ")";
            }
        } else if (IsValveProfile(profile)) {
            verdict = "not_used";
            why = g_family == Family::Unknown ? "device_family_unknown" : !native.empty() ? "table_of_this_device_present" : "translation_refused_or_other_table_used";
        } else if (!profile.empty() && profile[0] == '?') {
            verdict = "not_used";
            why = "profile_not_named";
        } else {
            verdict = "handed_to_runtime";
            why = "controllers_of_another_device";
        }
        g_tables.Verdict(profile, verdict, why);
        LogOnce("controller profile: decision " + profile + ": " + verdict + " (" + why + ")");
    }
    std::vector<std::string> first;
    if (translated) first.push_back(g_usedSource);
    if (!native.empty()) first.push_back(native);
    {
        std::lock_guard<std::mutex> lock(g_mutex);
        g_tablesFirst = first;
    }
}

// Runs once the game has said everything it knows, right before it attaches its action sets, then reports what the game has and what was done.
void EmulateIfNeeded(XrInstance instance) {
    g_usedKind.clear();
    g_usedSource.clear();
    g_defaultTouchFailed = false;
    EmulateCore(instance);
    ReportProfiles(instance);
    RecordVerdicts();
    WriteControllerFiles(true);
}

// The calls that end a session or an instance: logged, so that a report shows who closed what (the game by itself, or the runtime).
XrResult XRAPI_CALL Layer_xrEndSession(XrSession session) {
    XrResult result = g_endSession(session);
    LOGI("xrEndSession -> %d", (int)result);
    return result;
}

XrResult XRAPI_CALL Layer_xrRequestExitSession(XrSession session) {
    LOGI("the game asks the runtime to end the session (xrRequestExitSession)");
    return g_requestExit(session);
}

// What a game is told of the wearer's presence when it comes back to the front (presence_replay.h), when the option is on for it.
std::mutex g_presenceMutex;
gp::PresenceReplay g_presence;

bool PresenceReplayAsked() {
    static const bool asked = [] {
        const bool on = gp::HasWorkaround(getenv("GAMEPORT_XR_WORKAROUNDS"), "presence");
        if (on) LOGI("the headset is told off then on again on each return to the front: asked for this game");
        return on;
    }();
    return asked;
}

void ForgetPresence() {
    std::lock_guard<std::mutex> lock(g_presenceMutex);
    g_presence.Reset();
}

XrResult XRAPI_CALL Layer_xrDestroySession(XrSession session) {
    LOGI("xrDestroySession");
    WriteFrameCountersFinal();
    ForgetPresence();
    g_fsr.Detach();
    gp::gpu::density::ForgetSession(session);
    {
        std::lock_guard<std::mutex> lock(g_mutex);
        g_shownAreas.clear();
        g_pendingReleases.clear();
    }
    g_passthrough = XR_NULL_HANDLE;
    g_passthroughLayer = XR_NULL_HANDLE;
    g_passthroughState.store(0);
    // The spaces of the session go with it without an xrDestroySpace each: what was kept of them, and the decision made for its stage, are not the next session's.
    {
        std::lock_guard<std::mutex> lock(g_mutex);
        g_spaceTypes.clear();
    }
    g_stageDecision.store(-1);
    g_poseLogsLeft.store(0);
    return g_destroySession(session);
}

// The names of profiles the game gave xrStringToPath and the runtime refused (g_namesMutex): when a table then comes without a name, the refused name is its witness.
std::vector<std::string> g_refusedProfileNames;
std::set<std::string> g_witnessesUsed;
// The names the layer gives the tables whose profile it could not name ("?unnamed#1"), by the game's handle for it (g_namesMutex).
std::unordered_map<XrPath, std::string> g_unnamedKeys;
int g_unnamedCount = 0;

XrResult XRAPI_CALL Layer_xrDestroyInstance(XrInstance instance) {
    LOGI("xrDestroyInstance");
    WriteFrameCountersFinal();
    ForgetPresence();
    // An instance may be destroyed with its session still there: the sharpening pass and what waits for it go first.
    g_fsr.Detach();
    {
        std::lock_guard<std::mutex> lock(g_mutex);
        g_shownAreas.clear();
        g_pendingReleases.clear();
    }
    WriteActionsText();
    WriteControllerFiles(true);
    // A game can destroy its instance and make another one in the same process (Unity stops and starts its XR subsystem): the next one starts from nothing.
    g_actionTrace.Reset();
    g_actionsWrittenMs.store(0);
    g_tables.Reset();
    g_usage.Reset();
    g_sourcesPasses.store(0);
    // The layer's set of moved buttons goes with the instance.
    {
        std::lock_guard<std::mutex> lock(g_crossMutex);
        g_crossHand.clear();
        g_anyCross.store(false);
        g_movedSet = XR_NULL_HANDLE;
        g_movedActions.clear();
        g_movedReady.store(false);
        g_movedOff.store(false);
        g_setPriorities.store(false);
        g_actionKinds.clear();
        g_activeSets.clear();
    }
    {
        std::lock_guard<std::mutex> lock(g_namesMutex);
        g_refusedProfileNames.clear();
        g_witnessesUsed.clear();
        g_unnamedKeys.clear();
        g_unnamedCount = 0;
    }
    return g_destroyInstance(instance);
}

// The game's action sets, for the report (their names and priorities): nothing is changed.
XrResult XRAPI_CALL Layer_xrCreateActionSet(XrInstance instance, const XrActionSetCreateInfo* info, XrActionSet* actionSet) {
    if (!g_createActionSet) return XR_ERROR_FUNCTION_UNSUPPORTED;
    XrResult result = g_createActionSet(instance, info, actionSet);
    if (XR_SUCCEEDED(result) && info && actionSet) {
        g_tables.Set((uint64_t)*actionSet, info->actionSetName, info->localizedActionSetName, info->priority);
        if (info->priority != 0) g_setPriorities.store(true);
        g_tablesDirty.store(true);
    }
    return result;
}

XrResult XRAPI_CALL Layer_xrCreateAction(XrActionSet actionSet, const XrActionCreateInfo* createInfo, XrAction* action) {
    XrResult result = g_createAction ? g_createAction(actionSet, createInfo, action) : XR_ERROR_FUNCTION_UNSUPPORTED;
    if (XR_SUCCEEDED(result) && createInfo && action) {
        {
            std::lock_guard<std::mutex> lock(g_actionNamesMutex);
            if (g_actionNames.size() < 2000) g_actionNames[(uint64_t)*action] = createInfo->actionName;
        }
        g_actionTrace.Register((uint64_t)*action, createInfo->actionName);
        // Its set and whether it is an on/off action, for the buttons moved to the other hand (see cross_hand.h), and whether it was made for each hand apart (DropCopies).
        bool left = false, right = false;
        for (uint32_t i = 0; createInfo->subactionPaths && i < createInfo->countSubactionPaths && i < 8; i++) {
            const std::string path = PathText(g_instance, createInfo->subactionPaths[i]);
            left = left || path == "/user/hand/left";
            right = right || path == "/user/hand/right";
        }
        {
            std::lock_guard<std::mutex> lock(g_crossMutex);
            if (g_actionKinds.size() < 4000) g_actionKinds[(uint64_t)*action] = ActionKind{(uint64_t)actionSet, createInfo->actionType == XR_ACTION_TYPE_BOOLEAN_INPUT, left && right};
        }
        // Its type, its hands and its own words, for the report's tables.
        std::vector<std::string> hands;
        for (uint32_t i = 0; createInfo->subactionPaths && i < createInfo->countSubactionPaths && i < 8; i++) hands.push_back(PathText(g_instance, createInfo->subactionPaths[i]));
        g_tables.Action((uint64_t)*action, (uint64_t)actionSet, (int)createInfo->actionType, createInfo->actionName, createInfo->localizedActionName, hands);
        g_tablesDirty.store(true);
    }
    return result;
}

// The name of a profile and where it came from: "runtime" when the runtime gives it back, "layer" when only the layer kept the game's own text for it.
std::string ProfileNameOf(XrInstance instance, XrPath path, std::string& source) {
    char text[XR_MAX_PATH_LENGTH] = {0};
    uint32_t written = 0;
    if (g_pathToString && path != XR_NULL_PATH) g_pathToString(instance, path, sizeof(text), &written, text);
    text[sizeof(text) - 1] = 0;
    if (text[0] != 0) {
        source = "runtime";
        return text;
    }
    if (path != XR_NULL_PATH) {
        std::lock_guard<std::mutex> lock(g_namesMutex);
        auto known = g_pathNames.find(path);
        if (known != g_pathNames.end()) {
            source = "layer";
            return known->second;
        }
    }
    source = "none";
    return "";
}

// A list of paths for the report: short, joined by commas, at most twelve.
std::string JoinPaths(const std::vector<std::string>& paths) {
    std::string out;
    for (size_t i = 0; i < paths.size() && i < 12; i++) out += (out.empty() ? "" : ",") + gp::ReportPath(paths[i]);
    if (paths.size() > 12) out += ",+" + std::to_string(paths.size() - 12);
    return out;
}

// The thresholds a game gives with a table (XR_VALVE_analog_threshold, XR_EXT_dpad_binding), for the report. Only read: the chain is passed on as it is.
void RecordThresholds(XrInstance instance, const std::string& key, const XrInteractionProfileSuggestedBinding* suggested) {
    const XrBaseInStructure* node = reinterpret_cast<const XrBaseInStructure*>(suggested->next);
    for (int depth = 0; node && depth < 16; depth++, node = node->next) {
        char text[160];
        if (node->type == XR_TYPE_INTERACTION_PROFILE_ANALOG_THRESHOLD_VALVE) {
            const auto* t = reinterpret_cast<const XrInteractionProfileAnalogThresholdVALVE*>(node);
            snprintf(text, sizeof(text), "on=%.2f|off=%.2f|src=XR_VALVE_analog_threshold", (double)t->onThreshold, (double)t->offThreshold);
            g_tables.Threshold(key, (uint64_t)t->action, PathText(instance, t->binding), text);
        } else if (node->type == XR_TYPE_INTERACTION_PROFILE_DPAD_BINDING_EXT) {
            const auto* d = reinterpret_cast<const XrInteractionProfileDpadBindingEXT*>(node);
            snprintf(text, sizeof(text), "force=%.2f|released=%.2f|center=%.2f|wedge=%.2f|sticky=%d|src=XR_EXT_dpad_binding", (double)d->forceThreshold,
                     (double)d->forceThresholdReleased, (double)d->centerRegion, (double)d->wedgeAngle, d->isSticky == XR_TRUE ? 1 : 0);
            g_tables.Threshold(key, 0, PathText(instance, d->binding), text);
        }
    }
}

// The name the layer keeps a table under when the runtime does not give its profile's name back (see Layer_xrSuggestInteractionProfileBindings), with the evidence.
std::string NameUnnamedTable(XrInstance instance, const XrInteractionProfileSuggestedBinding* suggested, const std::vector<std::string>& paths,
                             gp::ControllerTables::Evidence& evidence) {
    const gp::ProfileGuess guess = gp::IdentifyProfile(paths);
    std::string witness;
    {
        std::lock_guard<std::mutex> lock(g_namesMutex);
        std::vector<std::string> unused;
        for (const std::string& name : g_refusedProfileNames) if (!g_witnessesUsed.count(name)) unused.push_back(name);
        if (unused.size() == 1) witness = unused.front();
    }
    const bool frameByWitness = !witness.empty() && IsValveProfile(witness);
    const bool frame = frameByWitness || guess.profile == gp::kFrameProfileName;
    evidence.confidence = frameByWitness ? "witness" : gp::ConfidenceName(guess.confidence);
    evidence.proof = JoinPaths(guess.proof);
    evidence.counter = JoinPaths(guess.counter);
    evidence.unexplained = JoinPaths(guess.unexplained);
    for (size_t i = 0; i < guess.alternatives.size(); i++) evidence.alternatives += (i ? "," : "") + guess.alternatives[i];
    evidence.witness = std::string(suggested->interactionProfile == XR_NULL_PATH ? "handle=null" : "") +
                       (witness.empty() ? "" : std::string(suggested->interactionProfile == XR_NULL_PATH ? "," : "") + "refused_name=" + witness);
    std::string key;
    if (frame) {
        key = frameByWitness ? witness : gp::kFrameProfileName;
        evidence.source = frameByWitness ? "witness" : "deduced";
        if (frameByWitness) {
            LOGI("a profile without a name: the game named it %s, which the runtime refused: taken for it", key.c_str());
        } else {
            LOGI("a profile without a name binds controls only the Steam Frame's controllers have: taken for %s (deduced, confidence %s, from %s)", key.c_str(),
                 evidence.confidence.c_str(), evidence.proof.c_str());
        }
    } else if (!witness.empty() && !IsNativeProfile(witness)) {
        key = witness;
        evidence.source = "witness";
        LOGI("a profile without a name: the game named it %s, which the runtime refused: kept under that name", key.c_str());
    } else {
        std::lock_guard<std::mutex> lock(g_namesMutex);
        auto known = suggested->interactionProfile == XR_NULL_PATH ? g_unnamedKeys.end() : g_unnamedKeys.find(suggested->interactionProfile);
        if (known != g_unnamedKeys.end()) {
            key = known->second;
        } else {
            key = "?unnamed#" + std::to_string(std::min(++g_unnamedCount, 99));
            if (suggested->interactionProfile != XR_NULL_PATH && g_unnamedKeys.size() < 64) g_unnamedKeys[suggested->interactionProfile] = key;
        }
        evidence.source = "none";
    }
    if (!witness.empty() && key == witness) {
        std::lock_guard<std::mutex> lock(g_namesMutex);
        g_witnessesUsed.insert(witness);
    }
    if (!frame && key[0] == '?') {
        LOGI("a profile without a name, kept as %s: not taken for any profile (%s)%s%s", key.c_str(), evidence.confidence.c_str(),
             evidence.alternatives.empty() ? "" : "; it fits ", evidence.alternatives.c_str());
    }
    (void)instance;
    return key;
}

XrResult XRAPI_CALL Layer_xrSuggestInteractionProfileBindings(XrInstance instance, const XrInteractionProfileSuggestedBinding* given) {
    // The button recorder is a test run: the game's own bindings are left out, so its profile does not replace the recorder's.
    if (RecorderOn()) return XR_SUCCESS;
    // Plugin turned off: the Steam Frame's d-pad bindings are left out (see FrameDpadOff). The rest of the chain sees the table the game would have made without the extension.
    const XrInteractionProfileSuggestedBinding* suggested = given;
    XrInteractionProfileSuggestedBinding withoutDpad;
    std::vector<XrActionSuggestedBinding> keptBindings;
    if (given && g_pathToString && FrameDpadOff()) {
        for (uint32_t i = 0; given->suggestedBindings && i < given->countSuggestedBindings; i++) {
            if (PathText(instance, given->suggestedBindings[i].binding).find("/dpad_") == std::string::npos) keptBindings.push_back(given->suggestedBindings[i]);
        }
        // A table that would be left with nothing is given as it is: an empty one is refused by the runtime.
        if (!keptBindings.empty() && keptBindings.size() != given->countSuggestedBindings) {
            LOGI("xrSuggestInteractionProfileBindings: %u d-pad bindings left out (plugin off)", given->countSuggestedBindings - (uint32_t)keptBindings.size());
            withoutDpad = *given;
            withoutDpad.suggestedBindings = keptBindings.data();
            withoutDpad.countSuggestedBindings = (uint32_t)keptBindings.size();
            suggested = &withoutDpad;
        }
    }
    std::string profile;
    size_t actions = 0;
    if (suggested && g_pathToString) {
        gp::ControllerTables::Evidence evidence;
        profile = ProfileNameOf(instance, suggested->interactionProfile, evidence.source);
        std::vector<std::string> paths;
        std::vector<std::pair<uint64_t, std::string>> bound;
        std::set<XrAction> distinct;
        for (uint32_t i = 0; suggested->suggestedBindings && i < suggested->countSuggestedBindings; i++) {
            const std::string path = PathText(instance, suggested->suggestedBindings[i].binding);
            distinct.insert(suggested->suggestedBindings[i].action);
            // What the game bound each action to, for the report of what each answered.
            g_actionTrace.Bind((uint64_t)suggested->suggestedBindings[i].action, path, false);
            if (paths.size() < 4000) paths.push_back(path);
            bound.push_back({(uint64_t)suggested->suggestedBindings[i].action, path});
        }
        actions = distinct.size();
        // A runtime that does not know a profile may not give its name back (Unreal games ask for the Steam Frame's that way): the name the game tried, or its
        // controls, tell. What tells is kept for the report; a table nothing names is kept under a name of its own ("?unnamed#1"), never under another's.
        if (profile.empty()) profile = NameUnnamedTable(instance, suggested, paths, evidence);
        g_tables.Profile(profile, evidence, bound);
        RecordThresholds(instance, profile, suggested);
        g_tablesDirty.store(true);
        std::lock_guard<std::mutex> lock(g_mutex);
        g_stash[profile].assign(suggested->suggestedBindings, suggested->suggestedBindings + suggested->countSuggestedBindings);
        g_profileHandles[profile] = suggested->interactionProfile;
    }
    // When the player wants the Steam Frame's controls, the game's own tables for the device's controllers are kept back until it attaches its actions:
    // if it has the Steam Frame's, these are then given to the runtime on the device's profile, which is the only one it knows, so it is the one in use.
    if (suggested && g_preferFrame.load() && !profile.empty() && IsNativeProfile(profile)) {
        LOGI("xrSuggestInteractionProfileBindings(%s, %u bindings, %zu actions) -> kept back", profile.c_str(), suggested->countSuggestedBindings, actions);
        g_tables.Answer(profile, "kept_back");
        return XR_SUCCESS;
    }
    // Pico's runtime does not answer "path unsupported" for the Steam Frame's profile, which it does not know: it crashes inside itself (a null name copied) at the
    // first table it is given for it (Moss, Metro). That table is kept, as for any profile the device does not have, and translated onto the device's own controllers
    // when the game attaches its actions.
    if (suggested && g_family == Family::Pico && IsValveProfile(profile)) {
        LOGI("xrSuggestInteractionProfileBindings(%s, %u bindings, %zu actions) -> kept for the translation: this runtime does not know that profile", profile.c_str(),
             suggested->countSuggestedBindings, actions);
        g_tables.Answer(profile, "kept");
        return XR_SUCCESS;
    }
    if (suggested) {
        // Said before the call, so that a crash inside the runtime leaves the name of the profile in the log.
        LOGI("xrSuggestInteractionProfileBindings(%s, %u bindings, %zu actions): handed to the runtime", profile.empty() ? "<unnamed profile>" : profile.c_str(),
             suggested->countSuggestedBindings, actions);
    }
    XrResult result = SuggestTolerant(instance, suggested, profile.c_str());
    if (suggested) {
        LOGI("xrSuggestInteractionProfileBindings(%s, %u bindings, %zu actions) -> %d", profile.empty() ? "<unnamed profile>" : profile.c_str(),
             suggested->countSuggestedBindings, actions, (int)result);
        g_tables.Answer(profile, std::to_string((int)result));
    }
    // A profile the device does not have is not an error worth failing the game over: it may be translated later.
    if (result == XR_ERROR_PATH_UNSUPPORTED && g_family != Family::Unknown && !IsNativeProfile(profile)) return XR_SUCCESS;
    return result;
}

// Remembers the names of the interaction profiles the game creates, in case the runtime does not give them back.
XrResult XRAPI_CALL Layer_xrStringToPath(XrInstance instance, const char* pathString, XrPath* path) {
    if (!g_stringToPath) return XR_ERROR_HANDLE_INVALID;
    XrResult result = g_stringToPath(instance, pathString, path);
    // A name the runtime refuses is kept too: a table that then comes without a name is told by it (see NameUnnamedTable).
    if (XR_FAILED(result) && pathString && strncmp(pathString, "/interaction_profiles/", 22) == 0) {
        bool told = false;
        {
            std::lock_guard<std::mutex> lock(g_namesMutex);
            const std::string name = gp::ReportField(pathString, 150);
            if (g_refusedProfileNames.size() < 16 && std::find(g_refusedProfileNames.begin(), g_refusedProfileNames.end(), name) == g_refusedProfileNames.end()) {
                g_refusedProfileNames.push_back(name);
                told = true;
            }
        }
        if (told) LOGI("the runtime refused the game's name of a profile, %s: %d", pathString, (int)result);
    }
    if (XR_SUCCEEDED(result) && pathString && path && strncmp(pathString, "/interaction_profiles/", 22) == 0) {
        std::lock_guard<std::mutex> lock(g_namesMutex);
        g_pathNames[*path] = pathString;
    }
    return result;
}

int64_t PresenceNowMs() { return std::chrono::duration_cast<std::chrono::milliseconds>(std::chrono::steady_clock::now().time_since_epoch()).count(); }

// Watches the events: the runtime announces a recentering with one, and what the game does with it is the game's. The first ones are written in the log. The only event the layer
// makes itself is the wearer's presence, off then on after a return to the front, for a game the option is on for.
XrResult XRAPI_CALL Layer_xrPollEvent(XrInstance instance, XrEventDataBuffer* data) {
    XrResult result = g_pollEvent(instance, data);
    if (data) {
        std::lock_guard<std::mutex> lock(g_presenceMutex);
        if (result == XR_SUCCESS && data->type == XR_TYPE_EVENT_DATA_SESSION_STATE_CHANGED) {
            const auto* change = reinterpret_cast<const XrEventDataSessionStateChanged*>(data);
            g_presence.State((uint64_t)change->session, (int)change->state, PresenceNowMs());
        } else if (result == XR_SUCCESS && data->type == XR_TYPE_EVENT_DATA_USER_PRESENCE_CHANGED_EXT) {
            const auto* change = reinterpret_cast<const XrEventDataUserPresenceChangedEXT*>(data);
            g_presence.Presence((uint64_t)change->session, change->isUserPresent == XR_TRUE);
            LOGI("the runtime says the headset is %s", change->isUserPresent == XR_TRUE ? "worn" : "not worn");
        } else if (result == XR_EVENT_UNAVAILABLE && PresenceReplayAsked()) {
            // Only when the runtime has nothing of its own to say, so the order of its events is kept.
            uint64_t session = 0;
            bool present = false;
            if (g_presence.Take(PresenceNowMs(), session, present)) {
                auto* said = reinterpret_cast<XrEventDataUserPresenceChangedEXT*>(data);
                said->type = XR_TYPE_EVENT_DATA_USER_PRESENCE_CHANGED_EXT;
                said->next = nullptr;
                said->session = (XrSession)session;
                said->isUserPresent = present ? XR_TRUE : XR_FALSE;
                LOGI("the game is told that the headset is %s: it just came back to the front", present ? "worn again" : "not worn");
                return XR_SUCCESS;
            }
        }
    }
    // Every kind of event the game is sent, the first three times it comes (the ones below say more about themselves).
    if (result == XR_SUCCESS && data) {
        static std::mutex seenMutex;
        static std::unordered_map<int, int> seen;
        std::lock_guard<std::mutex> lock(seenMutex);
        if (++seen[(int)data->type] <= 3) LOGI("event of type %d received (time %d)", (int)data->type, seen[(int)data->type]);
    }
    // The states of the session, in order: what the game was told, and when, tells where a game that quits or never shows an image stopped.
    if (result == XR_SUCCESS && data && data->type == XR_TYPE_EVENT_DATA_SESSION_STATE_CHANGED) {
        const auto* change = reinterpret_cast<const XrEventDataSessionStateChanged*>(data);
        LOGI("session state -> %d (1 idle, 2 ready, 3 synchronized, 4 visible, 5 focused, 6 stopping, 7 loss pending, 8 exiting)", (int)change->state);
        // With the focus, the controls the runtime binds to the game's actions can be read (see ReadBoundSources).
        if (change->state == XR_SESSION_STATE_FOCUSED) g_sourcesDue.store(true);
    } else if (result == XR_SUCCESS && data && data->type == XR_TYPE_EVENT_DATA_INSTANCE_LOSS_PENDING) {
        LOGI("the runtime announces that the instance will be lost");
    } else if (result == XR_SUCCESS && data && data->type == XR_TYPE_EVENT_DATA_INTERACTION_PROFILE_CHANGED) {
        LOGI("the runtime announces a change of the interaction profile in use");
        NoteActiveProfiles(reinterpret_cast<const XrEventDataInteractionProfileChanged*>(data)->session);
    }
    if (result == XR_SUCCESS && data && data->type == XR_TYPE_EVENT_DATA_REFERENCE_SPACE_CHANGE_PENDING) {
        const auto* change = reinterpret_cast<const XrEventDataReferenceSpaceChangePending*>(data);
        static std::atomic<int> logged{0};
        if (logged.fetch_add(1) < 20) {
            LOGI("the runtime announces a change of the reference space (type %d, new pose %s): the game is to recenter on it", (int)change->referenceSpaceType,
                 change->poseValid ? "given" : "not given");
        }
        g_poseLogsLeft.store(3);
        g_nextPoseLogMs.store(0);
    }
    return result;
}

// ---------------------------------------------------------------------------------------------------------------------------------------------------------
// Button recorder: a test that tells which control of the device's controllers answers to each button, whatever the game binds. The file xr_record_buttons.txt in the
// game's folder turns it on. The game's own bindings are then left out (it is a test run: the game hears nothing), and the layer makes its own actions for every
// control of the Pico 4 controller (and the simple profile), attaches them with the game's sets, and writes a line "REC <path> = <value>" at each change.
// ---------------------------------------------------------------------------------------------------------------------------------------------------------
bool RecorderOn() {
    static int on = -1;
    if (on < 0) {
        FILE* file = fopen((GamePortFolder() + "xr_record_buttons.txt").c_str(), "r");
        on = file ? 1 : 0;
        if (file) fclose(file);
    }
    return on == 1;
}

struct RecInput {
    std::string path;
    int kind;  // 0 on/off, 1 a value, 2 a stick (two values)
    XrAction action = XR_NULL_HANDLE;
    float last[2] = {0, 0};
    bool seen = false;
};
std::vector<RecInput> g_rec;
XrActionSet g_recSet = XR_NULL_HANDLE;
std::atomic<bool> g_recReady{false};

void SetUpRecorder(XrInstance instance) {
    if (!g_createActionSet || !g_createAction || !g_stringToPath || !g_suggestBindings) {
        LOGI("REC cannot start: the runtime lacks a function the recorder needs");
        return;
    }
    XrActionSetCreateInfo setInfo{XR_TYPE_ACTION_SET_CREATE_INFO};
    strcpy(setInfo.actionSetName, "gpbuttons");
    strcpy(setInfo.localizedActionSetName, "GamePort buttons");
    if (XR_FAILED(g_createActionSet(instance, &setInfo, &g_recSet))) {
        LOGI("REC cannot start: the action set was refused");
        return;
    }
    const char* hands[2] = {"left", "right"};
    struct Control { const char* name; int kind; bool left; bool right; };
    const Control controls[] = {
        {"x/click", 0, true, false}, {"x/touch", 0, true, false}, {"y/click", 0, true, false}, {"y/touch", 0, true, false}, {"menu/click", 0, true, false},
        {"a/click", 0, false, true}, {"a/touch", 0, false, true}, {"b/click", 0, false, true}, {"b/touch", 0, false, true}, {"system/click", 0, false, true},
        {"squeeze/click", 0, true, true}, {"squeeze/value", 1, true, true}, {"trigger/click", 0, true, true}, {"trigger/value", 1, true, true}, {"trigger/touch", 0, true, true},
        {"thumbstick", 2, true, true}, {"thumbstick/click", 0, true, true}, {"thumbstick/touch", 0, true, true}, {"thumbrest/touch", 0, true, true},
    };
    for (int hand = 0; hand < 2; hand++) {
        for (const Control& control : controls) {
            if ((hand == 0 && !control.left) || (hand == 1 && !control.right)) continue;
            RecInput input;
            input.path = std::string("/user/hand/") + hands[hand] + "/input/" + control.name;
            input.kind = control.kind;
            XrActionCreateInfo info{XR_TYPE_ACTION_CREATE_INFO};
            snprintf(info.actionName, sizeof(info.actionName), "r%02d", (int)g_rec.size());
            snprintf(info.localizedActionName, sizeof(info.localizedActionName), "%s", input.path.c_str());
            info.actionType = control.kind == 0 ? XR_ACTION_TYPE_BOOLEAN_INPUT : control.kind == 1 ? XR_ACTION_TYPE_FLOAT_INPUT : XR_ACTION_TYPE_VECTOR2F_INPUT;
            if (XR_FAILED(g_createAction(g_recSet, &info, &input.action))) continue;
            g_rec.push_back(input);
        }
    }
    // Bindings on the Pico 4 controller's profile, and the simple one (its menu and select), each refused path left out by SuggestTolerant.
    const char* profiles[] = {"/interaction_profiles/bytedance/pico4_controller", "/interaction_profiles/khr/simple_controller"};
    for (const char* profile : profiles) {
        std::vector<XrActionSuggestedBinding> bindings;
        for (const RecInput& input : g_rec) {
            const bool simple = strstr(profile, "simple") != nullptr;
            if (simple && input.path.find("/input/menu/click") == std::string::npos && input.path.find("/input/trigger/click") == std::string::npos) continue;
            // The simple profile calls the trigger "select".
            std::string path = input.path;
            if (simple && path.find("/input/trigger/click") != std::string::npos) path.replace(path.find("trigger/click"), 13, "select/click");
            XrActionSuggestedBinding binding{input.action, XR_NULL_PATH};
            if (XR_FAILED(g_stringToPath(instance, path.c_str(), &binding.binding))) continue;
            bindings.push_back(binding);
        }
        XrInteractionProfileSuggestedBinding suggestion{XR_TYPE_INTERACTION_PROFILE_SUGGESTED_BINDING};
        if (XR_FAILED(g_stringToPath(instance, profile, &suggestion.interactionProfile))) continue;
        suggestion.countSuggestedBindings = (uint32_t)bindings.size();
        suggestion.suggestedBindings = bindings.data();
        LOGI("REC bindings on %s: %u asked -> %d", profile, suggestion.countSuggestedBindings, (int)SuggestTolerant(instance, &suggestion, profile));
    }
}

// The layer's set of moved buttons (see cross_hand.h) and how many it holds, when it holds any.
XrActionSet MovedSet(size_t* count) {
    std::lock_guard<std::mutex> lock(g_crossMutex);
    *count = g_movedActions.size();
    return g_movedActions.empty() ? XR_NULL_HANDLE : g_movedSet;
}

XrResult XRAPI_CALL Layer_xrAttachSessionActionSets(XrSession session, const XrSessionActionSetsAttachInfo* info) {
    if (RecorderOn() && info) {
        SetUpRecorder(g_instance);
        std::vector<XrActionSet> sets(info->actionSets, info->actionSets + info->countActionSets);
        if (g_recSet != XR_NULL_HANDLE) sets.push_back(g_recSet);
        XrSessionActionSetsAttachInfo more = *info;
        more.countActionSets = (uint32_t)sets.size();
        more.actionSets = sets.data();
        const XrResult result = g_attachActionSets(session, &more);
        g_recReady.store(XR_SUCCEEDED(result) && g_recSet != XR_NULL_HANDLE);
        LOGI("REC attached %zu inputs with the game's %u sets -> %d", g_rec.size(), info->countActionSets, (int)result);
        return result;
    }
    EmulateIfNeeded(g_instance);
    // The buttons the translation moved to the other hand are heard through the layer's own set, attached with the game's.
    size_t buttons = 0;
    const XrActionSet moved = info ? MovedSet(&buttons) : XR_NULL_HANDLE;
    if (moved == XR_NULL_HANDLE) return g_attachActionSets(session, info);
    std::vector<XrActionSet> sets(info->actionSets, info->actionSets + info->countActionSets);
    sets.push_back(moved);
    XrSessionActionSetsAttachInfo more = *info;
    more.countActionSets = (uint32_t)sets.size();
    more.actionSets = sets.data();
    XrResult result = g_attachActionSets(session, &more);
    if (XR_SUCCEEDED(result)) {
        g_movedReady.store(true);
        LOGI("moved buttons: the layer's set of %zu button(s) is attached with the game's %u set(s)", buttons, info->countActionSets);
        return result;
    }
    // Refused with the layer's set: the tables are given again with the moved buttons bound to the game's actions, as before the layer had its own, and the game's sets
    // are attached alone.
    LOGI("moved buttons: the runtime refused the layer's set with the game's (%d): the buttons go back to the game's actions", (int)result);
    g_movedOff.store(true);
    // An earlier session of this instance may have had the layer's set: it is not attached to this one, so it is no longer synced.
    g_movedReady.store(false);
    EmulateIfNeeded(g_instance);
    return g_attachActionSets(session, info);
}

// The sets the game made active, with the hand it named for each, for the moved buttons (see cross_hand.h).
void NoteActiveSets(const XrActionsSyncInfo* info) {
    gp::ActiveSets active;
    for (uint32_t i = 0; info && info->activeActionSets && i < info->countActiveActionSets && i < 32; i++) {
        const XrActiveActionSet& set = info->activeActionSets[i];
        active.emplace_back((uint64_t)set.actionSet, set.subactionPath == XR_NULL_PATH ? "" : HoldHandOf(set.subactionPath));
    }
    std::lock_guard<std::mutex> lock(g_crossMutex);
    g_activeSets.swap(active);
}

XrResult XRAPI_CALL Layer_xrSyncActions(XrSession session, const XrActionsSyncInfo* info) {
    const bool moved = g_movedReady.load();
    if (moved) NoteActiveSets(info);
    if ((!g_recReady.load() && !moved) || !info) {
        const XrResult result = g_syncActions(session, info);
        if (result == XR_SUCCESS) ReadBoundSources(session);
        return result;
    }
    std::vector<XrActiveActionSet> sets(info->activeActionSets, info->activeActionSets + info->countActiveActionSets);
    if (moved) sets.push_back(XrActiveActionSet{g_movedSet, XR_NULL_PATH});
    if (!g_recReady.load()) {
        XrActionsSyncInfo more = *info;
        more.countActiveActionSets = (uint32_t)sets.size();
        more.activeActionSets = sets.data();
        const XrResult result = g_syncActions(session, &more);
        if (result == XR_SUCCESS) ReadBoundSources(session);
        return result;
    }
    sets.push_back(XrActiveActionSet{g_recSet, XR_NULL_PATH});
    XrActionsSyncInfo more = *info;
    more.countActiveActionSets = (uint32_t)sets.size();
    more.activeActionSets = sets.data();
    const XrResult result = g_syncActions(session, &more);
    if (XR_FAILED(result)) return result;
    for (RecInput& input : g_rec) {
        XrActionStateGetInfo get{XR_TYPE_ACTION_STATE_GET_INFO, nullptr, input.action, XR_NULL_PATH};
        float now[2] = {0, 0};
        bool active = false;
        if (input.kind == 0 && g_getActionBoolean) {
            XrActionStateBoolean state{XR_TYPE_ACTION_STATE_BOOLEAN};
            if (XR_SUCCEEDED(g_getActionBoolean(session, &get, &state))) { active = state.isActive == XR_TRUE; now[0] = state.currentState ? 1.f : 0.f; }
        } else if (input.kind == 1 && g_getActionFloat) {
            XrActionStateFloat state{XR_TYPE_ACTION_STATE_FLOAT};
            if (XR_SUCCEEDED(g_getActionFloat(session, &get, &state))) { active = state.isActive == XR_TRUE; now[0] = state.currentState; }
        } else if (input.kind == 2 && g_getActionVector2) {
            XrActionStateVector2f state{XR_TYPE_ACTION_STATE_VECTOR2F};
            if (XR_SUCCEEDED(g_getActionVector2(session, &get, &state))) { active = state.isActive == XR_TRUE; now[0] = state.currentState.x; now[1] = state.currentState.y; }
        }
        if (!input.seen) {
            input.seen = true;
            LOGI("REC %s is %s", input.path.c_str(), active ? "bound" : "not bound");
        }
        if (!active) continue;
        const bool changed = input.kind == 0 ? now[0] != input.last[0] : (fabsf(now[0] - input.last[0]) > 0.25f || fabsf(now[1] - input.last[1]) > 0.25f);
        if (!changed) continue;
        input.last[0] = now[0];
        input.last[1] = now[1];
        if (input.kind == 2) LOGI("REC %s = %.2f, %.2f", input.path.c_str(), now[0], now[1]);
        else LOGI("REC %s = %.2f", input.path.c_str(), now[0]);
    }
    return result;
}

// While a translation is on, the game is told that the profile it knows is the one in use.
XrResult XRAPI_CALL Layer_xrGetCurrentInteractionProfile(XrSession session, XrPath userPath, XrInteractionProfileState* state) {
    XrResult result = g_getCurrentProfile(session, userPath, state);
    static std::atomic<int> logged{0};
    const bool log = logged.fetch_add(1) < 8;
    if (XR_SUCCEEDED(result) && state && g_emulating.load() && state->interactionProfile != XR_NULL_PATH) {
        const std::string actual = PathText(g_instance, state->interactionProfile);
        const bool replaced = IsNativeProfile(actual);
        if (replaced) state->interactionProfile = g_emulatedSourcePath;
        // What the game is told, by its name: the table really served (the Steam Frame's, the Touch's), or no profile when the game's own handle for it was null.
        std::string told;
        if (replaced) {
            std::lock_guard<std::mutex> lock(g_mutex);
            told = g_emulatedSourcePath == XR_NULL_PATH ? std::string("no profile (the game's own handle for its table is null)") : g_toldName.empty() ? std::string("its own table's profile") : g_toldName;
        } else {
            told = "the same";
        }
        if (log) LOGI("the game asks which controllers are in use (%s): the runtime says %s, the game is told %s", PathText(g_instance, userPath).c_str(), actual.c_str(), told.c_str());
        if (log) g_tables.Active(gp::ReportPath(PathText(g_instance, userPath)), actual, told);
    } else if (log && state) {
        LOGI("the game asks which controllers are in use (%s): %s", PathText(g_instance, userPath).c_str(), g_emulating.load() ? "no profile yet" : "left as the runtime says");
        if (XR_SUCCEEDED(result) && state->interactionProfile != XR_NULL_PATH) {
            g_tables.Active(gp::ReportPath(PathText(g_instance, userPath)), PathText(g_instance, state->interactionProfile), "the same");
        }
    }
    return result;
}

// A vibration the game asks for, at the strength the player chose for this game. Only the amplitude of a plain vibration changes; any other kind of haptic goes through as it is.
XrResult XRAPI_CALL Layer_xrApplyHapticFeedback(XrSession session, const XrHapticActionInfo* actionInfo, const XrHapticBaseHeader* haptic) {
    if (!g_applyHaptic) return XR_ERROR_FUNCTION_UNSUPPORTED;
    if (actionInfo) g_usage.Haptic((uint64_t)actionInfo->action);
    const int percent = g_hapticPercent.load();
    if (percent == 100 || !haptic || haptic->type != XR_TYPE_HAPTIC_VIBRATION) return g_applyHaptic(session, actionInfo, haptic);
    XrHapticVibration scaled = *reinterpret_cast<const XrHapticVibration*>(haptic);
    scaled.amplitude = gp::ScaleHapticAmplitude(scaled.amplitude, percent);
    return g_applyHaptic(session, actionInfo, reinterpret_cast<const XrHapticBaseHeader*>(&scaled));
}

// Meta's own plugins (the Unity "Meta XR" feature, OVRPlugin) switch themselves off on a runtime that is not Meta's, by its name, and the hooks they put on the game's
// OpenXR calls then call functions that were never bound. A game can be shown the name of Meta's runtime instead (the file xr_runtime_name.txt of the game's folder, one
// word): the layer's own decisions keep reading the real one.
std::string SpokenRuntimeName() {
    static std::string cached;
    static std::atomic<int> state{-1};
    int value = state.load();
    if (value < 0) {
        std::string name;
        FILE* in = fopen((GamePortFolder() + "xr_runtime_name.txt").c_str(), "r");
        if (in) {
            int c;
            while ((c = fgetc(in)) != EOF && c != '\n' && c != '\r' && name.size() < XR_MAX_RUNTIME_NAME_SIZE - 1) name += (char)c;
            fclose(in);
        }
        // Without the file: the Steam Frame's own, for a game that is shown one (see workarounds.h).
        if (name.empty() && gp::ShowsSteamFrame(getenv("GAMEPORT_XR_WORKAROUNDS"))) name = gp::kFrameRuntimeName;
        // Else a Pico shows the name of Meta's runtime to a game that carries Meta's OVRPlugin (it is loaded already, the game loads it before OpenXR).
        const char* family = getenv("GAMEPORT_XR_FAMILY");
        std::string lowered = family ? family : "";
        for (char& ch : lowered) ch = (char)tolower((unsigned char)ch);
        if (name.empty() && lowered.find("pico") != std::string::npos && dlopen("libOVRPlugin.so", RTLD_NOLOAD | RTLD_LAZY)) name = "Oculus";
        cached = name;
        state.store(1);
        return cached;
    }
    return cached;
}

// The headset name and vendor the game is shown, "name|vendor id": the test file xr_system_name.txt first, else what GamePort chose for the game (GAMEPORT_XR_SYSTEM_NAME, set by the hook:
// on a Pico, a game that reads the Quest's controls is called "Oculus Quest2", 10291, the name OVRPort's loader shows, because such a game picks the pictures of its controllers from it).
XrResult XRAPI_CALL Layer_xrGetSystemProperties(XrInstance instance, XrSystemId systemId, XrSystemProperties* properties) {
    const XrResult result = g_getSystemProperties(instance, systemId, properties);
    if (XR_SUCCEEDED(result) && properties) {
        std::string text = TestFileText("xr_system_name.txt");
        const bool fromTestFile = !text.empty();
        if (!fromTestFile) {
            const char* chosen = getenv("GAMEPORT_XR_SYSTEM_NAME");
            if (gp::ShowsSteamFrame(getenv("GAMEPORT_XR_WORKAROUNDS"))) text = gp::kFrameSystemName;
            else if (chosen && chosen[0]) text = chosen;
        }
        if (!text.empty()) {
            const size_t bar = text.find('|');
            const std::string name = text.substr(0, bar);
            const unsigned vendor = bar == std::string::npos ? properties->vendorId : (unsigned)strtoul(text.c_str() + bar + 1, nullptr, 10);
            static std::atomic<bool> told{false};
            if (!told.exchange(true)) LOGI("the headset is called '%s', vendor %u, to the game (it is '%s', vendor %u; %s)", name.c_str(), vendor, properties->systemName, properties->vendorId, fromTestFile ? "test file" : "chosen by GamePort");
            snprintf(properties->systemName, sizeof(properties->systemName), "%s", name.c_str());
            properties->vendorId = vendor;
        }
    }
    return result;
}

// Test file xr_hide_vulkan_device_extensions.txt (names separated by spaces): these extensions are not enabled on the Vulkan device the runtime creates for the game.
XrResult XRAPI_CALL Layer_xrCreateVulkanDeviceKHR(XrInstance instance, const XrVulkanDeviceCreateInfoKHR* createInfo, VkDevice* vulkanDevice, VkResult* vulkanResult) {
    const std::string text = TestFileText("xr_hide_vulkan_device_extensions.txt");
    if (text.empty() || !createInfo || !createInfo->vulkanCreateInfo) return g_createVulkanDevice(instance, createInfo, vulkanDevice, vulkanResult);
    std::set<std::string> hidden;
    std::string word;
    for (char ch : text + " ") {
        if (ch == ' ' || ch == ',' || ch == ';') { if (!word.empty()) hidden.insert(word); word.clear(); } else word += ch;
    }
    XrVulkanDeviceCreateInfoKHR info = *createInfo;
    VkDeviceCreateInfo device = *createInfo->vulkanCreateInfo;
    std::vector<const char*> kept;
    for (uint32_t i = 0; i < device.enabledExtensionCount; i++) {
        if (hidden.count(device.ppEnabledExtensionNames[i])) {
            LOGI("vulkan device extension %s not passed on (test file)", device.ppEnabledExtensionNames[i]);
            continue;
        }
        kept.push_back(device.ppEnabledExtensionNames[i]);
    }
    device.enabledExtensionCount = (uint32_t)kept.size();
    device.ppEnabledExtensionNames = kept.data();
    info.vulkanCreateInfo = &device;
    return g_createVulkanDevice(instance, &info, vulkanDevice, vulkanResult);
}

XrResult XRAPI_CALL Layer_xrGetInstanceProperties(XrInstance instance, XrInstanceProperties* properties) {
    const XrResult result = g_getInstanceProperties(instance, properties);
    if (XR_SUCCEEDED(result) && properties) {
        const std::string spoken = SpokenRuntimeName();
        if (!spoken.empty()) {
            static std::atomic<bool> told{false};
            if (!told.exchange(true)) LOGI("the runtime is called '%s' to the game (it is '%s')", spoken.c_str(), properties->runtimeName);
            snprintf(properties->runtimeName, sizeof(properties->runtimeName), "%s", spoken.c_str());
        }
    }
    return result;
}

// The foveation that follows the eyes (Meta): a device without eye tracking, every Quest but the Pro, does not give the function, and the layer leaves the extension out on a Pico. A game made for
// the Steam Frame that reads it on every frame, to wait for the centre of the gaze, then logs a failure on each frame and may never go past that wait (Dawn of the Robot Empire: the first
// answer, "not valid", left its render warm-up waiting for a valid centre forever, a black screen with the controllers shown). The answer is a gaze held in the middle of the view: success, the
// state valid, the centre at (0, 0), which for a game is a fixed foveation. A device that does have the function is never answered by this (see Layer_xrGetInstanceProcAddr).
XrResult XRAPI_CALL Layer_xrGetFoveationEyeTrackedStateMETA(XrSession, XrFoveationEyeTrackedStateMETA* foveationState) {
    static std::atomic<long> answers{0};
    const long count = ++answers;
    if (count == 1) LOGI("eye-tracked foveation: the device has no such function, the game is answered with a gaze held in the middle of the view");
    else if (count == 1000) LOGI("eye-tracked foveation: answered with a centred gaze 1000 times");
    if (!foveationState) return XR_ERROR_VALIDATION_FAILURE;
    for (XrVector2f& center : foveationState->foveationCenter) center = XrVector2f{0.0f, 0.0f};
    foveationState->flags = XR_FOVEATION_EYE_TRACKED_STATE_VALID_BIT_META;
    return XR_SUCCESS;
}

// The performance counters (XR_META_performance_metrics), which Valve's Unreal plugin for the Steam Frame may require: without the extension the engine leaves the whole plugin out, and with it the
// knowledge that the device is a headset; it then presents to the Android window, for which it has no image, and crashes on its first frame (Sushi Ben on a Pico). The plugin calls the functions
// without looking whether it got them, so a runtime that lacks the extension is completed by these: no counter exists, and the state is only remembered. They are given only when the layer offered
// the extension and kept it from the runtime (g_metricsOffered, set when the instance is made).
std::atomic<bool> g_metricsOffered{false};
std::atomic<XrBool32> g_metricsEnabled{XR_FALSE};

XrResult XRAPI_CALL Layer_xrEnumeratePerformanceMetricsCounterPathsMETA(XrInstance, uint32_t, uint32_t* count, XrPath*) {
    if (!count) return XR_ERROR_VALIDATION_FAILURE;
    *count = 0;
    return XR_SUCCESS;
}

XrResult XRAPI_CALL Layer_xrSetPerformanceMetricsStateMETA(XrSession, const XrPerformanceMetricsStateMETA* state) {
    if (!state) return XR_ERROR_VALIDATION_FAILURE;
    g_metricsEnabled.store(state->enabled);
    return XR_SUCCESS;
}

XrResult XRAPI_CALL Layer_xrGetPerformanceMetricsStateMETA(XrSession, XrPerformanceMetricsStateMETA* state) {
    if (!state) return XR_ERROR_VALIDATION_FAILURE;
    state->enabled = g_metricsEnabled.load();
    return XR_SUCCESS;
}

// No path was listed, so none can be asked for.
XrResult XRAPI_CALL Layer_xrQueryPerformanceMetricsCounterMETA(XrSession, XrPath, XrPerformanceMetricsCounterMETA* counter) {
    return counter ? XR_ERROR_PATH_UNSUPPORTED : XR_ERROR_VALIDATION_FAILURE;
}

XrResult XRAPI_CALL Layer_xrGetInstanceProcAddr(XrInstance instance, const char* name, PFN_xrVoidFunction* function) {
    // The loader can ask before the instance exists, or after the chain was rebuilt: nothing below us yet.
    if (!g_nextGetInstanceProcAddr) {
        if (function) *function = nullptr;
        return XR_ERROR_HANDLE_INVALID;
    }
    struct Entry { const char* name; PFN_xrVoidFunction fn; };
    static const Entry entries[] = {
        {"xrCreateReferenceSpace", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrCreateReferenceSpace)},
        {"xrDestroySpace", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrDestroySpace)},
        {"xrLocateSpace", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrLocateSpace)},
        {"xrLocateSpaces", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrLocateSpaces)},
        {"xrLocateViews", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrLocateViews)},
        {"xrEndFrame", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrEndFrame)},
        {"xrBeginFrame", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrBeginFrame)},
        {"xrEnumerateEnvironmentBlendModes", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrEnumerateEnvironmentBlendModes)},
        {"xrGetInstanceProperties", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrGetInstanceProperties)},
        {"xrGetSystemProperties", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrGetSystemProperties)},
        {"xrCreateVulkanDeviceKHR", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrCreateVulkanDeviceKHR)},
        {"xrWaitFrame", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrWaitFrame)},
        {"xrBeginSession", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrBeginSession)},
        {"xrRequestDisplayRefreshRateFB", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrRequestDisplayRefreshRateFB)},
        {"xrCreateSwapchain", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrCreateSwapchain)},
        {"xrDestroySwapchain", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrDestroySwapchain)},
        {"xrCreateSession", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrCreateSession)},
        {"xrEnumerateSwapchainImages", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrEnumerateSwapchainImages)},
        {"xrAcquireSwapchainImage", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrAcquireSwapchainImage)},
        {"xrWaitSwapchainImage", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrWaitSwapchainImage)},
        {"xrReleaseSwapchainImage", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrReleaseSwapchainImage)},
        {"xrEnumerateViewConfigurationViews", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrEnumerateViewConfigurationViews)},
        {"xrEnumerateSwapchainFormats", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrEnumerateSwapchainFormats)},
        {"xrGetCurrentInteractionProfile", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrGetCurrentInteractionProfile)},
        {"xrAttachSessionActionSets", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrAttachSessionActionSets)},
        {"xrSyncActions", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrSyncActions)},
        {"xrEnumerateBoundSourcesForAction", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrEnumerateBoundSourcesForAction)},
        {"xrSuggestInteractionProfileBindings", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrSuggestInteractionProfileBindings)},
        {"xrCreateAction", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrCreateAction)},
        {"xrCreateActionSet", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrCreateActionSet)},
        {"xrCreateActionSpace", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrCreateActionSpace)},
        {"xrGetActionStatePose", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrGetActionStatePose)},
        {"xrEndSession", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrEndSession)},
        {"xrRequestExitSession", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrRequestExitSession)},
        {"xrDestroySession", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrDestroySession)},
        {"xrCreateFoveationProfileFB", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrCreateFoveationProfileFB)},
        {"xrDestroyFoveationProfileFB", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrDestroyFoveationProfileFB)},
        {"xrUpdateSwapchainFB", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrUpdateSwapchainFB)},
        {"xrDestroyInstance", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrDestroyInstance)},
        {"xrPollEvent", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrPollEvent)},
        {"xrStringToPath", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrStringToPath)},
        {"xrGetActionStateBoolean", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrGetActionStateBoolean)},
        {"xrGetActionStateFloat", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrGetActionStateFloat)},
        {"xrGetActionStateVector2f", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrGetActionStateVector2f)},
        {"xrApplyHapticFeedback", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrApplyHapticFeedback)},
    };
    if (name) {
        for (const Entry& entry : entries) {
            if (strcmp(name, entry.name) == 0) {
                // Only hand out a wrapper if the runtime has the function underneath it.
                PFN_xrVoidFunction below = nullptr;
                if (g_nextGetInstanceProcAddr && XR_SUCCEEDED(g_nextGetInstanceProcAddr(instance, name, &below)) && below) {
                    *function = entry.fn;
                    return XR_SUCCESS;
                }
            }
        }
    }
    const XrResult below = g_nextGetInstanceProcAddr(instance, name, function);
    if (name && function && strcmp(name, "xrGetFoveationEyeTrackedStateMETA") == 0 && (XR_FAILED(below) || !*function)) {
        *function = reinterpret_cast<PFN_xrVoidFunction>(Layer_xrGetFoveationEyeTrackedStateMETA);
        return XR_SUCCESS;
    }
    if (g_metricsOffered.load() && name && function && (XR_FAILED(below) || !*function)) {
        static const Entry metrics[] = {
            {"xrEnumeratePerformanceMetricsCounterPathsMETA", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrEnumeratePerformanceMetricsCounterPathsMETA)},
            {"xrSetPerformanceMetricsStateMETA", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrSetPerformanceMetricsStateMETA)},
            {"xrGetPerformanceMetricsStateMETA", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrGetPerformanceMetricsStateMETA)},
            {"xrQueryPerformanceMetricsCounterMETA", reinterpret_cast<PFN_xrVoidFunction>(Layer_xrQueryPerformanceMetricsCounterMETA)},
        };
        for (const Entry& entry : metrics) {
            if (strcmp(name, entry.name) == 0) {
                *function = entry.fn;
                return XR_SUCCESS;
            }
        }
    }
    return below;
}

template <typename T>
void Load(const char* name, T& target) {
    PFN_xrVoidFunction function = nullptr;
    g_nextGetInstanceProcAddr(g_instance, name, &function);
    target = reinterpret_cast<T>(function);
}

constexpr const char* kPerformanceMetrics = "XR_META_performance_metrics";
constexpr const char* kEyeFoveation = "XR_META_foveation_eye_tracked";
constexpr const char* kEyeGaze = "XR_EXT_eye_gaze_interaction";
constexpr const char* kPicoControllers = "XR_BD_controller_interaction";
constexpr const char* kAndroidCreate = "XR_KHR_android_create_instance";

// XrInstanceCreateInfoAndroidKHR, written here so that the layer needs no platform header.
struct GpAndroidCreateInfo {
    XrStructureType type;
    const void* next;
    void* applicationVM;
    void* applicationActivity;
};
constexpr XrStructureType kAndroidCreateType = (XrStructureType)1000008000;

bool HasExtension(const std::vector<XrExtensionProperties>& list, const char* name) {
    for (const auto& e : list) if (strcmp(e.extensionName, name) == 0) return true;
    return false;
}

// Whether the runtime lists an extension among those it offers.
bool RuntimeOffers(XrApiLayerNextInfo* next, const char* name) {
    PFN_xrGetInstanceProcAddr getProc = next->nextGetInstanceProcAddr;
    PFN_xrEnumerateInstanceExtensionProperties enumerate = nullptr;
    if (!getProc || XR_FAILED(getProc(XR_NULL_HANDLE, "xrEnumerateInstanceExtensionProperties", (PFN_xrVoidFunction*)&enumerate)) || !enumerate) return false;
    uint32_t count = 0;
    if (XR_FAILED(enumerate(nullptr, 0, &count, nullptr)) || count == 0) return false;
    std::vector<XrExtensionProperties> offered(count, {XR_TYPE_EXTENSION_PROPERTIES});
    if (XR_FAILED(enumerate(nullptr, count, &count, offered.data()))) return false;
    return HasExtension(offered, name);
}

// Whether the device can follow the eyes, as the runtime says it in a short instance of its own (asked for XR_EXT_eye_gaze_interaction, which is the standard
// way): 1 yes, 0 no, -1 not known. Nothing here may stop a game: every step that fails answers "not known".
int ProbeEyeTracking(const XrInstanceCreateInfo* info, const XrApiLayerCreateInfo* layerInfo, XrApiLayerNextInfo* next) {
    PFN_xrGetInstanceProcAddr getProc = next->nextGetInstanceProcAddr;
    PFN_xrEnumerateInstanceExtensionProperties enumerate = nullptr;
    if (!getProc || XR_FAILED(getProc(XR_NULL_HANDLE, "xrEnumerateInstanceExtensionProperties", (PFN_xrVoidFunction*)&enumerate)) || !enumerate) return -1;
    uint32_t count = 0;
    if (XR_FAILED(enumerate(nullptr, 0, &count, nullptr)) || count == 0) return -1;
    std::vector<XrExtensionProperties> offered(count, {XR_TYPE_EXTENSION_PROPERTIES});
    if (XR_FAILED(enumerate(nullptr, count, &count, offered.data()))) return -1;
    // A runtime that does not offer the standard extension has nothing to say about eyes.
    if (!HasExtension(offered, kEyeGaze)) return 0;
    if (!HasExtension(offered, kAndroidCreate)) return -1;
    const GpAndroidCreateInfo* android = nullptr;
    for (const XrBaseInStructure* link = (const XrBaseInStructure*)info->next; link; link = link->next) {
        if (link->type == kAndroidCreateType) android = (const GpAndroidCreateInfo*)link;
    }
    if (!android) return -1;
    GpAndroidCreateInfo probeAndroid{kAndroidCreateType, nullptr, android->applicationVM, android->applicationActivity};
    const char* names[] = {kAndroidCreate, kEyeGaze};
    XrInstanceCreateInfo probeInfo{XR_TYPE_INSTANCE_CREATE_INFO};
    probeInfo.next = &probeAndroid;
    probeInfo.applicationInfo = info->applicationInfo;
    probeInfo.enabledExtensionCount = 2;
    probeInfo.enabledExtensionNames = names;
    XrApiLayerCreateInfo below = *layerInfo;
    below.nextInfo = next->next;
    XrInstance probe = XR_NULL_HANDLE;
    if (XR_FAILED(next->nextCreateApiLayerInstance(&probeInfo, &below, &probe)) || probe == XR_NULL_HANDLE) return -1;
    int answer = -1;
    PFN_xrGetSystem getSystem = nullptr;
    PFN_xrGetSystemProperties getProperties = nullptr;
    PFN_xrDestroyInstance destroy = nullptr;
    getProc(probe, "xrGetSystem", (PFN_xrVoidFunction*)&getSystem);
    getProc(probe, "xrGetSystemProperties", (PFN_xrVoidFunction*)&getProperties);
    getProc(probe, "xrDestroyInstance", (PFN_xrVoidFunction*)&destroy);
    if (getSystem && getProperties) {
        XrSystemGetInfo systemInfo{XR_TYPE_SYSTEM_GET_INFO};
        systemInfo.formFactor = XR_FORM_FACTOR_HEAD_MOUNTED_DISPLAY;
        XrSystemId system = XR_NULL_SYSTEM_ID;
        if (XR_SUCCEEDED(getSystem(probe, &systemInfo, &system))) {
            XrSystemEyeGazeInteractionPropertiesEXT gaze{XR_TYPE_SYSTEM_EYE_GAZE_INTERACTION_PROPERTIES_EXT};
            XrSystemProperties properties{XR_TYPE_SYSTEM_PROPERTIES, &gaze};
            if (XR_SUCCEEDED(getProperties(probe, system, &properties))) answer = gaze.supportsEyeGazeInteraction ? 1 : 0;
        }
    }
    if (destroy) destroy(probe);
    return answer;
}

// Whether the foveation that follows the eyes is left out of the instance: always when the player said so, never when the player said it is wanted; by default
// on a Pico (the runtime that crashes with it), unless it says the device has eye tracking. A probe that died (the marker is still there) is not tried again.
bool DropEyeFoveation(const XrInstanceCreateInfo* info, const XrApiLayerCreateInfo* layerInfo, XrApiLayerNextInfo* next) {
    bool asked = false;
    for (uint32_t i = 0; i < info->enabledExtensionCount; i++) if (strcmp(info->enabledExtensionNames[i], kEyeFoveation) == 0) asked = true;
    if (!asked) return false;
    const char* said = getenv("GAMEPORT_XR_EYE_FOVEATION");
    std::string mode = said ? Lower(said) : "auto";
    if (mode == "on") { LOGI("eye foveation: kept, as the player chose"); return false; }
    if (mode == "off") { LOGI("eye foveation: left out, as the player chose"); return true; }
    const char* told = getenv("GAMEPORT_XR_FAMILY");
    if (!told || Lower(told).find("pico") == std::string::npos) return false;
    const std::string marker = GamePortFolder() + "xr_probe_pending.txt";
    if (FILE* leftover = fopen(marker.c_str(), "r")) {
        fclose(leftover);
        LOGI("eye foveation: left out, the check of the device did not end the last time");
        return true;
    }
    if (FILE* pending = fopen(marker.c_str(), "w")) { fputs("1\n", pending); fclose(pending); }
    int eyes = ProbeEyeTracking(info, layerInfo, next);
    remove(marker.c_str());
    // A device that follows the eyes and has the driver that crashes on images whose density map can be moved (density_offset.h): the game that would ask for such images keeps the
    // fixed foveation instead.
    if (eyes == 1 && HasDensityOffsetFault(true)) {
        for (uint32_t i = 0; i < info->enabledExtensionCount; i++) {
            if (strcmp(info->enabledExtensionNames[i], "XR_META_vulkan_swapchain_create_info") != 0) continue;
            LOGI("eye foveation: the device has eye tracking, left out all the same: its driver crashes on the images the game would ask for");
            return true;
        }
    }
    LOGI("eye foveation: the device %s", eyes == 1 ? "has eye tracking, kept" : (eyes == 0 ? "has no eye tracking, left out" : "does not say, left out"));
    return eyes != 1;
}

XrResult XRAPI_CALL Layer_xrCreateApiLayerInstance(const XrInstanceCreateInfo* info, const XrApiLayerCreateInfo* layerInfo, XrInstance* instance) {
    XrApiLayerNextInfo* next = layerInfo->nextInfo;
    g_nextGetInstanceProcAddr = next->nextGetInstanceProcAddr;

    XrApiLayerCreateInfo below = *layerInfo;
    below.nextInfo = next->next;
    // Pico's runtime takes some of Meta's extensions and then crashes inside itself when the game starts to use them on a device that cannot do what they say
    // (Moss: the foveation that follows the eyes, on a device without eye tracking). Whether the extension is passed on is the player's choice for this game
    // (on, off), and by default it follows what the device says it can do.
    // And Pico's own controllers (their interaction profiles) exist for a game only when the instance has Pico's extension for them: a game made for another device
    // never asks for it, and the bindings translated onto Pico's controllers would be refused. It is added when the runtime offers it.
    std::vector<const char*> kept;
    XrInstanceCreateInfo filtered;
    const XrInstanceCreateInfo* toPass = info;
    g_metricsOffered.store(false);
    g_metricsEnabled.store(XR_FALSE);
    if (info) {
        const bool dropEye = DropEyeFoveation(info, layerInfo, next);
        const std::set<std::string> hidden = HiddenExtensions();
        bool hideAny = false;
        for (uint32_t i = 0; i < info->enabledExtensionCount; i++) if (hidden.count(info->enabledExtensionNames[i])) hideAny = true;
        bool askedEye = false;
        for (uint32_t i = 0; i < info->enabledExtensionCount; i++) if (strcmp(info->enabledExtensionNames[i], kEyeFoveation) == 0) askedEye = true;
        g_eyeFoveationWithheld.store(askedEye && (dropEye || hidden.count(kEyeFoveation) != 0));
        const char* family = getenv("GAMEPORT_XR_FAMILY");
        bool hasPicoControllers = false;
        for (uint32_t i = 0; i < info->enabledExtensionCount; i++) if (strcmp(info->enabledExtensionNames[i], kPicoControllers) == 0) hasPicoControllers = true;
        const bool addPicoControllers = family && Lower(family).find("pico") != std::string::npos && !hasPicoControllers && RuntimeOffers(next, kPicoControllers);
        const char* chosen = getenv("GAMEPORT_XR_ALPHA_BLEND");
        // A game that enables an extension of space warp (Meta's, or another maker's with the same word in its name): said once, the line is what the hook reads. Nothing is changed for it.
        for (uint32_t i = 0; i < info->enabledExtensionCount; i++) {
            const std::string extension = Lower(info->enabledExtensionNames[i]);
            if (extension.find("space_warp") != std::string::npos || extension.find("spacewarp") != std::string::npos) LOGI("the game enables space warp (extension %s)", info->enabledExtensionNames[i]);
        }
        bool hasPassthrough = false;
        for (uint32_t i = 0; i < info->enabledExtensionCount; i++) if (strcmp(info->enabledExtensionNames[i], kFbPassthrough) == 0) hasPassthrough = true;
        // Added only to a game that enables XR_FB_swapchain_update_state, like the one the headset refused the alpha blend mode to: for any other game the instance is not touched.
        bool hasUpdateState = false;
        for (uint32_t i = 0; i < info->enabledExtensionCount; i++) if (strcmp(info->enabledExtensionNames[i], "XR_FB_swapchain_update_state") == 0) hasUpdateState = true;
        const bool addPassthrough = chosen && chosen[0] == '1' && hasUpdateState && !hasPassthrough && RuntimeOffers(next, kFbPassthrough);
        g_passthroughAdded.store(hasPassthrough || addPassthrough);
        // The controllers' extensions of Meta that a Pico's runtime lacks are offered by the layer to a game with Meta's OVRPlugin (see the patcher): they hold no function,
        // so they are not passed on, and the game goes on making the actions of its controllers, which the layer then translates.
        static const char* const kMetaControllerExtensions[] = {"XR_FB_touch_controller_pro", "XR_FB_touch_controller_proximity", "XR_META_touch_controller_plus"};
        const bool picoFamily = family && Lower(family).find("pico") != std::string::npos;
        auto isMetaController = [&](const char* name) {
            if (!picoFamily) return false;
            for (const char* known : kMetaControllerExtensions) if (strcmp(name, known) == 0) return !RuntimeOffers(next, name);
            return false;
        };
        // The Steam Frame's extensions are offered to a game with Valve's Unreal plugin on any device whose runtime lacks them (see the patcher): its engine enables them when it sees them, and then
        // stops skipping the keys of the Frame's d-pad. Some builds of the plugin require them all, the performance counters too, and are left out by the engine when one is missing. They are not passed
        // on to a runtime that has none: the first two hold no function, and the layer answers those of the counters itself (see g_metricsOffered), and the one of
        // the foveation that follows the eyes, which Sushi Ben requires (see Layer_xrGetFoveationEyeTrackedStateMETA).
        static const char* const kSteamFrameExtensions[] = {"XR_VALVE_frame_controller_interaction", "XR_EXT_dpad_binding", kPerformanceMetrics, kEyeFoveation};
        // Cases for an extension the game enabled (game asked) that the layer may have offered: the runtime offers it -> passed on as it is; the runtime lacks it and it is one of the layer's offers
        // (Meta's controllers on a Pico, the Steam Frame's on any device) -> dropped, the layer offered it; any other extension -> passed on. The runtime's list is asked once for each name.
        std::map<std::string, bool> runtimeOffers;
        auto offeredByRuntime = [&](const char* name) {
            auto found = runtimeOffers.find(name);
            if (found == runtimeOffers.end()) found = runtimeOffers.emplace(name, RuntimeOffers(next, name)).first;
            return found->second;
        };
        auto isOfferedByTheLayer = [&](const char* name) {
            for (const char* known : kSteamFrameExtensions) if (strcmp(name, known) == 0) return !offeredByRuntime(name);
            return isMetaController(name);
        };
        bool dropOffered = false;
        for (uint32_t i = 0; i < info->enabledExtensionCount; i++) if (isOfferedByTheLayer(info->enabledExtensionNames[i])) dropOffered = true;
        // Test files that need an extension the game did not ask for: it is added when the runtime offers it.
        auto gameAsked = [&](const char* name) {
            for (uint32_t i = 0; i < info->enabledExtensionCount; i++) if (strcmp(info->enabledExtensionNames[i], name) == 0) return true;
            return false;
        };
        const bool addPerf = !ChosenLevels().empty() && !gameAsked("XR_EXT_performance_settings") && RuntimeOffers(next, "XR_EXT_performance_settings");
        const bool addRefresh = !ChosenRefreshRate().empty() && !gameAsked("XR_FB_display_refresh_rate") && RuntimeOffers(next, "XR_FB_display_refresh_rate");
        // The local floor (what the headset's recentering moves) is an extension of its own on a runtime that is not at version 1.1: a game that asks for a stage and never asked for it could not be
        // given one (the swap failed without a word on a Pico, where the detection of a missing play area had fired): it is added, when the runtime offers it, unless the player turned the recentering off.
        // The extension holds no function: it only allows a type of space, which nothing asks for unless the game asked for a stage and the swap is done.
        const char* recenterChoice = getenv("GAMEPORT_XR_LOCAL_FLOOR");
        // The compositor's filter (see LayerFilterFlags): the extension is added whenever the runtime offers it and the game did not ask for it (it holds no function of its own), so that the
        // player can ask for the filter while the game runs, long after the instance was made.
        const bool addLayerSettings = !gameAsked("XR_FB_composition_layer_settings") && RuntimeOffers(next, "XR_FB_composition_layer_settings");
        if (gameAsked("XR_FB_composition_layer_settings")) g_layerSettingsEnabled.store(true);
        const bool addLocalFloor = recenterChoice && strcmp(recenterChoice, "off") != 0 && !gameAsked("XR_EXT_local_floor") && RuntimeOffers(next, "XR_EXT_local_floor");
        if (dropEye || hideAny || addPicoControllers || addPassthrough || dropOffered || addPerf || addRefresh || addLocalFloor || addLayerSettings) {
            for (uint32_t i = 0; i < info->enabledExtensionCount; i++) {
                if (isOfferedByTheLayer(info->enabledExtensionNames[i])) {
                    LOGI("extension %s not passed on: the runtime has none, the layer offered it", info->enabledExtensionNames[i]);
                    if (strcmp(info->enabledExtensionNames[i], kPerformanceMetrics) == 0) g_metricsOffered.store(true);
                    continue;
                }
                if (hidden.count(info->enabledExtensionNames[i])) {
                    LOGI("extension %s not passed on (test file)", info->enabledExtensionNames[i]);
                    continue;
                }
                if (dropEye && strcmp(info->enabledExtensionNames[i], kEyeFoveation) == 0) {
                    LOGI("extension %s not passed on", kEyeFoveation);
                    continue;
                }
                kept.push_back(info->enabledExtensionNames[i]);
            }
            if (addPassthrough) {
                kept.push_back(kFbPassthrough);
                LOGI("extension %s added: the player chose passthrough for this game", kFbPassthrough);
            }
            if (addPerf) {
                kept.push_back("XR_EXT_performance_settings");
                LOGI("extension XR_EXT_performance_settings added (test file)");
            }
            if (addRefresh) {
                kept.push_back("XR_FB_display_refresh_rate");
                LOGI("extension XR_FB_display_refresh_rate added (test file)");
            }
            if (addLayerSettings) {
                kept.push_back("XR_FB_composition_layer_settings");
                g_layerSettingsEnabled.store(true);
                LOGI("extension XR_FB_composition_layer_settings added: the compositor's filter is asked for");
            }
            if (addLocalFloor) {
                kept.push_back("XR_EXT_local_floor");
                LOGI("extension XR_EXT_local_floor added: a game that asks for a stage can then be given a space that follows the recentering");
            }
            if (addPicoControllers) {
                kept.push_back(kPicoControllers);
                LOGI("extension %s added: the game did not ask for it, and Pico's controllers need it", kPicoControllers);
            }
            filtered = *info;
            filtered.enabledExtensionCount = (uint32_t)kept.size();
            filtered.enabledExtensionNames = kept.data();
            toPass = &filtered;
        }
    }
    gp::gpu::Install();
    XrResult result = next->nextCreateApiLayerInstance(toPass, &below, instance);
    if (XR_FAILED(result)) return result;

    g_instance = *instance;
    Load("xrCreateReferenceSpace", g_createReferenceSpace);
    Load("xrDestroySpace", g_destroySpace);
    Load("xrLocateSpace", g_locateSpace);
    Load("xrLocateSpaces", g_locateSpaces);
    Load("xrLocateViews", g_locateViews);
    Load("xrEndFrame", g_endFrame);
    Load("xrBeginFrame", g_beginFrame);
    Load("xrEnumerateEnvironmentBlendModes", g_enumerateBlendModes);
    Load("xrWaitFrame", g_waitFrame);
    Load("xrBeginSession", g_beginSession);
    Load("xrCreateSwapchain", g_createSwapchain);
    Load("xrSuggestInteractionProfileBindings", g_suggestBindings);
    Load("xrApplyHapticFeedback", g_applyHaptic);
    Load("xrDestroySwapchain", g_destroySwapchain);
    Load("xrCreateFoveationProfileFB", g_createFoveationProfile);
    Load("xrDestroyFoveationProfileFB", g_destroyFoveationProfile);
    Load("xrUpdateSwapchainFB", g_updateSwapchain);
    Load("xrCreateSession", g_createSession);
    Load("xrEnumerateSwapchainImages", g_enumerateSwapchainImages);
    Load("xrAcquireSwapchainImage", g_acquireSwapchainImage);
    Load("xrWaitSwapchainImage", g_waitSwapchainImage);
    Load("xrReleaseSwapchainImage", g_releaseSwapchainImage);
    Load("xrStringToPath", g_stringToPath);
    Load("xrCreateAction", g_createAction);
    Load("xrEndSession", g_endSession);
    Load("xrRequestExitSession", g_requestExit);
    Load("xrDestroySession", g_destroySession);
    Load("xrDestroyInstance", g_destroyInstance);
    Load("xrPathToString", g_pathToString);
    Load("xrGetCurrentInteractionProfile", g_getCurrentProfile);
    Load("xrEnumerateViewConfigurationViews", g_enumerateViews);
    Load("xrEnumerateSwapchainFormats", g_enumerateSwapchainFormats);
    Load("xrAttachSessionActionSets", g_attachActionSets);
    Load("xrPollEvent", g_pollEvent);
    Load("xrGetReferenceSpaceBoundsRect", g_getBounds);
    Load("xrGetActionStateBoolean", g_getActionBoolean);
    Load("xrGetActionStateFloat", g_getActionFloat);
    Load("xrCreateActionSet", g_createActionSet);
    Load("xrGetActionStateVector2f", g_getActionVector2);
    Load("xrSyncActions", g_syncActions);
    Load("xrGetActionStatePose", g_getActionPose);
    Load("xrCreateActionSpace", g_createActionSpace);
    Load("xrEnumerateBoundSourcesForAction", g_enumerateBoundSources);
    // A new run starts without the mark of the last one.
    remove((GamePortFolder() + "xr_silent.txt").c_str());
    // And without the answers of the last one: a hook that reads the file before this run wrote its own must not take the old table for this run's.
    remove((GamePortFolder() + "xr_actions.txt").c_str());
    remove((GamePortFolder() + "xr_controller_tables.txt").c_str());
    remove((GamePortFolder() + "xr_controller_usage.txt").c_str());
    // The counts of the run before are kept apart (a game that was killed leaves the ones that explain how it ended), and this run starts a file of its own.
    {
        static bool kept = false;  // once per process: a game that makes a second instance must not push its own counts into the previous run
        if (!kept) {
            kept = true;
            rename((GamePortFolder() + "xr_frame_counters.txt").c_str(), (GamePortFolder() + "xr_frame_counters.previous.txt").c_str());
        }
    }
    Load("xrGetInstanceProperties", g_getInstanceProperties);
    Load("xrGetSystemProperties", g_getSystemProperties);
    Load("xrCreateVulkanDeviceKHR", g_createVulkanDevice);
    Load("xrPerfSettingsSetPerformanceLevelEXT", g_perfLevel);
    Load("xrRequestDisplayRefreshRateFB", g_refreshRequest);
    Load("xrEnumerateDisplayRefreshRatesFB", g_refreshEnumerate);
    // A new run starts without the report of the last one.
    remove((GamePortFolder() + "xr_refresh.txt").c_str());
    RemoveStaleProfilesText(GamePortFolder());

    // Which controllers this device has: GamePort says (its VrPlatform), else the runtime's name tells.
    auto familyOf = [](const std::string& text) {
        if (text.find("pico") != std::string::npos || text.find("bytedance") != std::string::npos) return Family::Pico;
        if (text.find("meta") != std::string::npos || text.find("oculus") != std::string::npos || text.find("quest") != std::string::npos) return Family::Meta;
        return Family::Unknown;
    };
    const char* said = getenv("GAMEPORT_XR_FAMILY");
    std::string runtime;
    XrInstanceProperties properties{XR_TYPE_INSTANCE_PROPERTIES};
    if (g_getInstanceProperties && XR_SUCCEEDED(g_getInstanceProperties(g_instance, &properties))) runtime = Lower(properties.runtimeName);
    g_family = familyOf(said ? Lower(said) : "");
    if (g_family == Family::Unknown) g_family = familyOf(runtime);
    LOGI("controller family %d (GamePort said '%s', runtime '%s')", (int)g_family, said ? said : "", runtime.c_str());
    // What this runtime offers: a game that asks for something absent, or that a runtime takes and then crashes on, is told by comparing with the list below.
    {
        PFN_xrEnumerateInstanceExtensionProperties enumerate = nullptr;
        if (XR_SUCCEEDED(g_nextGetInstanceProcAddr(XR_NULL_HANDLE, "xrEnumerateInstanceExtensionProperties", (PFN_xrVoidFunction*)&enumerate)) && enumerate) {
            uint32_t count = 0;
            if (XR_SUCCEEDED(enumerate(nullptr, 0, &count, nullptr)) && count > 0) {
                std::vector<XrExtensionProperties> offered(count, {XR_TYPE_EXTENSION_PROPERTIES});
                if (XR_SUCCEEDED(enumerate(nullptr, count, &count, offered.data()))) {
                    std::string names;
                    for (const auto& e : offered) names += std::string(names.empty() ? "" : " ") + e.extensionName;
                    LOGI("the runtime offers %u extension(s): %s", count, names.c_str());
                }
            }
        }
    }
    {
        const char* alpha = getenv("GAMEPORT_XR_ALPHA_BLEND");
        g_offerAlphaBlend.store(alpha && alpha[0] == '1');
        g_alphaByLayerBit.store(g_offerAlphaBlend.load() && g_family == Family::Pico);
        g_countRate.store(g_family == Family::Pico);
    }
    const char* prefer = getenv("GAMEPORT_XR_PREFER_FRAME");
    g_preferFrame = prefer && strcmp(prefer, "1") == 0;
    bool unknownPresent = false;
    const char* presentText = getenv("GAMEPORT_XR_PRESENT");
    g_present = static_cast<int>(ParsePresent(presentText, &unknownPresent));
    if (unknownPresent) LOGI("GAMEPORT_XR_PRESENT '%s' is not understood: the automatic choice is used", presentText);
    // "frame" is the existing preference of the Steam Frame's controls: the same variable's path, nothing new.
    if (g_present.load() == static_cast<int>(Present::Frame)) g_preferFrame = true;
    const char* floor = getenv("GAMEPORT_XR_LOCAL_FLOOR");
    g_recenterMode = floor && (strcmp(floor, "on") == 0 || strcmp(floor, "1") == 0) ? 1 : (floor && strcmp(floor, "off") == 0 ? 2 : 0);
    if (g_recenterMode.load() != 0) LOGI("recentering of the headset: %s, as the player chose", g_recenterMode.load() == 1 ? "followed" : "left to the game");
    if (g_preferFrame) LOGI("the player asked for the Steam Frame's controls where the game has them");
    if (g_present.load() == static_cast<int>(Present::Touch)) LOGI("the player asked for the Touch controls where the device has none of its own");
    g_hapticPercent = gp::ParseHapticPercent(getenv("GAMEPORT_XR_HAPTICS"));
    if (g_hapticPercent.load() != 100) LOGI("vibration strength: %d%%, as the player chose", g_hapticPercent.load());

    const char* seated = getenv("GAMEPORT_XR_SEATED");
    const char* eye = getenv("GAMEPORT_XR_EYE_CM");
    g_seated = seated && strcmp(seated, "1") == 0 && eye && atoi(eye) > 0;
    g_targetEyeMeters = g_seated ? atoi(eye) / 100.0f : 0.0f;
    // The player chose an image size: a Unity game's own scale is kept at 1, so that size is the one drawn.
    unityscale::Install();
    framegpu::Install();
    LOGI("GamePort OpenXR layer active; seated mode %s (target eye height %.2f m); extensions the game asked for:", g_seated ? "on" : "off", g_targetEyeMeters);
    for (uint32_t i = 0; info && i < info->enabledExtensionCount; i++) LOGI("  %s", info->enabledExtensionNames[i]);
    return result;
}

// ---- The expansion folder of the original package (see obb_redirect.h) ----
//
// The game's own libraries (those in its native library folder) have their imports of the C library's file functions pointed at the ones below, which send a path
// in the original package's expansion folder to the same file in the installed package's folder, only to read, and only when the original path does not exist and
// the mapped one does. Everything else goes to the C library unchanged. The original name comes from the hook (GAMEPORT_ORIGINAL_PACKAGE, from the manifest); without
// it, or when it is the installed name, nothing is installed. Libraries loaded after the layer are not changed: the engines load theirs before they start OpenXR.

#ifdef __ANDROID__
std::string g_obbOriginal;
std::string g_obbInstalled;
std::atomic<int> g_obbTold{0};

// The path to use in place of [path], written into [buffer], or [path] itself.
const char* ObbPath(const char* path, char* buffer, size_t size) {
    if (!path || !strstr(path, "Android/obb/")) return path;
    const std::string mapped = gp::MapObbPath(path, g_obbOriginal, g_obbInstalled);
    if (mapped.empty() || mapped.size() >= size) return path;
    // The checks below must leave errno as the game's own call will set it.
    const int savedErrno = errno;
    const bool useMapped = access(path, F_OK) != 0 && access(mapped.c_str(), F_OK) == 0;
    errno = savedErrno;
    if (!useMapped) return path;
    memcpy(buffer, mapped.c_str(), mapped.size() + 1);
    if (g_obbTold.fetch_add(1) < 20) LOGI("expansion file of the original package read from the installed one: %s", buffer);
    return buffer;
}

bool OpensToWrite(int flags) { return (flags & (O_WRONLY | O_RDWR | O_CREAT | O_TRUNC | O_APPEND)) != 0; }

bool ModeWrites(const char* mode) { return !mode || strpbrk(mode, "wa+") != nullptr; }

int Obb_open(const char* path, int flags, ...) {
    va_list args;
    va_start(args, flags);
    const mode_t mode = ((flags & O_CREAT) || (flags & O_TMPFILE) == O_TMPFILE) ? (mode_t)va_arg(args, int) : 0;
    va_end(args);
    char buffer[PATH_MAX];
    return open(OpensToWrite(flags) ? path : ObbPath(path, buffer, sizeof(buffer)), flags, mode);
}

int Obb_open_2(const char* path, int flags) {
    char buffer[PATH_MAX];
    return open(OpensToWrite(flags) ? path : ObbPath(path, buffer, sizeof(buffer)), flags, 0);
}

int Obb_openat(int dir, const char* path, int flags, ...) {
    va_list args;
    va_start(args, flags);
    const mode_t mode = ((flags & O_CREAT) || (flags & O_TMPFILE) == O_TMPFILE) ? (mode_t)va_arg(args, int) : 0;
    va_end(args);
    char buffer[PATH_MAX];
    return openat(dir, OpensToWrite(flags) ? path : ObbPath(path, buffer, sizeof(buffer)), flags, mode);
}

int Obb_openat_2(int dir, const char* path, int flags) {
    char buffer[PATH_MAX];
    return openat(dir, OpensToWrite(flags) ? path : ObbPath(path, buffer, sizeof(buffer)), flags, 0);
}

FILE* Obb_fopen(const char* path, const char* mode) {
    char buffer[PATH_MAX];
    return fopen(ModeWrites(mode) ? path : ObbPath(path, buffer, sizeof(buffer)), mode);
}

int Obb_stat(const char* path, struct stat* out) {
    char buffer[PATH_MAX];
    return stat(ObbPath(path, buffer, sizeof(buffer)), out);
}

int Obb_lstat(const char* path, struct stat* out) {
    char buffer[PATH_MAX];
    return lstat(ObbPath(path, buffer, sizeof(buffer)), out);
}

int Obb_fstatat(int dir, const char* path, struct stat* out, int flags) {
    char buffer[PATH_MAX];
    return fstatat(dir, ObbPath(path, buffer, sizeof(buffer)), out, flags);
}

int Obb_access(const char* path, int how) {
    char buffer[PATH_MAX];
    return access((how & W_OK) ? path : ObbPath(path, buffer, sizeof(buffer)), how);
}

int Obb_faccessat(int dir, const char* path, int how, int flags) {
    char buffer[PATH_MAX];
    return faccessat(dir, (how & W_OK) ? path : ObbPath(path, buffer, sizeof(buffer)), how, flags);
}

DIR* Obb_opendir(const char* path) {
    char buffer[PATH_MAX];
    return opendir(ObbPath(path, buffer, sizeof(buffer)));
}

char* Obb_realpath(const char* path, char* resolved) {
    char buffer[PATH_MAX];
    return realpath(ObbPath(path, buffer, sizeof(buffer)), resolved);
}

struct ObbImport {
    const char* name;
    void* replacement;
};

const ObbImport kObbImports[] = {
    {"open", (void*)Obb_open},           {"open64", (void*)Obb_open},       {"__open_2", (void*)Obb_open_2},     {"openat", (void*)Obb_openat},
    {"openat64", (void*)Obb_openat},     {"__openat_2", (void*)Obb_openat_2}, {"fopen", (void*)Obb_fopen},       {"fopen64", (void*)Obb_fopen},
    {"stat", (void*)Obb_stat},           {"stat64", (void*)Obb_stat},       {"lstat", (void*)Obb_lstat},         {"lstat64", (void*)Obb_lstat},
    {"fstatat", (void*)Obb_fstatat},     {"fstatat64", (void*)Obb_fstatat}, {"access", (void*)Obb_access},       {"faccessat", (void*)Obb_faccessat},
    {"opendir", (void*)Obb_opendir},     {"realpath", (void*)Obb_realpath},
};

void* ObbReplacement(const char* name) {
    for (const ObbImport& import : kObbImports) if (strcmp(import.name, name) == 0) return import.replacement;
    return nullptr;
}

// One line of /proc/self/maps: a range of addresses and its protection.
struct MapRange {
    uintptr_t from, to;
    int protection;
};

// The ranges of the process, read once (the protections this code changes are put back at once, so the list stays right for what it is used for).
std::vector<MapRange> ReadMaps() {
    std::vector<MapRange> ranges;
    FILE* maps = fopen("/proc/self/maps", "r");
    if (!maps) return ranges;
    char line[512];
    while (fgets(line, sizeof(line), maps)) {
        uintptr_t from = 0, to = 0;
        char perms[8] = {0};
        if (sscanf(line, "%" SCNxPTR "-%" SCNxPTR " %7s", &from, &to, perms) != 3) continue;
        ranges.push_back({from, to, (perms[0] == 'r' ? PROT_READ : 0) | (perms[1] == 'w' ? PROT_WRITE : 0) | (perms[2] == 'x' ? PROT_EXEC : 0)});
    }
    fclose(maps);
    return ranges;
}

// The protection of the page holding [address], or -1 when it is not known: the slot is then left alone, never guessed.
int PageProtection(const std::vector<MapRange>& ranges, uintptr_t address) {
    for (const MapRange& range : ranges) {
        if (address >= range.from && address < range.to) return range.protection;
    }
    return -1;
}

// Points one relocated slot at [replacement]; false when the page is not known or cannot be written.
bool WriteSlot(const std::vector<MapRange>& ranges, uintptr_t slot, void* replacement) {
    const uintptr_t pageSize = (uintptr_t)sysconf(_SC_PAGESIZE);
    const uintptr_t page = slot & ~(pageSize - 1);
    const int before = PageProtection(ranges, slot);
    if (before < 0) return false;
    if (!(before & PROT_WRITE) && mprotect((void*)page, pageSize, before | PROT_READ | PROT_WRITE) != 0) return false;
    *(void**)slot = replacement;
    if (!(before & PROT_WRITE)) mprotect((void*)page, pageSize, before);
    return true;
}

struct ObbScan {
    std::string libraryFolder;
    int libraries = 0;
    int slots = 0;
    std::vector<MapRange> maps;
};

// The relocations of a table ([table], [size] bytes) of one library that name one of the file functions above.
void PatchRelocations(uintptr_t base, const ElfW(Rela)* table, size_t size, const ElfW(Sym)* symbols, const char* names, ObbScan* scan) {
    if (!table || !symbols || !names) return;
    for (size_t i = 0; i < size / sizeof(ElfW(Rela)); i++) {
        const uint32_t type = ELF64_R_TYPE(table[i].r_info);
        if (type != R_AARCH64_JUMP_SLOT && type != R_AARCH64_GLOB_DAT && type != R_AARCH64_ABS64) continue;
        const uint32_t index = ELF64_R_SYM(table[i].r_info);
        if (index == 0) continue;
        // Only what the library imports: a function it defines itself is its own, and a data slot with an offset is not a call.
        if (symbols[index].st_shndx != SHN_UNDEF) continue;
        if (type == R_AARCH64_ABS64 && table[i].r_addend != 0) continue;
        void* replacement = ObbReplacement(names + symbols[index].st_name);
        if (replacement && WriteSlot(scan->maps, base + table[i].r_offset, replacement)) scan->slots++;
    }
}

int PatchLibrary(struct dl_phdr_info* info, size_t, void* data) {
    ObbScan* scan = (ObbScan*)data;
    const char* name = info->dlpi_name;
    if (!name || strncmp(name, scan->libraryFolder.c_str(), scan->libraryFolder.size()) != 0) return 0;
    if (strstr(name, "libXrApiLayer_gameport")) return 0;
    const ElfW(Dyn)* dynamic = nullptr;
    for (int i = 0; i < info->dlpi_phnum; i++) {
        if (info->dlpi_phdr[i].p_type == PT_DYNAMIC) dynamic = (const ElfW(Dyn)*)(info->dlpi_addr + info->dlpi_phdr[i].p_vaddr);
    }
    if (!dynamic) return 0;
    const uintptr_t base = info->dlpi_addr;
    // The dynamic section of a library holds addresses as linked; they are moved by the load address when they are below it.
    auto at = [base](ElfW(Addr) value) { return (uintptr_t)(value < base ? base + value : value); };
    const ElfW(Rela)* plt = nullptr;
    const ElfW(Rela)* rela = nullptr;
    size_t pltSize = 0, relaSize = 0;
    const ElfW(Sym)* symbols = nullptr;
    const char* names = nullptr;
    for (const ElfW(Dyn)* entry = dynamic; entry->d_tag != DT_NULL; entry++) {
        switch (entry->d_tag) {
            case DT_JMPREL: plt = (const ElfW(Rela)*)at(entry->d_un.d_ptr); break;
            case DT_PLTRELSZ: pltSize = entry->d_un.d_val; break;
            case DT_RELA: rela = (const ElfW(Rela)*)at(entry->d_un.d_ptr); break;
            case DT_RELASZ: relaSize = entry->d_un.d_val; break;
            case DT_SYMTAB: symbols = (const ElfW(Sym)*)at(entry->d_un.d_ptr); break;
            case DT_STRTAB: names = (const char*)at(entry->d_un.d_ptr); break;
            default: break;
        }
    }
    const int before = scan->slots;
    PatchRelocations(base, plt, pltSize, symbols, names, scan);
    PatchRelocations(base, rela, relaSize, symbols, names, scan);
    if (scan->slots > before) scan->libraries++;
    return 0;
}

// The package this process runs, from its command line (without a ":process" suffix).
std::string RunningPackage() {
    char cmd[256] = {0};
    FILE* in = fopen("/proc/self/cmdline", "r");
    if (!in) return "";
    size_t n = fread(cmd, 1, sizeof(cmd) - 1, in);
    fclose(in);
    cmd[n] = 0;
    std::string name = cmd;
    const size_t colon = name.find(':');
    return colon == std::string::npos ? name : name.substr(0, colon);
}

// The folder the game's native libraries were loaded from (the one of libmain.so, which every engine on Android loads first), with its final "/".
std::string GameLibraryFolder() {
    struct Found {
        std::string folder;
    } found;
    dl_iterate_phdr(
        [](struct dl_phdr_info* info, size_t, void* data) {
            const char* name = info->dlpi_name;
            const char* slash = name ? strrchr(name, '/') : nullptr;
            if (slash && (strcmp(slash, "/libmain.so") == 0 || strcmp(slash, "/libunity.so") == 0 || strcmp(slash, "/libUnreal.so") == 0 || strcmp(slash, "/libUE4.so") == 0)) {
                ((Found*)data)->folder.assign(name, slash - name + 1);
                return 1;
            }
            return 0;
        },
        &found);
    return found.folder;
}

void InstallObbRedirect() {
    static std::once_flag once;
    std::call_once(once, [] {
        const char* original = getenv("GAMEPORT_ORIGINAL_PACKAGE");
        g_obbInstalled = RunningPackage();
        if (!original || !original[0] || g_obbInstalled.empty() || g_obbInstalled == original) return;
        g_obbOriginal = original;
        ObbScan scan;
        scan.libraryFolder = GameLibraryFolder();
        // Only the game's own libraries, never the system's: without their folder nothing is changed.
        if (scan.libraryFolder.empty() || scan.libraryFolder.find(g_obbInstalled) == std::string::npos) {
            LOGI("expansion folder of the original package: the game's library folder is not known, left alone");
            return;
        }
        scan.maps = ReadMaps();
        if (scan.maps.empty()) {
            LOGI("expansion folder of the original package: the process map cannot be read, left alone");
            return;
        }
        dl_iterate_phdr(PatchLibrary, &scan);
        LOGI("expansion folder of the original package (%s) mapped to the installed one: %d import(s) in %d librar%s", original, scan.slots, scan.libraries,
             scan.libraries == 1 ? "y" : "ies");
    });
}

#else
// The host tests have no Android loader to look into.
void InstallObbRedirect() {}
#endif

}  // namespace

#ifdef __ANDROID__
// The hook loads the layer at the start of the game's process when the player chose another graphics driver (gpu_driver.h).
extern "C" __attribute__((visibility("default"))) jint JNI_OnLoad(JavaVM*, void*) {
    gp::gpu::InstallEarly();
    return JNI_VERSION_1_6;
}
#endif

extern "C" __attribute__((visibility("default"))) XrResult XRAPI_CALL xrNegotiateLoaderApiLayerInterface(
    const XrNegotiateLoaderInfo* loaderInfo, const char*, XrNegotiateApiLayerRequest* request) {
    if (!loaderInfo || !request) return XR_ERROR_INITIALIZATION_FAILED;
    InstallObbRedirect();
    request->layerInterfaceVersion = XR_CURRENT_LOADER_API_LAYER_VERSION;
    request->layerApiVersion = XR_CURRENT_API_VERSION;
    request->getInstanceProcAddr = Layer_xrGetInstanceProcAddr;
    request->createApiLayerInstance = Layer_xrCreateApiLayerInstance;
    return XR_SUCCESS;
}
