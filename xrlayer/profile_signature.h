// Which controllers a table of the game is for, when the runtime does not give its profile's name back. Pure logic, no OpenXR, so it is tested on the host
// (scripts/test_xr_layer.sh, test/profile_signature_test.cpp).
//
// The controls of every profile the OpenXR registry defines come from profile_catalog.inc (written by scripts/gen_profile_catalog.py from xr.xml). The Steam Frame's
// profile is not in the registry: its controls below come from Valve's documentation of the Steam Frame and from the paths real games bind (Red Matter 1 and 2), and
// the parts of a path after the control (click, touch, value) are not all confirmed.
//
// A table is told to be the Steam Frame's by the controls only the Frame has, on a hand (a marker): the D-pad, the view button, the bumper (or shoulder), and X or Y on
// the right hand. The confidence says how sure that is:
//   high       the Frame explains every path of the table, a marker is there, nothing speaks against it and no profile of the registry explains the table too;
//   medium     a marker is there, but a path is one the Frame is not known to have, or one that speaks against it (X or Y on the left, a trackpad, a thumbrest);
//   ambiguous  several profiles explain every path (the table of a Touch controller fits the Pico's and the Quest's alike): no name is given;
//   unknown    no profile explains the table, or it has no path.
// A table that is not the Frame's is named only when one profile alone explains it (medium, or high with two paths no other profile has).
#pragma once

#include <algorithm>
#include <set>
#include <string>
#include <vector>

