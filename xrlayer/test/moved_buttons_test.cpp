// The buttons the translation moves to the other hand (xrlayer/cross_hand.h), with a fake runtime that makes actions and answers them from the table it was given, as a
// runtime does: a binding counts for the hand its path is on. The table is Arizona Sunshine's for the Steam Frame, whose right menu goes to the device's left menu: the game
// asks its menu action for both hands (the right menu, and the left "view" button), and heard one press of the device's menu on both, which opened its menu and closed it
// in the same frame. Run by scripts/test_xr_layer.sh when the OpenXR headers are there; each case runs in its own process.
#include "emulate_fixture.h"

namespace {

using namespace fixture;

// What the fake runtime keeps: the last table given for the Pico 4's controllers, the sets attached and synced, and the device's buttons held.
std::vector<XrActionSuggestedBinding> g_picoTable;
std::vector<XrActionSet> g_attached;
std::vector<XrActiveActionSet> g_synced;
std::set<std::string> g_held;
uint64_t g_nextHandle = 7000;
bool g_refuseAttachWithLayerSet = false;
const XrSession kSession = reinterpret_cast<XrSession>(static_cast<uintptr_t>(77));

XrResult XRAPI_CALL FakeCreateActionSet(XrInstance, const XrActionSetCreateInfo* info, XrActionSet* set) {
    *set = reinterpret_cast<XrActionSet>(static_cast<uintptr_t>(g_nextHandle++));
    g_transcript.push_back(std::string("RT createActionSet ") + info->actionSetName);
    return XR_SUCCESS;
}

XrResult XRAPI_CALL FakeCreateAction(XrActionSet, const XrActionCreateInfo*, XrAction* action) {
    *action = reinterpret_cast<XrAction>(static_cast<uintptr_t>(g_nextHandle++));
    return XR_SUCCESS;
}

XrResult XRAPI_CALL RecordingSuggest(XrInstance instance, const XrInteractionProfileSuggestedBinding* suggested) {
    const XrResult result = FakeSuggest(instance, suggested);
    if (XR_SUCCEEDED(result) && g_rt.names[suggested->interactionProfile] == kPico) {
        g_picoTable.assign(suggested->suggestedBindings, suggested->suggestedBindings + suggested->countSuggestedBindings);
    }
    return result;
}

XrResult XRAPI_CALL FakeAttach(XrSession, const XrSessionActionSetsAttachInfo* info) {
    if (g_refuseAttachWithLayerSet && info->countActionSets > 1) return XR_ERROR_VALIDATION_FAILURE;
    g_attached.assign(info->actionSets, info->actionSets + info->countActionSets);
    return XR_SUCCESS;
}

XrResult XRAPI_CALL FakeSync(XrSession, const XrActionsSyncInfo* info) {
    g_synced.assign(info->activeActionSets, info->activeActionSets + info->countActiveActionSets);
    return XR_SUCCESS;
}

// The action's bindings on the hand asked (all of them when none is named): active when it has any, pressed when one of them is held.
XrResult XRAPI_CALL FakeGetBoolean(XrSession, const XrActionStateGetInfo* info, XrActionStateBoolean* state) {
    const std::string hand = info->subactionPath == XR_NULL_PATH ? "" : g_rt.names[info->subactionPath] + "/";
    bool active = false, pressed = false;
    for (const XrActionSuggestedBinding& binding : g_picoTable) {
        if (binding.action != info->action) continue;
        const std::string& path = g_rt.names[binding.binding];
        if (!hand.empty() && path.compare(0, hand.size(), hand) != 0) continue;
        active = true;
        pressed = pressed || g_held.count(path) > 0;
    }
    state->isActive = active ? XR_TRUE : XR_FALSE;
    state->currentState = pressed ? XR_TRUE : XR_FALSE;
    state->changedSinceLastSync = XR_FALSE;
    state->lastChangeTime = 0;
    return XR_SUCCESS;
}

// The controls bound to an action, from the table given, in the two calls OpenXR asks for.
XrResult XRAPI_CALL FakeBoundSources(XrSession, const XrBoundSourcesForActionEnumerateInfo* info, uint32_t capacity, uint32_t* count, XrPath* sources) {
    std::vector<XrPath> found;
    for (const XrActionSuggestedBinding& binding : g_picoTable) if (binding.action == info->action) found.push_back(binding.binding);
    *count = (uint32_t)found.size();
    if (capacity == 0) return XR_SUCCESS;
    if (capacity < found.size()) return XR_ERROR_SIZE_INSUFFICIENT;
    std::copy(found.begin(), found.end(), sources);
    return XR_SUCCESS;
}

struct GameActions {
    XrActionSet set = XR_NULL_HANDLE;
    std::map<std::string, XrAction> byName;
};

// Arizona Sunshine's actions and its table for the Steam Frame's controllers (as the layer read them on a Pico 4 Ultra), made through the layer.
GameActions MakeArizonaSunshine() {
    GameActions game;
    XrActionSetCreateInfo setInfo{XR_TYPE_ACTION_SET_CREATE_INFO};
    strcpy(setInfo.actionSetName, "steamframecontroller");
    strcpy(setInfo.localizedActionSetName, "steamframecontrolleropenxr");
    Layer_xrCreateActionSet(g_instance, &setInfo, &game.set);
    struct Item { const char* name; XrActionType type; std::vector<const char*> paths; };
    const std::vector<Item> items = {
        {"thumbstick", XR_ACTION_TYPE_VECTOR2F_INPUT, {"/user/hand/left/input/thumbstick", "/user/hand/right/input/thumbstick"}},
        {"grip", XR_ACTION_TYPE_FLOAT_INPUT, {"/user/hand/left/input/squeeze/value", "/user/hand/right/input/squeeze/value"}},
        {"grippressed", XR_ACTION_TYPE_BOOLEAN_INPUT, {"/user/hand/left/input/squeeze/click", "/user/hand/right/input/squeeze/click"}},
        {"menu", XR_ACTION_TYPE_BOOLEAN_INPUT, {"/user/hand/right/input/menu/click", "/user/hand/left/input/view/click"}},
        {"facebuttontop", XR_ACTION_TYPE_BOOLEAN_INPUT, {"/user/hand/right/input/y/click", "/user/hand/left/input/dpad_up/click"}},
        {"facebuttonoutside", XR_ACTION_TYPE_BOOLEAN_INPUT, {"/user/hand/right/input/b/click", "/user/hand/left/input/dpad_left/click"}},
        {"facebuttonbottom", XR_ACTION_TYPE_BOOLEAN_INPUT, {"/user/hand/right/input/a/click", "/user/hand/left/input/dpad_down/click"}},
        {"facebuttoninside", XR_ACTION_TYPE_BOOLEAN_INPUT, {"/user/hand/right/input/x/click", "/user/hand/left/input/dpad_right/click"}},
        {"trigger", XR_ACTION_TYPE_FLOAT_INPUT, {"/user/hand/left/input/trigger/value", "/user/hand/right/input/trigger/value"}},
        {"triggerpressed", XR_ACTION_TYPE_BOOLEAN_INPUT, {"/user/hand/left/input/trigger/value", "/user/hand/right/input/trigger/value"}},
        {"thumbstickclicked", XR_ACTION_TYPE_BOOLEAN_INPUT, {"/user/hand/left/input/thumbstick/click", "/user/hand/right/input/thumbstick/click"}},
        {"bumperbutton", XR_ACTION_TYPE_BOOLEAN_INPUT, {"/user/hand/left/input/bumper/click", "/user/hand/right/input/bumper/click"}},
        {"devicepose", XR_ACTION_TYPE_POSE_INPUT, {"/user/hand/left/input/grip/pose", "/user/hand/right/input/grip/pose"}},
        {"pointer", XR_ACTION_TYPE_POSE_INPUT, {"/user/hand/left/input/aim/pose", "/user/hand/right/input/aim/pose"}},
        {"haptic", XR_ACTION_TYPE_VIBRATION_OUTPUT, {"/user/hand/left/output/haptic", "/user/hand/right/output/haptic"}},
    };
    const XrPath hands[2] = {Id("/user/hand/right"), Id("/user/hand/left")};
    std::vector<XrActionSuggestedBinding> table;
    for (const Item& item : items) {
        XrActionCreateInfo info{XR_TYPE_ACTION_CREATE_INFO};
        snprintf(info.actionName, sizeof(info.actionName), "%s", item.name);
        snprintf(info.localizedActionName, sizeof(info.localizedActionName), "%s", item.name);
        info.actionType = item.type;
        info.countSubactionPaths = 2;
        info.subactionPaths = hands;
        XrAction action = XR_NULL_HANDLE;
        Layer_xrCreateAction(game.set, &info, &action);
        game.byName[item.name] = action;
        for (const char* path : item.paths) table.push_back(XrActionSuggestedBinding{action, Id(path)});
    }
    g_stash[kFrame] = table;
    g_profileHandles[kFrame] = Id(kFrame);
    return game;
}

void Start() {
    Reset(Family::Pico);
    g_instance = reinterpret_cast<XrInstance>(static_cast<uintptr_t>(1));
    g_createActionSet = FakeCreateActionSet;
    g_createAction = FakeCreateAction;
    g_suggestBindings = RecordingSuggest;
    g_attachActionSets = FakeAttach;
    g_syncActions = FakeSync;
    g_getActionBoolean = FakeGetBoolean;
    g_enumerateBoundSources = FakeBoundSources;
}

// The controls the game is told are bound to [action].
std::vector<std::string> Sources(const GameActions& game, const char* action) {
    XrBoundSourcesForActionEnumerateInfo info{XR_TYPE_BOUND_SOURCES_FOR_ACTION_ENUMERATE_INFO};
    info.action = game.byName.at(action);
    uint32_t count = 0;
    CHECK(XR_SUCCEEDED(Layer_xrEnumerateBoundSourcesForAction(kSession, &info, 0, &count, nullptr)));
    std::vector<XrPath> paths(count, XR_NULL_PATH);
    if (count > 1) {
        uint32_t asked = 0;
        CHECK(Layer_xrEnumerateBoundSourcesForAction(kSession, &info, count - 1, &asked, paths.data()) == XR_ERROR_SIZE_INSUFFICIENT);
        CHECK(asked == count);
    }
    if (count > 0) CHECK(XR_SUCCEEDED(Layer_xrEnumerateBoundSourcesForAction(kSession, &info, count, &count, paths.data())));
    std::vector<std::string> names;
    for (XrPath path : paths) names.push_back(g_rt.names[path]);
    return names;
}

void Attach(const GameActions& game) {
    XrSessionActionSetsAttachInfo info{XR_TYPE_SESSION_ACTION_SETS_ATTACH_INFO};
    info.countActionSets = 1;
    info.actionSets = &game.set;
    CHECK(XR_SUCCEEDED(Layer_xrAttachSessionActionSets(kSession, &info)));
}

// The game syncs its set for [hand] ("" for both hands).
void Sync(const GameActions& game, const std::string& hand) {
    XrActiveActionSet active{game.set, hand.empty() ? XR_NULL_PATH : Id("/user/hand/" + hand)};
    XrActionsSyncInfo info{XR_TYPE_ACTIONS_SYNC_INFO};
    info.countActiveActionSets = 1;
    info.activeActionSets = &active;
    CHECK(XR_SUCCEEDED(Layer_xrSyncActions(kSession, &info)));
}

// What the game hears for [action] asked for [hand] ("" for no hand): -1 not active, 0 released, 1 pressed.
int Hears(const GameActions& game, const char* action, const std::string& hand) {
    XrActionStateGetInfo info{XR_TYPE_ACTION_STATE_GET_INFO};
    info.action = game.byName.at(action);
    info.subactionPath = hand.empty() ? XR_NULL_PATH : Id("/user/hand/" + hand);
    XrActionStateBoolean state{XR_TYPE_ACTION_STATE_BOOLEAN};
    if (XR_FAILED(Layer_xrGetActionStateBoolean(kSession, &info, &state))) return -2;
    if (state.isActive != XR_TRUE) return -1;
    return state.currentState == XR_TRUE ? 1 : 0;
}

// Whether the table given for the Pico 4's controllers binds [path] to the game's [action].
bool GameBinds(const GameActions& game, const char* action, const char* path) {
    for (const XrActionSuggestedBinding& binding : g_picoTable) {
        if (binding.action == game.byName.at(action) && g_rt.names[binding.binding] == path) return true;
    }
    return false;
}

// Whether the table binds [path] to an action that is none of the game's (the layer's).
bool LayerBinds(const GameActions& game, const char* path) {
    for (const XrActionSuggestedBinding& binding : g_picoTable) {
        if (g_rt.names[binding.binding] != path) continue;
        bool ofTheGame = false;
        for (const auto& item : game.byName) ofTheGame = ofTheGame || item.second == binding.action;
        if (!ofTheGame) return true;
    }
    return false;
}

// A failed case, or one asked with --print, shows what the layer did.
void Finish() {
    if (g_print || g_failures > 0) std::printf("%s", Transcript().c_str());
}

void MenuIsHeardOnTheHandTheGameBoundItOn() {
    Start();
    const GameActions game = MakeArizonaSunshine();
    Attach(game);
    // The device's left menu is the layer's, not the game's menu action (which the runtime would credit to the left hand), and the layer's set is attached with the game's.
    CHECK(!GameBinds(game, "menu", "/user/hand/left/input/menu/click"));
    CHECK(LayerBinds(game, "/user/hand/left/input/menu/click"));
    CHECK(g_attached.size() == 2 && g_attached[0] == game.set);
    Sync(game, "");
    CHECK(g_synced.size() == 2 && g_synced[1].actionSet == g_attached[1]);

    // Released: the right hand's menu is active (the moved button is its only control), the left "view" button has nothing on the device.
    CHECK(Hears(game, "menu", "right") == 0);
    CHECK(Hears(game, "menu", "left") == -1);
    // One press of the device's menu: the right menu only.
    g_held = {"/user/hand/left/input/menu/click"};
    CHECK(Hears(game, "menu", "right") == 1);
    CHECK(Hears(game, "menu", "left") == -1);
    CHECK(Hears(game, "menu", "") == 1);
    g_held.clear();
    CHECK(Hears(game, "menu", "right") == 0);
    CHECK(CountLogs("moved buttons: the layer's set of") == 1);
    Finish();
}

void MovedXIsNotHeardAsTheLeftDpad() {
    Start();
    const GameActions game = MakeArizonaSunshine();
    Attach(game);
    Sync(game, "");
    // The Steam Frame's right X is on the device's left X, its left d-pad right on the device's left Y.
    CHECK(LayerBinds(game, "/user/hand/left/input/x/click"));
    CHECK(GameBinds(game, "facebuttoninside", "/user/hand/left/input/y/click"));
    CHECK(!GameBinds(game, "facebuttoninside", "/user/hand/left/input/x/click"));
    g_held = {"/user/hand/left/input/x/click"};
    CHECK(Hears(game, "facebuttoninside", "right") == 1);
    CHECK(Hears(game, "facebuttoninside", "left") == 0);
    // The device's left Y is the left d-pad right, not the right X.
    g_held = {"/user/hand/left/input/y/click"};
    CHECK(Hears(game, "facebuttoninside", "left") == 1);
    CHECK(Hears(game, "facebuttoninside", "right") == 0);
    // A control on its own hand is untouched.
    g_held = {"/user/hand/right/input/a/click"};
    CHECK(Hears(game, "facebuttonbottom", "right") == 1);
    CHECK(Hears(game, "facebuttonbottom", "left") == 0);
    Finish();
}

void BothHalvesOfAFaceButtonCanBePressed() {
    Start();
    const GameActions game = MakeArizonaSunshine();
    Attach(game);
    Sync(game, "");
    // Budget Cuts (the same table): "press A and d-pad down" waits for the action of the bottom face button on both hands. The right half is the device's right A, the left half (the
    // d-pad down, made for the left hand) is on the device's left X, which it shares with the Steam Frame's right X.
    CHECK(GameBinds(game, "facebuttonbottom", "/user/hand/left/input/x/click"));
    g_held = {"/user/hand/right/input/a/click", "/user/hand/left/input/x/click"};
    CHECK(Hears(game, "facebuttonbottom", "right") == 1);
    CHECK(Hears(game, "facebuttonbottom", "left") == 1);
    // The left X alone: the left half, and the right X it shares the button with; never the right A.
    g_held = {"/user/hand/left/input/x/click"};
    CHECK(Hears(game, "facebuttonbottom", "left") == 1);
    CHECK(Hears(game, "facebuttonbottom", "right") == 0);
    CHECK(Hears(game, "facebuttoninside", "right") == 1);
    Finish();
}

void SharedButtonStillFiresBoth() {
    Start();
    const GameActions game = MakeArizonaSunshine();
    Attach(game);
    Sync(game, "");
    // The device's left Y takes the Steam Frame's right Y and its left d-pad up: one press fires both, as the layer meant.
    g_held = {"/user/hand/left/input/y/click"};
    CHECK(Hears(game, "facebuttontop", "right") == 1);
    CHECK(Hears(game, "facebuttontop", "left") == 1);
    Finish();
}

void SetTurnedOffForTheHandSilencesTheMovedButton() {
    Start();
    const GameActions game = MakeArizonaSunshine();
    Attach(game);
    g_held = {"/user/hand/left/input/menu/click"};
    // Before any sync nothing is heard; then the game's set made active for the left hand only.
    CHECK(Hears(game, "menu", "right") != 1);
    Sync(game, "left");
    CHECK(Hears(game, "menu", "right") != 1);
    Sync(game, "right");
    CHECK(Hears(game, "menu", "right") == 1);
    Finish();
}

void WithoutTheLayersActionsTheButtonStaysTheGames() {
    Start();
    const GameActions game = MakeArizonaSunshine();
    // A runtime that cannot make the layer's actions (the game's are made).
    g_createAction = nullptr;
    Attach(game);
    Sync(game, "");
    // As before the layer had its own actions: bound to the game's action, and read from the other hand for the game's.
    CHECK(GameBinds(game, "menu", "/user/hand/left/input/menu/click"));
    CHECK(g_attached.size() == 1);
    g_held = {"/user/hand/left/input/menu/click"};
    CHECK(Hears(game, "menu", "right") == 1);
    Finish();
}

void AGameWithSetPrioritiesKeepsItsOwnActions() {
    Start();
    g_setPriorities.store(true);
    const GameActions game = MakeArizonaSunshine();
    Attach(game);
    Sync(game, "");
    CHECK(GameBinds(game, "menu", "/user/hand/left/input/menu/click"));
    CHECK(g_attached.size() == 1);
    Finish();
}

void RefusedLayerSetLeavesTheGamesAttached() {
    Start();
    g_refuseAttachWithLayerSet = true;
    const GameActions game = MakeArizonaSunshine();
    Attach(game);
    CHECK(g_attached.size() == 1 && g_attached[0] == game.set);
    Sync(game, "");
    CHECK(g_synced.size() == 1);
    // The tables were given again with the button bound to the game's action, as before the layer had its own: heard for the game's hand.
    CHECK(GameBinds(game, "menu", "/user/hand/left/input/menu/click"));
    g_held = {"/user/hand/left/input/menu/click"};
    CHECK(Hears(game, "menu", "right") == 1);
    CHECK(CountLogs("moved buttons: the runtime refused the layer's set") == 1);
    Finish();
}

void TheGameIsToldWhereItsMovedButtonsAre() {
    Start();
    const GameActions game = MakeArizonaSunshine();
    Attach(game);
    // The menu's only control is a moved button: the game still finds it, once.
    CHECK(Sources(game, "menu") == std::vector<std::string>{"/user/hand/left/input/menu/click"});
    // An action with a control of its own and a moved one: both are told.
    const std::vector<std::string> inside = Sources(game, "facebuttoninside");
    CHECK(inside.size() == 2);
    CHECK(std::count(inside.begin(), inside.end(), "/user/hand/left/input/x/click") == 1);
    CHECK(std::count(inside.begin(), inside.end(), "/user/hand/left/input/y/click") == 1);
    Finish();
}

void RefusedOnASecondSessionStopsSyncingTheLayersSet() {
    Start();
    const GameActions game = MakeArizonaSunshine();
    Attach(game);
    g_refuseAttachWithLayerSet = true;
    Attach(game);
    Sync(game, "");
    CHECK(g_synced.size() == 1 && g_synced[0].actionSet == game.set);
    Finish();
}

}  // namespace

