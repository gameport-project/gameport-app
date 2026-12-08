// Every controller table the game gave, whole, for the report (controller-tables.txt): which controllers (interaction profiles) the game offers, with each path it binds,
// the type of each action, the way each control is read, its action set, and what the runtime and the layer did with each table. Pure logic, no OpenXR, so it is tested
// on the host (scripts/test_xr_layer.sh, test/controller_tables_test.cpp). The layer feeds it and writes Format() to xr_controller_tables.txt; the hook hands that file to
// GamePort, which puts it in the report.
//
// Format, one fact per line, fields joined by '|' (no field holds '|', ';' or a line break):
//   v=1|profiles=<n>|sets=<n>|actions=<n>|bindings=<n>|truncated=<0|1>
//   truncated=1|what=<bindings|actions|sets|profiles>|kept=<n>|total=<n>[|cut=<profile id>:<bindings left out>,...]   one line per thing cut, only when cut
//   set|<set id>|<name>|prio=<n>|label=<label>
//   act|<action id>|<set id>|<bool|float|vec2|pose|haptic|?>|sub=<hands or ->|<name>|label=<label>
//   prof|<profile id>|<profile>|name_src=<runtime|layer|witness|deduced|none>|conf=<...>|proof=<paths>|counter=<paths>|unexplained=<paths>|alt=<profiles>|witness=<text>
//        |n=<bindings>|answer=<runtime answer, or kept|kept_back>|verdict=<...>|why=<...>
//   target|<profile of the device>|result=<runtime answer>       the device's profiles the translated table was given on
//   active|<hand>|runtime=<profile>|told=<what the game was told>
//   b|<profile id>|<action id>|<path>|<mode>                       mode: the action's type and what the path gives ("bool@click", "bool@value": a value the runtime reads
//                                                                   as on or off at its own threshold, "float@value", "vec2@thumbstick", "pose", "haptic")
//   thr|<profile id>|<action id>|<path>|<thresholds the game gave>
//   refused|<profile>|<path>                                        a binding the runtime refused, the others of its table given
//   dev|<action id>|<path on the device>|from=<control of the game>|to=<profile of the device>
// Paths are written without "/user/hand/" and "/input/" ("left/x/click"). Every table the game gave is listed, whatever controllers it is for. Bindings are written with
// the profiles named first (the table in use, then the device's own), then the others by size; when there are more than kMaxBindings, each table keeps an equal share
// (what a smaller table leaves goes to the larger ones), and the line "truncated" says which profile lost how many.
#pragma once

#include <algorithm>
#include <cstdint>
#include <cstdlib>
#include <map>
#include <mutex>
#include <set>
#include <string>
#include <utility>
#include <vector>

namespace gp {

// A text that goes in a field: no separator of the format, no control character, a sane length.
inline std::string ReportField(const std::string& text, size_t max) {
    std::string out;
    for (unsigned char c : text) {
        if (out.size() >= max) break;
        out += (c == '|' || c == ';' || c == '\n' || c == '\r' || c < 0x20 || c == 0x7f) ? '_' : (char)c;
    }
    return out;
}

// "/user/hand/left/input/x/click" -> "left/x/click"; other paths keep their start ("/user/eyes_ext/gaze_ext/pose").
inline std::string ReportPath(const std::string& path) {
    std::string out = path;
    const std::string prefix = "/user/hand/";
    if (out.compare(0, prefix.size(), prefix) == 0) out = out.substr(prefix.size());
    const size_t input = out.find("/input/");
    if (input != std::string::npos) out = out.substr(0, input) + "/" + out.substr(input + 7);
    return ReportField(out, 120);
}

// OpenXR's action types: 1 boolean, 2 float, 3 two axes, 4 pose, 100 vibration.
inline const char* ActionTypeName(int type) {
    switch (type) {
        case 1: return "bool";
        case 2: return "float";
        case 3: return "vec2";
        case 4: return "pose";
        case 100: return "haptic";
        default: return "?";
    }
}

// How a control is read: the action's type with what the path gives. A control named without its part ("/input/trigger") is read through its main value.
inline std::string BindingMode(int type, const std::string& path) {
    const char* name = ActionTypeName(type);
    if (type == 4) return "pose";
    if (type == 100) return "haptic";
    std::string last = path.substr(path.rfind('/') + 1);
    if (last.empty()) last = "?";
    std::string mode = std::string(name) + "@" + last;
    if (type == 1 && (last == "value" || last == "trigger" || last == "squeeze" || last == "force")) mode += "(runtime threshold)";
    return mode;
}

class ControllerTables {
public:
    static constexpr size_t kMaxSets = 64;
    static constexpr size_t kMaxActions = 1000;
    static constexpr size_t kMaxProfiles = 32;
    static constexpr size_t kMaxBindings = 3000;
    static constexpr size_t kMaxBytes = 256 * 1024;
    static constexpr size_t kMaxDevice = 1500;
    static constexpr size_t kMaxRefused = 200;
    static constexpr size_t kMaxThresholds = 200;

