// Host test of controller_tables.h and controller_usage.h: scripts/test_xr_layer.sh. No framework; a failed check prints and the exit code is 1.
#include <cstdio>
#include <string>
#include <utility>
#include <vector>

#include "../controller_tables.h"
#include "../profile_signature.h"
#include "../controller_usage.h"

static int failures = 0;
#define CHECK(cond) do { if (!(cond)) { std::printf("FAILED line %d: %s\n", __LINE__, #cond); failures++; } } while (0)

static bool Has(const std::string& text, const std::string& part) { return text.find(part) != std::string::npos; }

static bool StartsWith(const std::string& text, const std::string& start) { return text.compare(0, start.size(), start) == 0; }

static size_t Count(const std::string& text, const std::string& start) {
    size_t n = 0, at = 0;
    while (at < text.size()) {
        const size_t end = text.find('\n', at);
        if (text.compare(at, start.size(), start) == 0) n++;
        if (end == std::string::npos) break;
        at = end + 1;
    }
    return n;
}

// [count] paths cycling over the controls of a Touch-like controller, both hands.
static std::string PathAt(int i) {
    static const char* parts[] = {"trigger/value", "squeeze/value", "thumbstick", "thumbstick/click", "trigger/touch", "grip/pose", "aim/pose"};
    return std::string("/user/hand/") + (i % 2 ? "right" : "left") + "/input/" + parts[(i / 2) % 7];
}

