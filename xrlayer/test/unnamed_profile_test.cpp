// Host test of what the layer does with a table whose profile the runtime does not name (Layer_xrSuggestInteractionProfileBindings, NameUnnamedTable), and of what it
// writes in the report's tables for it (controller-tables.txt), against the fake runtime of emulate_fixture.h. Run by scripts/test_xr_layer.sh when the OpenXR headers are
// there; each case runs in its own process.
#include "emulate_fixture.h"

namespace {

using namespace fixture;

uint64_t g_nextAction = 70000;
std::string g_tablesText, g_usageText;
std::set<std::string> g_refusedNames;  // names the fake runtime refuses in xrStringToPath

XrResult XRAPI_CALL FakeCreateAction(XrActionSet, const XrActionCreateInfo*, XrAction* action) {
    *action = reinterpret_cast<XrAction>(static_cast<uintptr_t>(g_nextAction++));
    return XR_SUCCESS;
}

XrResult XRAPI_CALL FakeCreateActionSet(XrInstance, const XrActionSetCreateInfo*, XrActionSet* set) {
    *set = reinterpret_cast<XrActionSet>(static_cast<uintptr_t>(600));
    return XR_SUCCESS;
}

XrResult XRAPI_CALL RefusingStringToPath(XrInstance instance, const char* text, XrPath* path) {
    if (g_refusedNames.count(text)) return XR_ERROR_PATH_FORMAT_INVALID;
    return FakeStringToPath(instance, text, path);
}

XrResult XRAPI_CALL FakeCurrentProfile(XrSession, XrPath, XrInteractionProfileState* state) {
    state->interactionProfile = Id(kPico);
    return XR_SUCCESS;
}

XrResult XRAPI_CALL FakeBoolean(XrSession, const XrActionStateGetInfo*, XrActionStateBoolean* state) {
    state->isActive = XR_TRUE;
    state->currentState = XR_TRUE;
    return XR_SUCCESS;
}

void Setup(Family family) {
    Reset(family);
    g_createAction = FakeCreateAction;
    g_createActionSet = FakeCreateActionSet;
    g_getCurrentProfile = FakeCurrentProfile;
    g_getActionBoolean = FakeBoolean;
    g_writeTablesText = [](const std::string& text) { g_tablesText = text; };
    g_writeUsageText = [](const std::string& text) { g_usageText = text; };
}

// The game makes one action per path (as Unreal does for its keys) and gives the table for [profile] (a handle the runtime does not name when it is not one of its paths).
std::vector<XrActionSuggestedBinding> GiveTable(XrPath profile, const std::vector<std::string>& paths) {
    XrActionSet set = XR_NULL_HANDLE;
    XrActionSetCreateInfo setInfo{XR_TYPE_ACTION_SET_CREATE_INFO};
    strcpy(setInfo.actionSetName, "gameplay");
    strcpy(setInfo.localizedActionSetName, "Gameplay");
    Layer_xrCreateActionSet(XR_NULL_HANDLE, &setInfo, &set);
    std::vector<XrActionSuggestedBinding> table;
    for (const std::string& path : paths) {
        XrActionCreateInfo info{XR_TYPE_ACTION_CREATE_INFO};
        const bool pose = path.find("/pose") != std::string::npos, haptic = path.find("/haptic") != std::string::npos;
        info.actionType = pose ? XR_ACTION_TYPE_POSE_INPUT : haptic ? XR_ACTION_TYPE_VIBRATION_OUTPUT
                          : (path.find("/value") != std::string::npos || path.find("/x") != std::string::npos || path.find("/y") == path.size() - 2) ? XR_ACTION_TYPE_FLOAT_INPUT
                                                                                                                                                  : XR_ACTION_TYPE_BOOLEAN_INPUT;
        snprintf(info.actionName, sizeof(info.actionName), "act%zu", table.size());
        snprintf(info.localizedActionName, sizeof(info.localizedActionName), "Action %zu", table.size());
        XrAction action = XR_NULL_HANDLE;
        Layer_xrCreateAction(set, &info, &action);
        table.push_back({action, Id(path)});
    }
    XrInteractionProfileSuggestedBinding suggestion{XR_TYPE_INTERACTION_PROFILE_SUGGESTED_BINDING};
    suggestion.interactionProfile = profile;
    suggestion.countSuggestedBindings = (uint32_t)table.size();
    suggestion.suggestedBindings = table.data();
    Layer_xrSuggestInteractionProfileBindings(XR_NULL_HANDLE, &suggestion);
    return table;
}

std::vector<std::string> RedMatter1() {
    std::vector<std::string> out;
    for (const char* p : {"trigger", "squeeze", "view/click", "thumbstick/click", "thumbstick/touch", "trigger/touch", "trigger/value", "thumbstick/x", "thumbstick/y",
                          "squeeze/value", "grip/pose", "aim/pose"})
        out.push_back(std::string("/user/hand/left/input/") + p);
    out.push_back("/user/hand/left/output/haptic");
    for (const char* p : {"trigger", "squeeze", "menu/click", "thumbstick/click", "thumbstick/touch", "trigger/touch", "a/touch", "b/touch", "trigger/value", "thumbstick/x",
                          "thumbstick/y", "squeeze/value", "grip/pose", "aim/pose"})
        out.push_back(std::string("/user/hand/right/input/") + p);
    out.push_back("/user/hand/right/output/haptic");
    return out;
}

// Red Matter 1 on a Pico: the runtime does not name the table; the Steam Frame's view button tells it, with high confidence, and the report says so.
void RedMatterUnnamedTakenForFrame() {
    Setup(Family::Pico);
    const XrPath unnamed = (XrPath)9999;  // a handle the fake runtime has no name for
    GiveTable(unnamed, RedMatter1());
    CHECK(Has("a profile without a name binds controls only the Steam Frame's controllers have: taken for /interaction_profiles/valve/frame_controller_valve (deduced, confidence high, from left/view/click)"));
    CHECK(Has("kept for the translation"));
    CHECK(g_stash.count(kFrame) == 1 && g_stash[kFrame].size() == 28);
    EmulateIfNeeded(XR_NULL_HANDLE);
    CHECK(Has("valve controls translated with the overrides"));
    CHECK(g_tablesText.find("v=1|profiles=1|sets=1|actions=28|bindings=28|truncated=0\n") == 0);
    CHECK(g_tablesText.find("prof|p1|/interaction_profiles/valve/frame_controller_valve|name_src=deduced|conf=high|proof=left/view/click|counter=-|unexplained=-|alt=-|witness=-|n=28|answer=kept|verdict=translated|why=kind=valve,present=auto,no_table_of_this_device\n") != std::string::npos);
    CHECK(g_tablesText.find("set|s1|gameplay|prio=0|label=Gameplay\n") != std::string::npos);
    CHECK(g_tablesText.find("|left/view/click|bool@click\n") != std::string::npos);
    CHECK(g_tablesText.find("|right/trigger/value|float@value\n") != std::string::npos);
    // The game binds the right menu too: the device's menu button is that one's alone, and the view button is not translated.
    CHECK(g_tablesText.find("|from=left:view|to=/interaction_profiles/bytedance/pico4_controller\n") == std::string::npos);
    CHECK(g_tablesText.find("target|/interaction_profiles/bytedance/pico4_controller|result=0\n") != std::string::npos);
    CHECK(g_tablesText.find("target|/interaction_profiles/bytedance/pico_neo3_controller|result=0\n") != std::string::npos);
    // The game asks which controllers are in use: it is told the table really served, by its name.
    XrInteractionProfileState state{XR_TYPE_INTERACTION_PROFILE_STATE};
    Layer_xrGetCurrentInteractionProfile(XR_NULL_HANDLE, Id("/user/hand/left"), &state);
    CHECK(state.interactionProfile == unnamed);
    CHECK(Has("the runtime says /interaction_profiles/bytedance/pico4_controller, the game is told /interaction_profiles/valve/frame_controller_valve"));
    // An action read: it is in the usage, under its id and name.
    XrActionStateGetInfo get{XR_TYPE_ACTION_STATE_GET_INFO};
    get.action = g_stash[kFrame][2].action;
    XrActionStateBoolean answer{XR_TYPE_ACTION_STATE_BOOLEAN};
    Layer_xrGetActionStateBoolean(XR_NULL_HANDLE, &get, &answer);
    WriteControllerFiles(true);
    CHECK(g_usageText.find("use|a3|act2|kind=b|reads=1|active=1|nonzero=1|presses=1|") != std::string::npos);
    CHECK(g_tablesText.find("active|left|runtime=/interaction_profiles/bytedance/pico4_controller|told=/interaction_profiles/valve/frame_controller_valve\n") != std::string::npos);
}

// A game that follows the palm binds the Steam Frame's surface grip pose to an action of its own (RUMBLE): on the device it is given the palm's pose when the runtime accepts it, the
// device's own surface grip pose when it accepts only that, and the grip pose when it accepts none: never left without a binding.
std::string g_controlsText;

std::vector<XrActionSuggestedBinding> PalmGame(Family family) {
    Setup(family);
    g_writeControlsText = [](const std::string& text) { g_controlsText = text; };
    std::vector<std::string> table = RedMatter1();
    table.push_back("/user/hand/left/input/grip_surface/pose");
    table.push_back("/user/hand/right/input/grip_surface/pose");
    return GiveTable((XrPath)9999, table);
}

size_t Count(const std::string& text, const std::string& what) {
    size_t found = 0;
    for (size_t at = text.find(what); at != std::string::npos; at = text.find(what, at + 1)) found++;
    return found;
}

void SurfaceGripPoseFollowsThePalm() {
    PalmGame(Family::Pico);
    EmulateIfNeeded(XR_NULL_HANDLE);
    CHECK(Has("valve controls translated with the overrides"));
    CHECK(!Has("grip_surface->nothing"));
    CHECK(Has("palm pose: the game's grip_surface/pose is bound to palm_ext on the device (tried with the runtime; palm_ext accepted 1, grip_surface accepted 0)"));
    WriteControllerFiles(true);
    CHECK(Count(g_tablesText, "|from=left:grip|") == 2);  // the grip pose and the palm pose
    CHECK(Count(g_tablesText, "palm_ext/pose") >= 2);
    CHECK(g_controlsText.find("\npalm=1\n") != std::string::npos);
    // The other profile of a Pico is given the grip pose for the palm: its palm path is not tried.
    CHECK(Has("the translated table is also given for /interaction_profiles/bytedance/pico_neo3_controller: 0"));
}

void PalmRefusedFallsBackToTheGrip() {
    PalmGame(Family::Pico);
    g_rt.refusedPaths = {"/user/hand/left/input/palm_ext/pose", "/user/hand/left/input/grip_surface/pose"};
    EmulateIfNeeded(XR_NULL_HANDLE);
    CHECK(Has("is bound to grip on the device (tried with the runtime; palm_ext accepted 0, grip_surface accepted 0)"));
    CHECK(Has("valve controls translated with the overrides"));
    WriteControllerFiles(true);
    CHECK(Count(g_tablesText, "palm_ext/pose") == 0);
    CHECK(g_palmPath.load() == (int)gp::PalmPath::Grip && !g_palmGuard.load());
    CHECK(g_controlsText.find("\npalm=1\n") != std::string::npos);
}

void PalmSurfaceWhenOnlyThatIsAccepted() {
    PalmGame(Family::Meta);
    g_rt.refusedPaths = {"/user/hand/left/input/palm_ext/pose"};
    EmulateIfNeeded(XR_NULL_HANDLE);
    CHECK(Has("is bound to grip_surface on the device (tried with the runtime; palm_ext accepted 0, grip_surface accepted 1)"));
    CHECK(g_palmGuard.load());
}

// A game with no palm pose: nothing is tried, nothing is said, nothing is changed.
void NoPalmGameIsUnchanged() {
    Setup(Family::Pico);
    g_writeControlsText = [](const std::string& text) { g_controlsText = text; };
    GiveTable((XrPath)9999, RedMatter1());
    EmulateIfNeeded(XR_NULL_HANDLE);
    CHECK(Has("valve controls translated with the overrides"));
    CHECK(!Has("palm pose"));
    CHECK(!g_gameHasPalm.load() && g_palmSpaceCount.load() == 0 && g_palmActions.empty());
    CHECK(g_controlsText.find("palm=") == std::string::npos);
    for (const std::string& line : g_transcript) CHECK(line.find("n=1 h=") == std::string::npos || line.find("RT suggest") == std::string::npos);  // no trial binding
    // A pose the runtime gives goes through the layer bit for bit, with a tilt in the environment or not.
    setenv("GAMEPORT_XR_HAND_TILT", "10,20,30", 1);
    g_locateSpace = [](XrSpace, XrSpace, XrTime, XrSpaceLocation* location) -> XrResult {
        location->locationFlags = XR_SPACE_LOCATION_ORIENTATION_VALID_BIT | XR_SPACE_LOCATION_POSITION_VALID_BIT;
        location->pose.orientation = {0.1f, 0.2f, 0.3f, 0.927f};
        location->pose.position = {1, 2, 3};
        return XR_SUCCESS;
    };
    XrSpaceLocation where{XR_TYPE_SPACE_LOCATION};
    CHECK(XR_SUCCEEDED(Layer_xrLocateSpace(reinterpret_cast<XrSpace>(static_cast<uintptr_t>(5)), reinterpret_cast<XrSpace>(static_cast<uintptr_t>(6)), 0, &where)));
    const XrQuaternionf same{0.1f, 0.2f, 0.3f, 0.927f};
    CHECK(memcmp(&where.pose.orientation, &same, sizeof(same)) == 0);
}

// The test file that turns the palm off puts the old behaviour back: the Frame's pose is not bound at all, and nothing about the palm is said.
void PalmOffByTestFile() {
    if (!GamePortFolder().empty()) { puts("skipped: the test files are read from the game's folder here"); return; }
    FILE* out = fopen("xr_palm_pose_off.txt", "w");
    CHECK(out != nullptr);
    if (!out) return;
    fputs("1\n", out);
    fclose(out);
    PalmGame(Family::Pico);
    EmulateIfNeeded(XR_NULL_HANDLE);
    remove("xr_palm_pose_off.txt");
    CHECK(Has("grip_surface->nothing"));
    CHECK(!Has("palm pose:"));
    CHECK(!g_gameHasPalm.load());
    CHECK(g_controlsText.find("palm=") == std::string::npos);
}

void PalmForcedToGripByTestFile() {
    if (!GamePortFolder().empty()) { puts("skipped: the test files are read from the game's folder here"); return; }
    FILE* out = fopen("xr_palm_path.txt", "w");
    CHECK(out != nullptr);
    if (!out) return;
    fputs("grip\n", out);
    fclose(out);
    PalmGame(Family::Pico);
    EmulateIfNeeded(XR_NULL_HANDLE);
    remove("xr_palm_path.txt");
    CHECK(Has("is bound to grip on the device (forced by a test file;"));
    WriteControllerFiles(true);
    CHECK(Count(g_tablesText, "palm_ext/pose") == 0);
    for (const std::string& line : g_transcript) CHECK(line.find("RT suggest") == std::string::npos || line.find(" n=1 ") == std::string::npos);  // forced: nothing tried
}

// The spaces made from the palm action, located: the player's tilt applies to them only.
XrSpace SpaceOf(uintptr_t n) { return reinterpret_cast<XrSpace>(n); }

XrResult XRAPI_CALL FakeCreateActionSpace(XrSession, const XrActionSpaceCreateInfo*, XrSpace* space) {
    static uintptr_t next = 1000;
    *space = SpaceOf(next++);
    return XR_SUCCESS;
}

struct PalmFake { static inline bool palmValid = true; };
XrResult XRAPI_CALL FakeLocate(XrSpace space, XrSpace base, XrTime, XrSpaceLocation* location) {
    const uintptr_t id = reinterpret_cast<uintptr_t>(space), baseId = reinterpret_cast<uintptr_t>(base);
    location->locationFlags = XR_SPACE_LOCATION_ORIENTATION_VALID_BIT | XR_SPACE_LOCATION_POSITION_VALID_BIT;
    location->pose.position = {0.5f, 1.0f, -0.25f};
    const gp::Quat grip = gp::FromTilt(gp::Tilt{0, 30, 0});
    if (id == 1000 && baseId == 1002) {  // the palm space of the left hand in the left grip space: a pitch of 20 degrees
        const gp::Quat q = gp::FromTilt(gp::Tilt{20, 0, 0});
        location->pose.orientation = {q.x, q.y, q.z, q.w};
        return XR_SUCCESS;
    }
    if (id == 1000 && !PalmFake::palmValid) {
        location->locationFlags = 0;
        return XR_SUCCESS;
    }
    location->pose.orientation = {grip.x, grip.y, grip.z, grip.w};
    return XR_SUCCESS;
}

// A game with a palm action and a grip action, their spaces made: ids 1000 (palm, left), 1001 (palm, right), 1002 (grip, left).
void PalmSpaces(Family family) {
    const auto table = PalmGame(family);
    EmulateIfNeeded(XR_NULL_HANDLE);
    g_createActionSpace = FakeCreateActionSpace;
    g_locateSpace = FakeLocate;
    // The palm actions are the last two of the table, the left grip is the 11th.
    XrActionSpaceCreateInfo info{XR_TYPE_ACTION_SPACE_CREATE_INFO};
    XrSpace made = XR_NULL_HANDLE;
    info.subactionPath = Id("/user/hand/left");
    info.action = table[table.size() - 2].action;
    Layer_xrCreateActionSpace(XR_NULL_HANDLE, &info, &made);  // 1000
    info.subactionPath = Id("/user/hand/right");
    info.action = table[table.size() - 1].action;
    Layer_xrCreateActionSpace(XR_NULL_HANDLE, &info, &made);  // 1001
    info.subactionPath = Id("/user/hand/left");
    info.action = table[10].action;
    Layer_xrCreateActionSpace(XR_NULL_HANDLE, &info, &made);  // 1002, the grip pose
}

gp::Quat Locate(uintptr_t space, uintptr_t base = 7) {
    XrSpaceLocation where{XR_TYPE_SPACE_LOCATION};
    Layer_xrLocateSpace(SpaceOf(space), SpaceOf(base), 0, &where);
    return {where.pose.orientation.x, where.pose.orientation.y, where.pose.orientation.z, where.pose.orientation.w};
}

bool Same(const gp::Quat& a, const gp::Quat& b) { return memcmp(&a, &b, sizeof(a)) == 0; }
bool Near(const gp::Quat& a, const gp::Quat& b) { return std::fabs(a.x - b.x) + std::fabs(a.y - b.y) + std::fabs(a.z - b.z) + std::fabs(a.w - b.w) < 1e-3f || std::fabs(a.x + b.x) + std::fabs(a.y + b.y) + std::fabs(a.z + b.z) + std::fabs(a.w + b.w) < 1e-3f; }

void TiltCase(const char* value, bool expectTilt) {
    if (value) setenv("GAMEPORT_XR_HAND_TILT", value, 1);
    PalmSpaces(Family::Pico);
    CHECK(g_palmSpaceCount.load() == 2);
    const gp::Quat grip = gp::FromTilt(gp::Tilt{0, 30, 0});
    const gp::Quat palm = Locate(1000), right = Locate(1001), other = Locate(1002);
    CHECK(Same(other, grip));  // the game's own grip space is never turned
    if (expectTilt) {
        CHECK(Near(palm, gp::ApplyLocal(grip, gp::Tilt{0, 90, 0})) && Near(right, palm));
        CHECK(Has("palm pose: the hand tilt is now 0.0,90.0,0.0"));
    } else {
        CHECK(Same(palm, grip) && Same(right, grip));  // not a single bit changed
        CHECK(!Has("palm pose: the hand tilt is now"));
    }
}
void TiltAbsent() { unsetenv("GAMEPORT_XR_HAND_TILT"); TiltCase(nullptr, false); }
void TiltZero() { TiltCase("0,0,0", false); }
void TiltGarbage() { TiltCase("steep;nonsense", false); }
void TiltOutOfRange() { TiltCase("0,500,0", false); }
void TiltNotFinite() { TiltCase("nan,0,0", false); }
void TiltApplied() { TiltCase("0,90,0", true); }

// A palm pose the runtime accepts but does not serve: the game's grip pose is given in its place, and the action is made active.
void UnservedPalmGivesTheGrip() {
    PalmFake::palmValid = false;
    unsetenv("GAMEPORT_XR_HAND_TILT");
    PalmSpaces(Family::Pico);
    CHECK(g_palmGuard.load());
    const gp::Quat grip = gp::FromTilt(gp::Tilt{0, 30, 0});
    CHECK(Same(Locate(1000), grip));
    CHECK(Has("palm pose: the runtime gives no place for the pose bound to the palm, the game's grip pose is given instead"));
    // Its state: inactive for the palm, active for the grip.
    g_getActionPose = [](XrSession, const XrActionStateGetInfo* info, XrActionStatePose* state) -> XrResult {
        state->isActive = info->action == reinterpret_cast<XrAction>(static_cast<uintptr_t>(0)) ? XR_FALSE : (g_palmActions.count((uint64_t)info->action) ? XR_FALSE : XR_TRUE);
        return XR_SUCCESS;
    };
    XrActionStateGetInfo get{XR_TYPE_ACTION_STATE_GET_INFO};
    get.action = reinterpret_cast<XrAction>(static_cast<uintptr_t>(*g_palmActions.begin()));
    get.subactionPath = Id("/user/hand/left");
    XrActionStatePose answer{XR_TYPE_ACTION_STATE_POSE};
    CHECK(XR_SUCCEEDED(Layer_xrGetActionStatePose(XR_NULL_HANDLE, &get, &answer)));
    CHECK(answer.isActive == XR_TRUE);
}

// Without a game grip pose the grip is not substituted and the answer stays as the runtime gave it.
void MeasureGivesTheRotation() {
    unsetenv("GAMEPORT_XR_HAND_TILT");
    g_palmMeasureMs = 20;
    g_palmSampleGapMs = 0;
    g_palmMinSamples = 5;
    PalmSpaces(Family::Pico);
    // The palm space (1000) in the grip space (1002): 20 degrees of pitch, as FakeLocate says.
    for (int i = 0; i < 60; i++) {
        Locate(1000);
        std::this_thread::sleep_for(std::chrono::milliseconds(1));
    }
    WriteControllerFiles(true);
    CHECK(g_usageText.find("palm|hand=left|bound=palm_ext|n=") != std::string::npos);
    CHECK(g_usageText.find("|pitch=20.0|yaw=0.0|roll=0.0|q=") != std::string::npos);
    // The right hand has no grip space of the game: said once, with the reason.
    for (int i = 0; i < 60; i++) {
        Locate(1001);
        std::this_thread::sleep_for(std::chrono::milliseconds(1));
    }
    WriteControllerFiles(true);
    CHECK(g_usageText.find("palm|hand=right|bound=palm_ext|n=0|reason=no_grip_space") != std::string::npos);
}

// Two tables of a Touch's shape that the runtime does not name: neither is named, each keeps its own name, and nothing is translated from them.
void TouchShapedUnnamedKeptApart() {
    Setup(Family::Meta);
    const std::vector<std::string> touchLike = {"/user/hand/left/input/x/click", "/user/hand/left/input/trigger/value", "/user/hand/right/input/a/click",
                                                "/user/hand/right/input/trigger/value"};
    GiveTable((XrPath)9001, touchLike);
    GiveTable((XrPath)9002, touchLike);
    GiveTable((XrPath)9001, touchLike);  // the same handle again: the same name
    CHECK(g_stash.count("?unnamed#1") == 1 && g_stash.count("?unnamed#2") == 1 && g_stash.count("?unnamed#3") == 0);
    CHECK(g_stash.count(kFrame) == 0 && g_stash.count("") == 0);
    CHECK(Has("a profile without a name, kept as ?unnamed#1: not taken for any profile (ambiguous); it fits "));
    EmulateIfNeeded(XR_NULL_HANDLE);
    CHECK(!g_emulating.load());
    CHECK(g_tablesText.find("|?unnamed#1|name_src=none|conf=ambiguous|") != std::string::npos);
    CHECK(g_tablesText.find("verdict=not_used|why=profile_not_named\n") != std::string::npos);
    // Not among the profiles the page offers.
    CHECK(!ReportableProfile("?unnamed#1"));
}

// The game asked for a profile by a name the runtime refused, then gave a table with no handle: that name is the witness, even with no control of the Frame's own.
void WitnessFromRefusedName() {
    Setup(Family::Pico);
    g_refusedNames.insert("/interaction_profiles/valve/frame_controller");
    g_stringToPath = RefusingStringToPath;
    XrPath path = XR_NULL_PATH;
    CHECK(XR_FAILED(Layer_xrStringToPath(XR_NULL_HANDLE, "/interaction_profiles/valve/frame_controller", &path)));
    CHECK(Has("the runtime refused the game's name of a profile, /interaction_profiles/valve/frame_controller"));
    GiveTable(XR_NULL_PATH, {"/user/hand/right/input/a/click", "/user/hand/right/input/trigger/value", "/user/hand/left/input/trigger/value"});
    CHECK(g_stash.count("/interaction_profiles/valve/frame_controller") == 1);
    CHECK(Has("a profile without a name: the game named it /interaction_profiles/valve/frame_controller, which the runtime refused: taken for it"));
    WriteControllerFiles(true);
    CHECK(g_tablesText.find("|/interaction_profiles/valve/frame_controller|name_src=witness|conf=witness|") != std::string::npos);
    CHECK(g_tablesText.find("|witness=handle=null,refused_name=/interaction_profiles/valve/frame_controller|") != std::string::npos);
}

// A gamepad's table without a name: its D-pad and view button are not taken for the Steam Frame's any more.
void GamepadUnnamedNotFrame() {
    Setup(Family::Meta);
    GiveTable((XrPath)9003, {"/user/gamepad/input/dpad_up/click", "/user/gamepad/input/view/click", "/user/gamepad/input/a/click"});
    CHECK(g_stash.count(kFrame) == 0);
    CHECK(!Has("taken for /interaction_profiles/valve/frame_controller_valve"));
}

}  // namespace