namespace gp {

constexpr const char* kFrameProfileName = "/interaction_profiles/valve/frame_controller_valve";

struct CatalogProfile {
    std::string name;
    std::set<std::string> paths;   // every control, the system's own included
    std::set<std::string> system;  // the controls the system keeps for itself
};

inline std::set<std::string> SplitPaths(const char* text, std::set<std::string>* system) {
    std::set<std::string> out;
    std::string word;
    for (const char* p = text;; p++) {
        if (*p == ' ' || *p == 0) {
            if (!word.empty()) {
                if (word[0] == '!') {
                    word = word.substr(1);
                    if (system) system->insert(word);
                }
                out.insert(word);
            }
            word.clear();
            if (*p == 0) break;
        } else {
            word += *p;
        }
    }
    return out;
}

// The Steam Frame's controls (see the top of this file).
inline CatalogProfile FrameCatalog() {
    CatalogProfile frame;
    frame.name = kFrameProfileName;
    for (const char* hand : {"left", "right"}) {
        const std::string h = std::string("/user/hand/") + hand;
        for (const char* p : {"trigger/value", "trigger/click", "trigger/touch", "squeeze/value", "squeeze/click", "squeeze/force", "thumbstick", "thumbstick/x",
                              "thumbstick/y", "thumbstick/click", "thumbstick/touch", "bumper/click", "shoulder/click", "grip/pose", "aim/pose"})
            frame.paths.insert(h + "/input/" + p);
        frame.paths.insert(h + "/output/haptic");
        frame.paths.insert(h + "/input/system/click");
        frame.system.insert(h + "/input/system/click");
    }
    for (const char* p : {"dpad_up/click", "dpad_down/click", "dpad_left/click", "dpad_right/click", "view/click"}) frame.paths.insert(std::string("/user/hand/left/input/") + p);
    for (const char* p : {"a/click", "a/touch", "b/click", "b/touch", "x/click", "x/touch", "y/click", "y/touch", "menu/click"})
        frame.paths.insert(std::string("/user/hand/right/input/") + p);
    return frame;
}

// The registry's profiles (sorted by name) and, last, the Steam Frame's. Made once.
inline const std::vector<CatalogProfile>& Catalog() {
    static const std::vector<CatalogProfile> catalog = [] {
        struct Raw { const char* name; const char* paths; };
        static const Raw raw[] = {
#include "profile_catalog.inc"
        };
        std::vector<CatalogProfile> out;
        for (const Raw& r : raw) {
            CatalogProfile profile;
            profile.name = r.name;
            profile.paths = SplitPaths(r.paths, &profile.system);
            out.push_back(profile);
        }
        out.push_back(FrameCatalog());
        return out;
    }();
    return catalog;
}

inline const CatalogProfile* FindCatalogProfile(const std::string& name) {
    for (const CatalogProfile& profile : Catalog()) if (profile.name == name) return &profile;
    return nullptr;
}

// Whether [profile] has [path]: the path itself; a control named without its part ("/input/trigger", which a runtime reads as its main value) when the profile has a
// part of it; a D-pad made of a stick or a trackpad (XR_EXT_dpad_binding) when the profile has the stick or the trackpad; the palm's pose (XR_EXT_palm_pose) on any hand.
inline bool ProfileHasPath(const CatalogProfile& profile, const std::string& path) {
    if (path.empty()) return false;
    if (profile.paths.count(path)) return true;
    auto parent = profile.paths.lower_bound(path + "/");
    if (parent != profile.paths.end() && parent->compare(0, path.size() + 1, path + "/") == 0) return true;
    const size_t slash = path.rfind('/');
    if (slash != std::string::npos) {
        const std::string last = path.substr(slash + 1), base = path.substr(0, slash);
        if (last.compare(0, 5, "dpad_") == 0 && (base.size() > 11 && (base.compare(base.size() - 11, 11, "/thumbstick") == 0 || base.compare(base.size() - 9, 9, "/trackpad") == 0)))
            return ProfileHasPath(profile, base);
    }
    if (path.find("/input/palm_ext/pose") != std::string::npos && path.compare(0, 11, "/user/hand/") == 0) return true;
    return false;
}

// "/user/hand/left/input/dpad_up/click" -> hand "left", control "dpad_up"; false for a path that is not an input of a hand.
inline bool HandControl(const std::string& path, std::string& hand, std::string& control) {
    for (const char* h : {"left", "right"}) {
        const std::string prefix = std::string("/user/hand/") + h + "/input/";
        if (path.compare(0, prefix.size(), prefix) != 0) continue;
        hand = h;
        const std::string rest = path.substr(prefix.size());
        control = rest.substr(0, rest.find('/'));
        return true;
    }
    return false;
}

// A control only the Steam Frame's controllers have, on a hand.
inline bool IsFrameMarker(const std::string& path) {
    std::string hand, control;
    if (!HandControl(path, hand, control)) return false;
    if (control == "dpad_up" || control == "dpad_down" || control == "dpad_left" || control == "dpad_right" || control == "view" || control == "bumper" || control == "shoulder") return true;
    return hand == "right" && (control == "x" || control == "y");
}

// A control that speaks against the Steam Frame: X or Y on the left hand, a trackpad, a thumbrest, the select of the simple controller, a gamepad.
inline bool IsFrameCounterMarker(const std::string& path) {
    if (path.compare(0, 13, "/user/gamepad") == 0) return true;
    std::string hand, control;
    if (!HandControl(path, hand, control)) return false;
    if (control == "trackpad" || control == "thumbrest" || control == "select") return true;
    return hand == "left" && (control == "x" || control == "y");
}

enum class Confidence { Unknown, Ambiguous, Medium, High };

inline const char* ConfidenceName(Confidence confidence) {
    switch (confidence) {
        case Confidence::High: return "high";
        case Confidence::Medium: return "medium";
        case Confidence::Ambiguous: return "ambiguous";
        default: return "unknown";
    }
}

struct ProfileGuess {
    std::string profile;                    // the profile the table is taken for; empty when ambiguous or unknown
    Confidence confidence = Confidence::Unknown;
    std::vector<std::string> proof;         // the paths that tell (the Frame's markers, or the paths no other profile has)
    std::vector<std::string> counter;       // paths that speak against the Frame
    std::vector<std::string> unexplained;   // paths the profile taken is not known to have
    std::vector<std::string> alternatives;  // the profiles that explain the table as well (ambiguous), at most 16
};

// What [paths] (the paths a table binds, as the runtime or the game wrote them) say of the profile the table is for.
inline ProfileGuess IdentifyProfile(const std::vector<std::string>& given) {
    ProfileGuess guess;
    std::vector<std::string> paths;
    for (const std::string& path : given) if (!path.empty() && std::find(paths.begin(), paths.end(), path) == paths.end()) paths.push_back(path);
    if (paths.empty()) return guess;
    const std::vector<CatalogProfile>& catalog = Catalog();
    std::vector<const CatalogProfile*> fits;  // the profiles that explain every path, the Frame's included
    for (const CatalogProfile& profile : catalog) {
        bool all = true;
        for (const std::string& path : paths) if (!ProfileHasPath(profile, path)) { all = false; break; }
        if (all) fits.push_back(&profile);
    }
    std::vector<std::string> markers;
    for (const std::string& path : paths) {
        if (IsFrameMarker(path)) markers.push_back(path);
        if (IsFrameCounterMarker(path)) guess.counter.push_back(path);
    }
    auto addAlternatives = [&](const std::vector<const CatalogProfile*>& list) {
        for (const CatalogProfile* p : list) if (guess.alternatives.size() < 16) guess.alternatives.push_back(p->name);
    };
    if (!markers.empty()) {
        // Another profile that explains the whole table explains the markers too (the bumpers of a Vive Cosmos, of a Magic Leap 2): no name then.
        std::vector<const CatalogProfile*> others;
        for (const CatalogProfile* p : fits) if (p->name != kFrameProfileName) others.push_back(p);
        if (!others.empty()) {
            guess.confidence = Confidence::Ambiguous;
            guess.proof = markers;
            guess.alternatives.push_back(kFrameProfileName);
            addAlternatives(others);
            return guess;
        }
        const CatalogProfile& frame = catalog.back();
        for (const std::string& path : paths) if (!ProfileHasPath(frame, path)) guess.unexplained.push_back(path);
        guess.profile = kFrameProfileName;
        guess.proof = markers;
        guess.confidence = guess.unexplained.empty() && guess.counter.empty() ? Confidence::High : Confidence::Medium;
        return guess;
    }
    if (fits.empty()) return guess;
    if (fits.size() > 1) {
        guess.confidence = Confidence::Ambiguous;
        addAlternatives(fits);
        return guess;
    }
    // One profile alone explains the table: the paths no other profile of the catalog has are the proof.
    const CatalogProfile* only = fits.front();
    for (const std::string& path : paths) {
        bool elsewhere = false;
        for (const CatalogProfile& profile : catalog) if (&profile != only && ProfileHasPath(profile, path)) { elsewhere = true; break; }
        if (!elsewhere) guess.proof.push_back(path);
    }
    guess.profile = only->name;
    guess.confidence = guess.proof.size() >= 2 ? Confidence::High : Confidence::Medium;
    return guess;
}

}  // namespace gp
