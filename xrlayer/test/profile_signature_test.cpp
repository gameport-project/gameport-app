// Host test of profile_signature.h: scripts/test_xr_layer.sh. No framework; a failed check prints and the exit code is 1.
#include <cstdio>
#include <string>
#include <vector>

#include "../profile_signature.h"

static int failures = 0;
#define CHECK(cond) do { if (!(cond)) { std::printf("FAILED line %d: %s\n", __LINE__, #cond); failures++; } } while (0)

static std::vector<std::string> Hand(const char* hand, const std::vector<const char*>& parts) {
    std::vector<std::string> out;
    for (const char* p : parts) out.push_back(std::string("/user/hand/") + hand + (std::string(p).compare(0, 7, "output/") == 0 ? "/" : "/input/") + p);
    return out;
}

static std::vector<std::string> Join(std::vector<std::string> a, const std::vector<std::string>& b) {
    a.insert(a.end(), b.begin(), b.end());
    return a;
}

static bool Contains(const std::vector<std::string>& list, const std::string& item) {
    for (const std::string& s : list) if (s == item) return true;
    return false;
}

int main() {
    // The catalog: the registry's profiles and the Steam Frame's, with what the devices really have.
    {
        const gp::CatalogProfile* pico4 = gp::FindCatalogProfile("/interaction_profiles/bytedance/pico4_controller");
        const gp::CatalogProfile* neo3 = gp::FindCatalogProfile("/interaction_profiles/bytedance/pico_neo3_controller");
        const gp::CatalogProfile* touch = gp::FindCatalogProfile("/interaction_profiles/oculus/touch_controller");
        CHECK(pico4 && neo3 && touch && gp::FindCatalogProfile(gp::kFrameProfileName));
        CHECK(gp::Catalog().size() >= 30);
        if (pico4 && neo3 && touch) {
            CHECK(pico4->paths.count("/user/hand/left/input/x/click"));
            CHECK(!pico4->paths.count("/user/hand/left/input/thumbrest/touch"));  // a Pico has no thumb rest
            CHECK(!pico4->paths.count("/user/hand/right/input/menu/click"));
            CHECK(neo3->paths.count("/user/hand/right/input/menu/click"));        // the Neo 3 has a menu button on both hands
            CHECK(touch->paths.count("/user/hand/left/input/thumbrest/touch"));
            CHECK(pico4->system.count("/user/hand/right/input/system/click"));
            CHECK(gp::ProfileHasPath(*touch, "/user/hand/left/input/trigger"));      // named without its part: its main value
            CHECK(gp::ProfileHasPath(*touch, "/user/hand/left/input/thumbstick/dpad_up"));  // a D-pad made of the stick
            CHECK(!gp::ProfileHasPath(*touch, "/user/hand/left/input/trackpad"));
        }
    }

    // Red Matter 1: the 28 paths of its table that the runtime gives back without a name.
    const std::vector<std::string> redMatter1 = Join(
        Hand("left", {"trigger", "squeeze", "view/click", "thumbstick/click", "thumbstick/touch", "trigger/touch", "trigger/value", "thumbstick/x", "thumbstick/y",
                      "squeeze/value", "grip/pose", "aim/pose", "output/haptic"}),
        Hand("right", {"trigger", "squeeze", "menu/click", "thumbstick/click", "thumbstick/touch", "trigger/touch", "a/touch", "b/touch", "trigger/value", "thumbstick/x",
                       "thumbstick/y", "squeeze/value", "grip/pose", "aim/pose", "output/haptic"}));
    {
        CHECK(redMatter1.size() == 28);
        const gp::ProfileGuess guess = gp::IdentifyProfile(redMatter1);
        CHECK(guess.profile == gp::kFrameProfileName);
        CHECK(guess.confidence == gp::Confidence::High);
        CHECK(guess.proof.size() == 1 && guess.proof[0] == "/user/hand/left/input/view/click");
        CHECK(guess.counter.empty() && guess.unexplained.empty() && guess.alternatives.empty());
    }
    // Red Matter 2: 33 paths, X and Y of the right hand among them.
    {
        const std::vector<std::string> paths = Join(
            Hand("left", {"view/click", "squeeze", "squeeze/value", "thumbstick/touch", "trigger/touch", "thumbstick/click", "thumbstick/x", "thumbstick/y", "trigger",
                          "trigger/value", "aim/pose", "grip/pose", "output/haptic"}),
            Hand("right", {"menu/click", "a/click", "y/click", "b/click", "x/click", "squeeze", "squeeze/value", "a/touch", "b/touch", "x/touch", "thumbstick/touch",
                           "trigger/touch", "thumbstick/click", "thumbstick/x", "thumbstick/y", "trigger", "trigger/value", "aim/pose", "grip/pose", "output/haptic"}));
        CHECK(paths.size() == 33);
        const gp::ProfileGuess guess = gp::IdentifyProfile(paths);
        CHECK(guess.profile == gp::kFrameProfileName);
        CHECK(guess.confidence == gp::Confidence::High);
        CHECK(guess.proof.size() == 4);
    }
    // A gamepad's D-pad, view button and shoulders are not the Steam Frame's: the old test by words took them for it.
    {
        const std::vector<std::string> paths = {"/user/gamepad/input/dpad_up/click", "/user/gamepad/input/view/click", "/user/gamepad/input/shoulder_left/click",
                                                "/user/gamepad/input/a/click", "/user/gamepad/input/thumbstick_left"};
        const gp::ProfileGuess guess = gp::IdentifyProfile(paths);
        CHECK(guess.profile != gp::kFrameProfileName);
        CHECK(guess.profile == "/interaction_profiles/microsoft/xbox_controller");
        CHECK(guess.proof.empty() || !Contains(guess.alternatives, gp::kFrameProfileName));
    }
    // A Magic Leap 2 controller has a shoulder button too: its table is not named the Frame's.
    {
        const std::vector<std::string> paths = Join(Hand("left", {"shoulder/click", "trigger/value", "menu/click", "trackpad/x", "trackpad/y"}),
                                                    Hand("right", {"shoulder/click", "trigger/value"}));
        const gp::ProfileGuess guess = gp::IdentifyProfile(paths);
        CHECK(guess.profile != gp::kFrameProfileName);
        CHECK(guess.confidence == gp::Confidence::Ambiguous || guess.profile == "/interaction_profiles/ml/ml2_controller");
        CHECK(guess.profile.empty() ? Contains(guess.alternatives, "/interaction_profiles/ml/ml2_controller") : true);
    }
    // A table shaped like a Touch controller's fits the Quest's, the Pico's and others alike: no name.
    {
        const std::vector<std::string> paths = Join(Hand("left", {"x/click", "y/click", "menu/click", "trigger/value", "squeeze/value", "thumbstick", "grip/pose"}),
                                                    Hand("right", {"a/click", "b/click", "trigger/value", "squeeze/value", "thumbstick", "grip/pose"}));
        const gp::ProfileGuess guess = gp::IdentifyProfile(paths);
        CHECK(guess.confidence == gp::Confidence::Ambiguous);
        CHECK(guess.profile.empty());
        CHECK(Contains(guess.alternatives, "/interaction_profiles/oculus/touch_controller"));
        CHECK(Contains(guess.alternatives, "/interaction_profiles/bytedance/pico4_controller"));
        CHECK(!Contains(guess.alternatives, gp::kFrameProfileName));  // X and Y on the left: not the Frame's
    }
    // Nothing to tell from.
    {
        const gp::ProfileGuess guess = gp::IdentifyProfile({});
        CHECK(guess.confidence == gp::Confidence::Unknown && guess.profile.empty());
        const gp::ProfileGuess unreadable = gp::IdentifyProfile({"", ""});
        CHECK(unreadable.confidence == gp::Confidence::Unknown);
        const gp::ProfileGuess none = gp::IdentifyProfile({"/user/hand/left/input/warp_drive/click"});
        CHECK(none.confidence == gp::Confidence::Unknown && none.profile.empty());
    }
    // A Frame's marker with a control the Frame does not have: still the Frame's, at medium confidence, with what speaks against it.
    {
        const std::vector<std::string> paths = Join(Hand("left", {"dpad_up/click", "x/click", "trigger/value"}), Hand("right", {"a/click"}));
        const gp::ProfileGuess guess = gp::IdentifyProfile(paths);
        CHECK(guess.profile == gp::kFrameProfileName);
        CHECK(guess.confidence == gp::Confidence::Medium);
        CHECK(guess.counter.size() == 1 && guess.unexplained.size() == 1);
    }
    if (failures == 0) std::printf("profile_signature_test: all checks passed\n");
    return failures == 0 ? 0 : 1;
}