int main() {
    // Moss: seven tables (simple 6, Daydream 14, Vive 22, Windows 28, Touch 33, Index 42, the Steam Frame's 44), each with its own actions: 189 bindings, none cut.
    {
        gp::ControllerTables tables;
        tables.Set(1, "gameplay", "Gameplay", 0);
        const std::vector<std::pair<const char*, int>> shape = {{"/interaction_profiles/khr/simple_controller", 6}, {"/interaction_profiles/google/daydream_controller", 14},
                                                                {"/interaction_profiles/htc/vive_controller", 22}, {"/interaction_profiles/microsoft/motion_controller", 28},
                                                                {"/interaction_profiles/oculus/touch_controller", 33}, {"/interaction_profiles/valve/index_controller", 42},
                                                                {gp::kFrameProfileName, 44}};
        uint64_t action = 100;
        for (const auto& [profile, count] : shape) {
            std::vector<std::pair<uint64_t, std::string>> bindings;
            for (int i = 0; i < count; i++) {
                tables.Action(action, 1, i % 3 == 0 ? 1 : 2, "act" + std::to_string(action), "", {"/user/hand/left", "/user/hand/right"});
                bindings.push_back({action++, PathAt(i)});
            }
            gp::ControllerTables::Evidence evidence;
            if (std::string(profile) == gp::kFrameProfileName) {
                evidence.source = "deduced";
                evidence.confidence = "high";
                evidence.proof = "left/view/click";
            }
            tables.Profile(profile, evidence, bindings);
            tables.Answer(profile, std::string(profile) == gp::kFrameProfileName ? "-22" : "0");
        }
        tables.Verdict("/interaction_profiles/oculus/touch_controller", "native_used", "richest_of_family(33)");
        const std::string text = tables.Format({"/interaction_profiles/oculus/touch_controller"});
        CHECK(StartsWith(text, "v=1|profiles=7|sets=1|actions=189|bindings=189|truncated=0\n"));
        CHECK(Count(text, "b|") == 189);
        CHECK(Count(text, "act|") == 189);
        CHECK(Count(text, "prof|") == 7);
        CHECK(!Has(text, "truncated=1"));
        CHECK(Has(text, "|/interaction_profiles/valve/frame_controller_valve|name_src=deduced|conf=high|proof=left/view/click|"));
        CHECK(Has(text, "|n=44|answer=-22|"));
        CHECK(Has(text, "|n=33|answer=0|verdict=native_used|why=richest_of_family(33)\n"));
        CHECK(Has(text, "set|s1|gameplay|prio=0|label=Gameplay\n"));
        CHECK(Has(text, "act|a1|s1|bool|sub=left,right|act100|label=\n"));
        CHECK(Has(text, "|left/trigger/value|bool@value(runtime threshold)\n"));
        CHECK(Has(text, "|right/squeeze/value|float@value\n"));
        CHECK(text.size() < gp::ControllerTables::kMaxBytes);
        // The table in use comes first among the bindings.
        CHECK(text.find("b|p5|") < text.find("b|p1|"));
    }
    // 3500 bindings over three tables: each keeps an equal share of the 3000 (the larger one is cut, not a smaller foreign one), and the line says what was cut, exactly.
    {
        gp::ControllerTables tables;
        for (uint64_t a = 1; a <= 50; a++) tables.Action(a, 0, 2, "a" + std::to_string(a), "", {});
        auto table = [&](const char* name, int count) {
            std::vector<std::pair<uint64_t, std::string>> bindings;
            for (int i = 0; i < count; i++) bindings.push_back({(uint64_t)(1 + i % 50), PathAt(i)});
            tables.Profile(name, {}, bindings);
        };
        table("/interaction_profiles/test/a", 1000);
        table("/interaction_profiles/test/b", 1500);
        table("/interaction_profiles/test/c", 1000);
        const std::string text = tables.Format({"/interaction_profiles/test/b"});
        CHECK(StartsWith(text, "v=1|profiles=3|sets=0|actions=50|bindings=3500|truncated=1\ntrun"));
        CHECK(Has(text, "\ntruncated=1|what=bindings|kept=3000|total=3500|cut=p2:500\n"));
        CHECK(Count(text, "b|") == 3000);
        CHECK(Count(text, "b|p2|") == 1000 && Count(text, "b|p1|") == 1000 && Count(text, "b|p3|") == 1000);
        CHECK(text.size() < gp::ControllerTables::kMaxBytes);
    }
    // Red Matter 2: one action bound to A and to Y of the right hand, another to B and X: the aliases are told, each with its mode.
    {
        gp::ControllerTables tables;
        tables.Action(7, 0, 1, "rightbuttona", "", {});
        tables.Action(8, 0, 1, "rightbuttonb", "", {});
        tables.Profile(gp::kFrameProfileName, {}, {{7, "/user/hand/right/input/a/click"}, {7, "/user/hand/right/input/y/click"},
                                                    {8, "/user/hand/right/input/b/click"}, {8, "/user/hand/right/input/x/click"}});
        tables.Device(7, "/user/hand/right/input/a/click", "right:a", "/interaction_profiles/bytedance/pico4_controller");
        tables.Device(7, "/user/hand/left/input/y/click", "right:y", "/interaction_profiles/bytedance/pico4_controller");
        tables.Device(8, "/user/hand/left/input/x/click", "right:x", "/interaction_profiles/bytedance/pico4_controller");
        tables.Target("/interaction_profiles/bytedance/pico4_controller", "0");
        tables.Active("left", "/interaction_profiles/bytedance/pico4_controller", "/interaction_profiles/valve/frame_controller_valve");
        const std::string text = tables.Format();
        CHECK(Has(text, "b|p1|a1|right/a/click|bool@click\n"));
        CHECK(Has(text, "b|p1|a1|right/y/click|bool@click\n"));
        CHECK(Has(text, "b|p1|a2|right/b/click|bool@click\n"));
        CHECK(Has(text, "b|p1|a2|right/x/click|bool@click\n"));
        CHECK(Has(text, "dev|a1|left/y/click|from=right:y|to=/interaction_profiles/bytedance/pico4_controller\n"));
        CHECK(Has(text, "dev|a2|left/x/click|from=right:x|to="));
        CHECK(Has(text, "target|/interaction_profiles/bytedance/pico4_controller|result=0\n"));
        CHECK(Has(text, "active|left|runtime=/interaction_profiles/bytedance/pico4_controller|told=/interaction_profiles/valve/frame_controller_valve\n"));
    }
    // A table given again replaces the one before; separators in the game's words do not break a line; unknown actions are "?".
    {
        gp::ControllerTables tables;
        tables.Action(1, 0, 3, "move|stick;now", "Move\nnow", {});
        tables.Profile("/p", {}, {{1, "/user/hand/left/input/thumbstick"}, {2, "/user/hand/left/input/trigger"}});
        tables.Profile("/p", {}, {{1, "/user/hand/left/input/thumbstick"}});
        tables.Refused("/p", "/user/hand/left/input/thumbrest/force");
        const std::string text = tables.Format();
        CHECK(Has(text, "|bindings=1|"));
        CHECK(Has(text, "act|a1|-|vec2|sub=-|move_stick_now|label=Move_now\n"));
        CHECK(Has(text, "b|p1|a1|left/thumbstick|vec2@thumbstick\n"));
        CHECK(Has(text, "refused|/p|left/thumbrest/force\n"));
        tables.Profile("/q", {}, {{99, "/user/hand/left/input/trigger"}});
        CHECK(Has(tables.Format(), "b|p2|?|left/trigger|?@trigger\n"));
    }
    // Usage: what was used is what moved away from rest; presses count each press once; poses; sources; the controllers over time.
    {
        gp::ControllerUsage usage;
        int64_t t = 1000;
        for (int i = 0; i < 3; i++) usage.Note(1, 'b', true, 0, 0, t);
        usage.Note(1, 'b', true, 1, 0, t + 2000);
        usage.Note(1, 'b', true, 1, 0, t + 2100);
        usage.Note(1, 'b', true, 0, 0, t + 2200);
        usage.Note(1, 'b', true, 1, 0, t + 2300);
        usage.Note(2, 'f', true, 0.05f, 0, t);   // under rest: not used
        usage.Note(3, 'v', true, 0.15f, 0.1f, t); // a stick's drift: not used
        usage.Note(3, 'v', true, 0.1f, 0.9f, t + 5000);
        for (int i = 0; i < 4; i++) usage.Note(4, 'b', false, 0, 0, t);
        usage.Space(500, 9, "left");
        usage.NotePose(9, "left", true, t);
        usage.Located(500, false, true, t + 100);
        usage.Located(500, true, true, t + 6000);
        usage.Located(501, true, true, t);  // not a pose action's space
        usage.Haptic(10);
        usage.Haptic(10);
        usage.Sources(1, {"left/menu/click"}, 1);
        usage.Sources(4, {}, 0);
        usage.ActiveProfile("", "", t);
        usage.ActiveProfile("/interaction_profiles/bytedance/pico4_controller", "/interaction_profiles/bytedance/pico4_controller", t + 6000);
        usage.ActiveProfile("/interaction_profiles/bytedance/pico4_controller", "/interaction_profiles/bytedance/pico4_controller", t + 7000);  // no change
        const std::string text = usage.Format([](uint64_t a) { return "a" + std::to_string(a) + "|n" + std::to_string(a); });
        CHECK(StartsWith(text, "v=1|session_s=7|actions_read=4|shown=4|truncated=0\nuse"));
        CHECK(Has(text, "use|a1|n1|kind=b|reads=7|active=7|nonzero=3|presses=2|max_x=1.00|max_y=-|t1=+2\n"));
        CHECK(Has(text, "use|a2|n2|kind=f|reads=1|active=1|nonzero=0|presses=0|max_x=0.05|max_y=-|t1=-\n"));
        CHECK(Has(text, "use|a3|n3|kind=v|reads=2|active=2|nonzero=1|presses=1|max_x=0.15|max_y=0.90|t1=+5\n"));
        CHECK(Has(text, "use|a4|n4|kind=b|reads=4|active=0|nonzero=0|presses=0|max_x=0.00|max_y=-|t1=-\n"));
        CHECK(Has(text, "pose|a9|n9|hand=left|state_reads=1|state_active=1|located=2|pos_valid=1|ori_valid=2|t1=+6\n"));
        CHECK(Has(text, "hap|a10|n10|calls=2\n"));
        CHECK(Has(text, "src|a1|n1|n=1|left/menu/click\n"));
        CHECK(Has(text, "src|a4|n4|n=0|-\n"));
        CHECK(Count(text, "profile|") == 2);
        CHECK(Has(text, "profile|t=+6|left=/interaction_profiles/bytedance/pico4_controller|right=/interaction_profiles/bytedance/pico4_controller\n"));
        usage.ForgetSpace(500);
        usage.Located(500, true, true, t + 7000);
        CHECK(Has(usage.Format([](uint64_t a) { return "a" + std::to_string(a) + "|n" + std::to_string(a); }), "|located=2|"));
    }
    // More actions read than kept: they are counted, and the line says so.
    {
        gp::ControllerUsage usage;
        for (uint64_t a = 1; a <= gp::ControllerUsage::kMaxActions + 5; a++) usage.Note(a, 'b', true, 0, 0, 0);
        const std::string text = usage.Format([](uint64_t a) { return "a" + std::to_string(a) + "|x"; });
        CHECK(Has(text, "|actions_read=405|shown=400|truncated=1\ntruncated=1|what=actions_read|kept=400|total=405\n"));
    }
    if (failures == 0) std::printf("controller_tables_test: all checks passed\n");
    return failures == 0 ? 0 : 1;
}