    // How the name of a table's profile was found, and what tells it.
    struct Evidence {
        std::string source = "runtime";  // runtime, layer (the game's own text, kept by the layer), witness, deduced, none
        std::string confidence;
        std::string proof, counter, unexplained, alternatives, witness;
    };

    void Set(uint64_t handle, const std::string& name, const std::string& label, int64_t priority) {
        std::lock_guard<std::mutex> lock(mutex_);
        auto found = sets_.find(handle);
        if (found == sets_.end()) {
            if (sets_.size() >= kMaxSets) { setsOver_++; return; }
            found = sets_.emplace(handle, SetInfo{}).first;
            found->second.id = "s" + std::to_string(++setCounter_);
        }
        found->second.name = ReportField(name, 64);
        found->second.label = ReportField(label, 64);
        found->second.priority = priority;
    }

    void Action(uint64_t handle, uint64_t set, int type, const std::string& name, const std::string& label, const std::vector<std::string>& subactions) {
        std::lock_guard<std::mutex> lock(mutex_);
        auto found = actions_.find(handle);
        if (found == actions_.end()) {
            if (actions_.size() >= kMaxActions) { actionsOver_++; return; }
            found = actions_.emplace(handle, ActionInfo{}).first;
            found->second.id = "a" + std::to_string(++actionCounter_);
            actionOrder_.push_back(handle);
        }
        ActionInfo& a = found->second;
        a.set = set;
        a.type = type;
        a.name = ReportField(name, 64);
        a.label = ReportField(label, 64);
        a.subs.clear();
        for (const std::string& sub : subactions) if (a.subs.size() < 8) a.subs.push_back(ReportPath(sub));
    }

    // A table the game gave for [key] (its profile, or the name the layer gave it): what was kept for the same key goes.
    void Profile(const std::string& key, const Evidence& evidence, const std::vector<std::pair<uint64_t, std::string>>& bindings) {
        std::lock_guard<std::mutex> lock(mutex_);
        ProfileInfo* p = ProfileFor(key);
        if (!p) return;
        p->evidence.source = ReportField(evidence.source, 16);
        p->evidence.confidence = ReportField(evidence.confidence, 16);
        p->evidence.proof = ReportField(evidence.proof, 300);
        p->evidence.counter = ReportField(evidence.counter, 300);
        p->evidence.unexplained = ReportField(evidence.unexplained, 300);
        p->evidence.alternatives = ReportField(evidence.alternatives, 600);
        p->evidence.witness = ReportField(evidence.witness, 150);
        // A table is kept whole up to a bound far above what games give: what goes past it is only counted, and said as cut.
        p->bindings.assign(bindings.begin(), bindings.begin() + std::min(bindings.size(), kMaxBindings));
        p->beyond = bindings.size() - p->bindings.size();
        p->thresholds.clear();
    }

    void Threshold(const std::string& key, uint64_t action, const std::string& path, const std::string& text) {
        std::lock_guard<std::mutex> lock(mutex_);
        ProfileInfo* p = Existing(key);
        if (p && p->thresholds.size() < kMaxThresholds) p->thresholds.push_back({action, path, ReportField(text, 120)});
    }