int main(int argc, char** argv) {
    return RunCases(argc, argv,
                    {
                        {"MenuIsHeardOnTheHandTheGameBoundItOn", MenuIsHeardOnTheHandTheGameBoundItOn},
                        {"MovedXIsNotHeardAsTheLeftDpad", MovedXIsNotHeardAsTheLeftDpad},
                        {"BothHalvesOfAFaceButtonCanBePressed", BothHalvesOfAFaceButtonCanBePressed},
                        {"SharedButtonStillFiresBoth", SharedButtonStillFiresBoth},
                        {"SetTurnedOffForTheHandSilencesTheMovedButton", SetTurnedOffForTheHandSilencesTheMovedButton},
                        {"WithoutTheLayersActionsTheButtonStaysTheGames", WithoutTheLayersActionsTheButtonStaysTheGames},
                        {"AGameWithSetPrioritiesKeepsItsOwnActions", AGameWithSetPrioritiesKeepsItsOwnActions},
                        {"RefusedLayerSetLeavesTheGamesAttached", RefusedLayerSetLeavesTheGamesAttached},
                        {"TheGameIsToldWhereItsMovedButtonsAre", TheGameIsToldWhereItsMovedButtonsAre},
                        {"RefusedOnASecondSessionStopsSyncingTheLayersSet", RefusedOnASecondSessionStopsSyncingTheLayersSet},
                    });
}