int main(int argc, char** argv) {
    return fixture::RunCases(argc, argv,
                             {{"RedMatterUnnamedTakenForFrame", RedMatterUnnamedTakenForFrame},
                              {"SurfaceGripPoseFollowsThePalm", SurfaceGripPoseFollowsThePalm},
                              {"PalmRefusedFallsBackToTheGrip", PalmRefusedFallsBackToTheGrip},
                              {"PalmSurfaceWhenOnlyThatIsAccepted", PalmSurfaceWhenOnlyThatIsAccepted},
                              {"NoPalmGameIsUnchanged", NoPalmGameIsUnchanged},
                              {"PalmOffByTestFile", PalmOffByTestFile},
                              {"PalmForcedToGripByTestFile", PalmForcedToGripByTestFile},
                              {"TiltAbsent", TiltAbsent},
                              {"TiltZero", TiltZero},
                              {"TiltGarbage", TiltGarbage},
                              {"TiltOutOfRange", TiltOutOfRange},
                              {"TiltNotFinite", TiltNotFinite},
                              {"TiltApplied", TiltApplied},
                              {"UnservedPalmGivesTheGrip", UnservedPalmGivesTheGrip},
                              {"MeasureGivesTheRotation", MeasureGivesTheRotation},
                              {"TouchShapedUnnamedKeptApart", TouchShapedUnnamedKeptApart},
                              {"WitnessFromRefusedName", WitnessFromRefusedName},
                              {"GamepadUnnamedNotFrame", GamepadUnnamedNotFrame}});
}