    void Answer(const std::string& key, const std::string& answer) {
        std::lock_guard<std::mutex> lock(mutex_);
        if (ProfileInfo* p = Existing(key)) p->answer = ReportField(answer, 32);
    }

    void Verdict(const std::string& key, const std::string& verdict, const std::string& why) {
        std::lock_guard<std::mutex> lock(mutex_);
        if (ProfileInfo* p = Existing(key)) {
            p->verdict = ReportField(verdict, 40);
            p->why = ReportField(why, 300);
        }
    }

    void Refused(const std::string& profile, const std::string& path) {
        std::lock_guard<std::mutex> lock(mutex_);
        if (refused_.size() < kMaxRefused) refused_.push_back({ReportField(profile, 150), ReportPath(path)});
    }

    // The device's side is rebuilt each time a table is translated: what was kept for it goes.
    void ClearDevice() {
        std::lock_guard<std::mutex> lock(mutex_);
        device_.clear();
        targets_.clear();
    }

    void Device(uint64_t action, const std::string& path, const std::string& from, const std::string& to) {
        std::lock_guard<std::mutex> lock(mutex_);
        if (device_.size() < kMaxDevice) device_.push_back({action, ReportPath(path), ReportField(from, 40), ReportField(to, 150)});
    }

    void Target(const std::string& profile, const std::string& result) {
        std::lock_guard<std::mutex> lock(mutex_);
        for (auto& t : targets_) if (t.first == profile) { t.second = result; return; }
        if (targets_.size() < 8) targets_.push_back({ReportField(profile, 150), ReportField(result, 16)});
    }

    void Active(const std::string& hand, const std::string& runtime, const std::string& told) {
        std::lock_guard<std::mutex> lock(mutex_);
        active_[ReportField(hand, 40)] = {ReportField(runtime, 150), ReportField(told, 150)};
    }

    void Reset() {
        std::lock_guard<std::mutex> lock(mutex_);
        sets_.clear();
        actions_.clear();
        actionOrder_.clear();
        profiles_.clear();
        refused_.clear();
        device_.clear();
        targets_.clear();
        active_.clear();
        setCounter_ = actionCounter_ = profileCounter_ = 0;
        setsOver_ = actionsOver_ = profilesOver_ = 0;
    }

    // The id of an action in the file ("a17"), empty when it is not known.
    std::string ActionId(uint64_t handle) const {
        std::lock_guard<std::mutex> lock(mutex_);
        auto found = actions_.find(handle);
        return found == actions_.end() ? std::string() : found->second.id;
    }

    std::string ActionName(uint64_t handle) const {
        std::lock_guard<std::mutex> lock(mutex_);
        auto found = actions_.find(handle);
        return found == actions_.end() ? std::string() : found->second.name;
    }

    // The actions in the order the game made them, at most [max].
    std::vector<uint64_t> ActionHandles(size_t max) const {
        std::lock_guard<std::mutex> lock(mutex_);
        std::vector<uint64_t> out;
        for (uint64_t h : actionOrder_) {
            if (out.size() >= max) break;
            out.push_back(h);
        }
        return out;
    }

