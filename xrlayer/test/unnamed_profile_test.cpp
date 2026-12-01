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
    CHECK(g_tablesText.find("|from=left:view|to=/interaction_profiles/bytedance/pico4_controller\n") != std::string::npos);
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
                              {"TouchShapedUnnamedKeptApart", TouchShapedUnnamedKeptApart},
                              {"WitnessFromRefusedName", WitnessFromRefusedName},
                              {"GamepadUnnamedNotFrame", GamepadUnnamedNotFrame}});
}
