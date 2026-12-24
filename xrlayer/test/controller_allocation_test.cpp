// Host test of controller_allocation.h: scripts/test_xr_layer.sh. No framework; a failed check prints and the exit code is 1.
#include <cstdio>
#include <cstdlib>
#include <set>

#include "../controller_allocation.h"

static int failures = 0;
#define CHECK(cond) do { if (!(cond)) { std::printf("FAILED line %d: %s\n", __LINE__, #cond); failures++; } } while (0)

using gp::Targets;

static Targets T(std::initializer_list<const char*> items) { return Targets(items.begin(), items.end()); }
static std::map<std::string, Targets> none() { return {}; }

int main() {
    // Red Matter 2 on a Steam Frame table with the d-pad: the Steam Frame's X and Y are copies of B and A (their actions are also bound to B and A), so they take no control, and the d-pad
    // keeps the device's left X and Y to itself.
    {
        auto a = gp::Allocate({"right:a", "right:b", "right:x", "right:y", "left:dpad_up", "left:dpad_down", "left:dpad_left", "left:dpad_right"}, none(), false);
        std::map<std::string, std::set<unsigned long long>> actions = {
            {"right:a", {14, 19}}, {"right:b", {25, 20}}, {"right:x", {25, 20}}, {"right:y", {14}},
            {"left:dpad_up", {24, 22}}, {"left:dpad_down", {13, 21}}, {"left:dpad_left", {13, 21}}, {"left:dpad_right", {24, 22}}};
        gp::DropCopies(a, actions, none(), false);
        CHECK(a["right:x"].empty());
        CHECK(a["right:y"].empty());
        CHECK(a["right:a"] == T({"right:a"}));
        CHECK(a["left:dpad_up"] == T({"left:y"}));
        CHECK(a["left:dpad_down"] == T({"left:x"}));
        CHECK(a["left:dpad_left"] == T({"left:x"}));
        CHECK(a["left:dpad_right"] == T({"left:y"}));
        // The d-pad's controls still share the two buttons between them, and nothing else does.
        for (const auto& [target, sources] : gp::SharedTargets(a)) for (const std::string& source : sources) CHECK(source.rfind("left:dpad_", 0) == 0);
    }
    // Vertigo's table (Budget Cuts, Arizona Sunshine): each face button's action is bound to a button of the right hand and a direction of the left d-pad (bottom: right A and d-pad down;
    // outside: B and left; inside: X and right; top: Y and up). The actions are made for each hand apart: the left d-pad down is the left hand's "bottom", not a copy of the right A, and the
    // game's "press A and d-pad down" needs it. It shares the device's left X, as the d-pad up already shared Y.
    {
        const std::set<std::string> used = {"right:a", "right:b", "right:x", "right:y", "left:dpad_up", "left:dpad_down", "left:dpad_left", "left:dpad_right"};
        std::map<std::string, std::set<unsigned long long>> actions = {
            {"right:a", {11}}, {"left:dpad_down", {11}}, {"right:b", {9}}, {"left:dpad_left", {9}},
            {"right:x", {13}}, {"left:dpad_right", {13}}, {"right:y", {7}}, {"left:dpad_up", {7}}};
        auto a = gp::Allocate(used, none(), false);
        gp::DropCopies(a, actions, none(), false, {7, 9, 11, 13});
        CHECK(a["right:a"] == T({"right:a"}));
        CHECK(a["right:b"] == T({"right:b"}));
        CHECK(a["right:x"] == T({"left:x"}));
        CHECK(a["right:y"] == T({"left:y"}));
        CHECK(a["left:dpad_down"] == T({"left:x"}));
        CHECK(a["left:dpad_left"] == T({"left:x"}));
        CHECK(a["left:dpad_up"] == T({"left:y"}));
        CHECK(a["left:dpad_right"] == T({"left:y"}));
        // The same table with actions the game did not make for each hand apart: right A and B already fire them, so the d-pad down and left are copies, as before.
        auto b = gp::Allocate(used, none(), false);
        gp::DropCopies(b, actions, none(), false);
        CHECK(b["left:dpad_down"].empty());
        CHECK(b["left:dpad_left"].empty());
        CHECK(b["left:dpad_up"] == T({"left:y"}));
    }
    // A copy on the same hand stays a copy even when the action is made for each hand apart (Red Matter 2's X, bound to B's action).
    {
        auto a = gp::Allocate({"right:a", "right:b", "right:x", "right:y", "left:dpad_up", "left:dpad_down", "left:dpad_left", "left:dpad_right"}, none(), false);
        std::map<std::string, std::set<unsigned long long>> actions = {
            {"right:a", {14, 19}}, {"right:b", {25, 20}}, {"right:x", {25, 20}}, {"right:y", {14}},
            {"left:dpad_up", {24, 22}}, {"left:dpad_down", {13, 21}}, {"left:dpad_left", {13, 21}}, {"left:dpad_right", {24, 22}}};
        gp::DropCopies(a, actions, none(), false, {13, 14, 19, 20, 21, 22, 24, 25});
        CHECK(a["right:x"].empty());
        CHECK(a["right:y"].empty());
        CHECK(a["left:dpad_down"] == T({"left:x"}));
    }
    // Without the d-pad in the game nothing competes for the device's left X and Y: a copy keeps its fallback, as before.
    {
        auto a = gp::Allocate({"right:a", "right:b", "right:x", "right:y"}, none(), false);
        std::map<std::string, std::set<unsigned long long>> actions = {{"right:a", {14}}, {"right:b", {25}}, {"right:x", {25}}, {"right:y", {14}}};
        gp::DropCopies(a, actions, none(), false);
        CHECK(a["right:x"] == T({"left:x"}));
        CHECK(a["right:y"] == T({"left:y"}));
    }
    // A copy that is only partly a copy (one of its actions is on no control of its own) is kept; so is a control whose actions are unknown.
    {
        auto a = gp::Allocate({"right:b", "right:x", "right:y", "left:dpad_up"}, none(), false);
        std::map<std::string, std::set<unsigned long long>> actions = {{"right:b", {7}}, {"right:x", {7, 8}}, {"left:dpad_up", {9}}};
        gp::DropCopies(a, actions, none(), false);
        CHECK(!a["right:x"].empty());
        CHECK(!a["right:y"].empty());
    }
    // A control of the game that is a copy of another copy, and of nothing that keeps its own, is not dropped: nothing cascades.
    {
        auto a = gp::Allocate({"right:x", "right:y", "left:dpad_up"}, none(), false);
        std::map<std::string, std::set<unsigned long long>> actions = {{"right:x", {5}}, {"right:y", {5}}, {"left:dpad_up", {6}}};
        gp::DropCopies(a, actions, none(), false);
        CHECK(!a["right:x"].empty());
        CHECK(!a["right:y"].empty());
    }
    // A Steam Frame X that has an action of its own is not a copy: it keeps its fallback.
    {
        auto a = gp::Allocate({"right:a", "right:x"}, none(), false);
        std::map<std::string, std::set<unsigned long long>> actions = {{"right:a", {1}}, {"right:x", {2}}};
        gp::DropCopies(a, actions, none(), false);
        CHECK(a["right:x"] == T({"left:x"}));
    }
    // What a player chose is kept, even for a copy.
    {
        std::map<std::string, Targets> chosen = {{"right:x", T({"left:y"})}};
        auto a = gp::Allocate({"right:b", "right:x"}, chosen, true);
        std::map<std::string, std::set<unsigned long long>> actions = {{"right:b", {7}}, {"right:x", {7}}};
        gp::DropCopies(a, actions, chosen, true);
        CHECK(a["right:x"] == T({"left:y"}));
    }
    // A game made for a Quest and ported: the D-pad's up and down stand for Y and X.
    {
        auto a = gp::Allocate({"left:dpad_up", "left:dpad_down", "right:a", "right:b", "left:thumbstick"}, none(), false);
        CHECK(a["left:dpad_up"] == T({"left:y"}));
        CHECK(a["left:dpad_down"] == T({"left:x"}));
        CHECK(a["right:a"] == T({"right:a"}));
        CHECK(a["left:thumbstick"] == T({"left:thumbstick"}));
        CHECK(gp::SharedTargets(a).empty());
    }
    // A game that uses the D-pad's left and right: left is X and right is Y.
    {
        auto a = gp::Allocate({"left:dpad_left", "left:dpad_right"}, none(), false);
        CHECK(a["left:dpad_left"] == T({"left:x"}));
        CHECK(a["left:dpad_right"] == T({"left:y"}));
        CHECK(gp::SharedTargets(a).empty());
    }
    // All four directions: up and down take Y and X, left and right share them.
    {
        auto a = gp::Allocate({"left:dpad_up", "left:dpad_down", "left:dpad_left", "left:dpad_right"}, none(), false);
        CHECK(a["left:dpad_up"] == T({"left:y"}));
        CHECK(a["left:dpad_down"] == T({"left:x"}));
        CHECK(a["left:dpad_left"] == T({"left:x"}));
        CHECK(a["left:dpad_right"] == T({"left:y"}));
        auto shared = gp::SharedTargets(a);
        CHECK(shared.size() == 2 && shared["left:x"].size() == 2 && shared["left:y"].size() == 2);
    }
    // The four face buttons of the Frame: each gets its own button, the right-hand ones crossing to the left hand.
    {
        auto a = gp::Allocate({"right:a", "right:b", "right:x", "right:y"}, none(), false);
        CHECK(a["right:a"] == T({"right:a"}));
        CHECK(a["right:b"] == T({"right:b"}));
        CHECK(a["right:x"] == T({"left:x"}));
        CHECK(a["right:y"] == T({"left:y"}));
        CHECK(gp::SharedTargets(a).empty());
    }
    // Face buttons and D-pad together: the face buttons take X and Y first, the D-pad shares.
    {
        auto a = gp::Allocate({"right:x", "right:y", "left:dpad_up", "left:dpad_down"}, none(), false);
        CHECK(a["right:x"] == T({"left:x"}));
        CHECK(a["right:y"] == T({"left:y"}));
        CHECK(a["left:dpad_up"] == T({"left:y"}));
        CHECK(a["left:dpad_down"] == T({"left:x"}));
        CHECK(gp::SharedTargets(a).size() == 2);
    }
    // Bumpers go to the squeeze of the same hand, and share it with the grip when the game binds both.
    {
        auto a = gp::Allocate({"left:bumper", "right:bumper"}, none(), false);
        CHECK(a["left:bumper"] == T({"left:squeeze"}));
        CHECK(a["right:bumper"] == T({"right:squeeze"}));
        // The profile of the Steam Frame calls them shoulders.
        auto s = gp::Allocate({"left:shoulder", "right:shoulder"}, none(), false);
        CHECK(s["left:shoulder"] == T({"left:squeeze"}));
        CHECK(s["right:shoulder"] == T({"right:squeeze"}));
        auto b = gp::Allocate({"right:bumper", "right:squeeze"}, none(), false);
        CHECK(b["right:squeeze"] == T({"right:squeeze"}));
        CHECK(b["right:bumper"] == T({"right:squeeze"}));
        CHECK(gp::SharedTargets(b)["right:squeeze"].size() == 2);
    }
    // The right menu goes to the left menu, the left view button goes to the menu too and never to a face button; the right view and unknown controls go nowhere.
    {
        auto a = gp::Allocate({"right:menu", "left:view", "right:view", "left:steam"}, none(), false);
        CHECK(a["right:menu"] == T({"left:menu"}));
        CHECK(a["left:view"].empty());
        CHECK(a["right:view"].empty() && a["left:steam"].empty());
        // The menu button takes one thing only.
        CHECK(!gp::SharedTargets(a).count("left:menu"));
    }
    // With X and Y of the Steam Frame in use, the view button still shares the menu's control; alone, it has the menu's control to itself.
    {
        auto b = gp::Allocate({"right:menu", "left:view", "right:x", "right:y"}, none(), false);
        CHECK(b["left:view"].empty());
        CHECK(!gp::SharedTargets(b).count("left:menu"));
        auto c = gp::Allocate({"left:view"}, none(), false);
        CHECK(c["left:view"] == T({"left:menu"}));
    }
    // A control the game does not use takes nothing: only what is used competes.
    {
        auto a = gp::Allocate({"left:dpad_up"}, none(), false);
        CHECK(a.size() == 1 && a["left:dpad_up"] == T({"left:y"}));
        CHECK(gp::Allocate({}, none(), false).empty());
    }
    // The player's choices: several targets, nowhere, and a choice that frees the default for another control.
    {
        auto o = gp::ParseOverrides("left:dpad_up=left:y+left:x;right:menu=none;bad;=x;left:view=nowhere;right:x=left:x+left:x");
        CHECK(o.size() == 4);
        CHECK(o["left:dpad_up"] == T({"left:y", "left:x"}));
        CHECK(o["right:menu"].empty());
        CHECK(o["left:view"].empty());
        CHECK(o["right:x"] == T({"left:x"}));
        auto a = gp::Allocate({"left:dpad_up", "left:dpad_down", "right:menu"}, o, true);
        CHECK(a["left:dpad_up"] == T({"left:y", "left:x"}));
        CHECK(a["right:menu"].empty());
        // The choice took X and Y: the D-pad's down finds none free and shares X.
        CHECK(a["left:dpad_down"] == T({"left:x"}));
        // Without the player's switch the choices are not used.
        auto d = gp::Allocate({"left:dpad_up", "left:dpad_down", "right:menu"}, o, false);
        CHECK(d["left:dpad_up"] == T({"left:y"}) && d["right:menu"] == T({"left:menu"}));
    }
    // Gaps: a game that makes one set of actions for all profiles (Unreal): what only the Steam Frame's table has is lacking.
    {
        using Set = std::set<int>;
        auto g = gp::FindGaps<int>(Set{1, 2, 3, 4}, {Set{1, 2, 3}, Set{1, 2}});
        CHECK(!g.separate && g.shared == 3 && g.lacking == Set{4});
        // Present on any of the device's tables is enough to count as having a button.
        auto h = gp::FindGaps<int>(Set{1, 2, 3}, {Set{1}, Set{2, 3}});
        CHECK(!h.separate && h.shared == 3 && h.lacking.empty());
        // A game that makes separate actions for each profile (Unity): none in common, so nothing is lacking.
        auto u = gp::FindGaps<int>(Set{10, 11, 12}, {Set{1, 2}, Set{3, 4, 5}});
        CHECK(u.separate && u.shared == 0 && u.lacking.empty());
        // No Steam Frame table, or no device table: nothing to complete.
        CHECK(gp::FindGaps<int>(Set{}, {Set{1}}).lacking.empty());
        CHECK(gp::FindGaps<int>(Set{1, 2}, {}).lacking.empty());
    }
    // A game that binds a trigger or a squeeze itself (not its value, click or touch) gets the device's value, and a button itself its click.
    {
        std::string out;
        CHECK(gp::DeviceSubFor("trigger", "", false, out) && out == "value");
        CHECK(gp::DeviceSubFor("squeeze", "", false, out) && out == "value");
        CHECK(gp::DeviceSubFor("a", "", false, out) && out == "click");
        CHECK(gp::DeviceSubFor("menu", "", false, out) && out == "click");
        CHECK(gp::DeviceSubFor("thumbstick", "", false, out) && out == "");
        // What was translated before keeps its target.
        CHECK(gp::DeviceSubFor("trigger", "click", false, out) && out == "value");
        CHECK(gp::DeviceSubFor("trigger", "click", true, out) && out == "click");
        CHECK(gp::DeviceSubFor("trigger", "touch", false, out) && out == "touch");
        CHECK(gp::DeviceSubFor("squeeze", "value", false, out) && out == "value");
        CHECK(gp::DeviceSubFor("b", "touch", false, out) && out == "touch");
        CHECK(gp::DeviceSubFor("thumbstick", "x", false, out) && out == "x");
        // The device has no touch on a squeeze or a menu button, and no such sub-input as "bogus".
        CHECK(!gp::DeviceSubFor("squeeze", "touch", false, out));
        CHECK(!gp::DeviceSubFor("menu", "touch", false, out));
        CHECK(!gp::DeviceSubFor("trigger", "bogus", false, out));
    }
    // A stage that is only the fallback of a headset without play area: tiny or without bounds. A room is larger.
    CHECK(gp::StageLooksLikeFallback(true, 1.088944f, 1.088944f));
    CHECK(gp::StageLooksLikeFallback(false, 0.0f, 0.0f));
    CHECK(!gp::StageLooksLikeFallback(true, 2.5f, 2.0f));
    CHECK(!gp::StageLooksLikeFallback(true, 1.0f, 3.0f));
    // Silent: half a minute of questions and not one action active. Anything less says nothing.
    CHECK(gp::ActionsLookSilent(5000, 0, 30000));
    CHECK(!gp::ActionsLookSilent(5000, 1, 30000));
    CHECK(!gp::ActionsLookSilent(5000, 0, 29999));
    CHECK(!gp::ActionsLookSilent(199, 0, 120000));
    CHECK(!gp::ActionsLookSilent(0, 0, 0));
    // A table is the Steam Frame's when it binds a control only that controller has.
    CHECK(gp::IsFrameControlPath("/user/hand/left/input/dpad_up/click"));
    CHECK(gp::IsFrameControlPath("/user/hand/right/input/bumper/click"));
    CHECK(gp::IsFrameControlPath("/user/hand/left/input/shoulder/click"));
    CHECK(gp::IsFrameControlPath("/user/hand/left/input/view/click"));
    CHECK(!gp::IsFrameControlPath("/user/hand/left/input/thumbstick/x"));
    CHECK(!gp::IsFrameControlPath("/user/hand/right/input/a/click"));
    CHECK(!gp::IsFrameControlPath("/user/hand/left/input/squeeze/value"));
    // What matters on a Quest 3 or a Pico 4: the controls they have are essential, the Touch Plus extras are "plus", the rest can be left out.
    CHECK(gp::ClassifyControl("/user/hand/left/input/trigger/value") == gp::ControlTier::Essential);
    CHECK(gp::ClassifyControl("/user/hand/right/input/squeeze/click") == gp::ControlTier::Essential);
    CHECK(gp::ClassifyControl("/user/hand/left/input/thumbstick/x") == gp::ControlTier::Essential);
    CHECK(gp::ClassifyControl("/user/hand/right/input/a/touch") == gp::ControlTier::Essential);
    CHECK(gp::ClassifyControl("/user/hand/left/input/menu/click") == gp::ControlTier::Essential);
    CHECK(gp::ClassifyControl("/user/hand/left/input/thumbrest/touch") == gp::ControlTier::Essential);
    CHECK(gp::ClassifyControl("/user/hand/right/input/grip/pose") == gp::ControlTier::Essential);
    CHECK(gp::ClassifyControl("/user/hand/right/output/haptic") == gp::ControlTier::Essential);
    CHECK(gp::ClassifyControl("/user/hand/left/input/trigger/curl_meta") == gp::ControlTier::EssentialPlus);
    CHECK(gp::ClassifyControl("/user/hand/right/input/trigger/slide_fb") == gp::ControlTier::EssentialPlus);
    CHECK(gp::ClassifyControl("/user/hand/left/input/thumb_meta/proximity_meta") == gp::ControlTier::EssentialPlus);
    CHECK(gp::ClassifyControl("/user/hand/left/input/thumbrest/force") == gp::ControlTier::Dispensable);
    CHECK(gp::ClassifyControl("/user/hand/right/input/stylus_fb/force") == gp::ControlTier::Dispensable);
    CHECK(gp::ClassifyControl("/user/hand/left/input/dpad_up/click") == gp::ControlTier::Dispensable);
    CHECK(gp::ClassifyControl("/user/head/input/system/click") == gp::ControlTier::Dispensable);
    CHECK(gp::ClassifyControl("/user/hand/left/input/trigger/bogus") == gp::ControlTier::Dispensable);
    CHECK(gp::ShortControlName("/user/hand/left/input/thumbrest/force") == "left/input/thumbrest/force");
    CHECK(gp::ParseOverrides(nullptr).empty());
    CHECK(gp::ParseOverrides("").empty());
    if (failures == 0) std::printf("all checks passed\n");
    return failures == 0 ? 0 : 1;
}