    // [first]: the profiles whose bindings are written first (the table in use, then the device's own); each table keeps its share when they are cut.
    std::string Format(const std::vector<std::string>& first = {}) const {
        std::lock_guard<std::mutex> lock(mutex_);
        // The order the bindings are kept in.
        std::vector<const ProfileInfo*> order;
        for (const std::string& key : first) {
            for (const ProfileInfo& p : profiles_) {
                if (p.key == key && std::find(order.begin(), order.end(), &p) == order.end()) order.push_back(&p);
            }
        }
        std::vector<const ProfileInfo*> rest;
        for (const ProfileInfo& p : profiles_) if (std::find(order.begin(), order.end(), &p) == order.end()) rest.push_back(&p);
        std::stable_sort(rest.begin(), rest.end(), [](const ProfileInfo* a, const ProfileInfo* b) { return a->bindings.size() > b->bindings.size(); });
        order.insert(order.end(), rest.begin(), rest.end());

        std::string body;
        std::map<uint64_t, std::string> setIds;
        for (const auto& [handle, s] : sets_) setIds[handle] = s.id;
        std::vector<std::pair<std::string, const SetInfo*>> setList;
        for (const auto& [handle, s] : sets_) setList.push_back({s.id, &s});
        std::sort(setList.begin(), setList.end(), [](const auto& a, const auto& b) { return Number(a.first) < Number(b.first); });
        for (const auto& [id, s] : setList) body += "set|" + id + "|" + s->name + "|prio=" + std::to_string(s->priority) + "|label=" + s->label + "\n";
        for (uint64_t handle : actionOrder_) {
            auto known = actions_.find(handle);
            if (known == actions_.end()) continue;
            const ActionInfo& a = known->second;
            auto set = setIds.find(a.set);
            std::string subs;
            for (const std::string& s : a.subs) subs += (subs.empty() ? "" : ",") + s;
            body += "act|" + a.id + "|" + (set == setIds.end() ? std::string("-") : set->second) + "|" + ActionTypeName(a.type) + "|sub=" + (subs.empty() ? "-" : subs) + "|" + a.name +
                    "|label=" + a.label + "\n";
        }
        size_t totalBindings = 0;
        for (const ProfileInfo& p : profiles_) totalBindings += p.bindings.size() + p.beyond;
        for (const ProfileInfo& p : profiles_) {
            const Evidence& e = p.evidence;
            body += "prof|" + p.id + "|" + ReportField(p.key, 150) + "|name_src=" + e.source + "|conf=" + Or(e.confidence) + "|proof=" + Or(e.proof) + "|counter=" + Or(e.counter) +
                    "|unexplained=" + Or(e.unexplained) + "|alt=" + Or(e.alternatives) + "|witness=" + Or(e.witness) + "|n=" + std::to_string(p.bindings.size() + p.beyond) +
                    "|answer=" + Or(p.answer) + "|verdict=" + Or(p.verdict) + "|why=" + Or(p.why) + "\n";
        }
        for (const auto& [profile, result] : targets_) body += "target|" + profile + "|result=" + result + "\n";
        for (const auto& [hand, value] : active_) body += "active|" + hand + "|runtime=" + Or(value.first) + "|told=" + Or(value.second) + "\n";
        // Every table keeps its share: when there are more bindings than the bound, each table is given an equal share of it, and what a small table leaves unused
        // goes to the larger ones (no table, foreign or not, is cut to keep another whole). The bytes are watched as well, past the share.
        std::map<const ProfileInfo*, size_t> share;
        {
            std::vector<const ProfileInfo*> waiting(order.begin(), order.end());
            size_t budget = kMaxBindings;
            while (!waiting.empty()) {
                const size_t each = budget / waiting.size();
                std::vector<const ProfileInfo*> larger;
                for (const ProfileInfo* p : waiting) {
                    if (p->bindings.size() <= each) {
                        share[p] = p->bindings.size();
                        budget -= p->bindings.size();
                    } else {
                        larger.push_back(p);
                    }
                }
                if (larger.size() == waiting.size()) {
                    // Every table left is larger than an equal share: each gets it, the first ones one more when the bound does not divide evenly.
                    size_t extra = budget - each * larger.size();
                    for (const ProfileInfo* p : larger) share[p] = each + (extra > 0 ? (extra--, 1) : 0);
                    break;
                }
                waiting = larger;
            }
        }
        size_t kept = 0;
        std::string cut;
        std::string bindings;
        for (const ProfileInfo* p : order) {
            size_t left = p->beyond, given = 0;
            for (const auto& [action, path] : p->bindings) {
                if (given >= share[p] || body.size() + bindings.size() > kMaxBytes - 24 * 1024) { left++; continue; }
                bindings += "b|" + p->id + "|" + IdOf(action) + "|" + ReportPath(path) + "|" + BindingMode(TypeOf(action), path) + "\n";
                kept++;
                given++;
            }
            if (left > 0) cut += (cut.empty() ? "" : ",") + p->id + ":" + std::to_string(left);
        }
        body += bindings;
        for (const ProfileInfo* p : order) {
            for (const Threshold_& t : p->thresholds) body += "thr|" + p->id + "|" + IdOf(t.action) + "|" + ReportPath(t.path) + "|" + t.text + "\n";
        }
        for (const auto& [profile, path] : refused_) body += "refused|" + profile + "|" + path + "\n";
        for (const DeviceBinding& d : device_) body += "dev|" + IdOf(d.action) + "|" + d.path + "|from=" + Or(d.from) + "|to=" + Or(d.to) + "\n";

        std::string truncated;
        if (kept < totalBindings) truncated += "truncated=1|what=bindings|kept=" + std::to_string(kept) + "|total=" + std::to_string(totalBindings) + "|cut=" + cut + "\n";
        if (actionsOver_ > 0) truncated += "truncated=1|what=actions|kept=" + std::to_string(actions_.size()) + "|total=" + std::to_string(actions_.size() + actionsOver_) + "\n";
        if (setsOver_ > 0) truncated += "truncated=1|what=sets|kept=" + std::to_string(sets_.size()) + "|total=" + std::to_string(sets_.size() + setsOver_) + "\n";
        if (profilesOver_ > 0) truncated += "truncated=1|what=profiles|kept=" + std::to_string(profiles_.size()) + "|total=" + std::to_string(profiles_.size() + profilesOver_) + "\n";
        const std::string head = "v=1|profiles=" + std::to_string(profiles_.size()) + "|sets=" + std::to_string(sets_.size()) + "|actions=" + std::to_string(actions_.size()) +
                                 "|bindings=" + std::to_string(totalBindings) + "|truncated=" + (truncated.empty() ? "0" : "1") + "\n";
        return head + truncated + body;
    }

private:
    struct SetInfo { std::string id, name, label; int64_t priority = 0; };
    struct ActionInfo { std::string id; uint64_t set = 0; int type = 0; std::string name, label; std::vector<std::string> subs; };
    struct Threshold_ { uint64_t action; std::string path, text; };
    struct ProfileInfo {
        std::string key, id;
        Evidence evidence;
        std::vector<std::pair<uint64_t, std::string>> bindings;
        std::vector<Threshold_> thresholds;
        std::string answer, verdict, why;
        size_t beyond = 0;  // bindings of the table past the bound, not kept
    };
    struct DeviceBinding { uint64_t action; std::string path, from, to; };

    static std::string Or(const std::string& text) { return text.empty() ? std::string("-") : text; }
    static long Number(const std::string& id) { return id.size() > 1 ? std::strtol(id.c_str() + 1, nullptr, 10) : 0; }

    std::string IdOf(uint64_t action) const {
        auto found = actions_.find(action);
        return found == actions_.end() ? std::string("?") : found->second.id;
    }

    int TypeOf(uint64_t action) const {
        auto found = actions_.find(action);
        return found == actions_.end() ? 0 : found->second.type;
    }

    ProfileInfo* Existing(const std::string& key) {
        for (ProfileInfo& p : profiles_) if (p.key == key) return &p;
        return nullptr;
    }

    ProfileInfo* ProfileFor(const std::string& key) {
        if (ProfileInfo* p = Existing(key)) return p;
        if (profiles_.size() >= kMaxProfiles) { profilesOver_++; return nullptr; }
        ProfileInfo p;
        p.key = key;
        p.id = "p" + std::to_string(++profileCounter_);
        profiles_.push_back(p);
        return &profiles_.back();
    }

    mutable std::mutex mutex_;
    std::map<uint64_t, SetInfo> sets_;
    std::map<uint64_t, ActionInfo> actions_;
    std::vector<uint64_t> actionOrder_;
    std::vector<ProfileInfo> profiles_;
    std::vector<std::pair<std::string, std::string>> refused_;
    std::vector<DeviceBinding> device_;
    std::vector<std::pair<std::string, std::string>> targets_;
    std::map<std::string, std::pair<std::string, std::string>> active_;
    size_t setCounter_ = 0, actionCounter_ = 0, profileCounter_ = 0;
    size_t setsOver_ = 0, actionsOver_ = 0, profilesOver_ = 0;
};

}  // namespace gp
