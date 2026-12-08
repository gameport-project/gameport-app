// What each action of a game answered while it ran, so one report says which control does what (a game that opens its pause menu on a button, a hand whose thumb is never
// seen, a button that does nothing). Pure logic, no OpenXR, so it is tested on the host (scripts/test_xr_layer.sh). The layer feeds it with every answer of
// xrGetActionStateBoolean, xrGetActionStateFloat and xrGetActionStateVector2f and writes Format() to xr_actions.txt; the hook hands that file to GamePort, which puts it in
// the report as actions.txt.
//
// Format, one line per action that was read (at most kMaxActions of them, in the order the game first read them), the first line saying how many actions are known (created
// or read) and how many are shown:
//   actions=<known>|shown=<shown>
//   action=<name>|kind=<b|f|v>|reads=<n>|active=<n>|changes=<n>|first=<value or ->|last=<value or ->|max=<value or ->|game=<path;path>|device=<path;path>
// "active" counts the answers that said the action is bound to a control that is there; "changes" the times the value moved (a boolean that flipped, a float or a stick that moved
// by more than kStep) among those; first, last and max are the values seen while active ("-" when never active). A stick is counted by its larger axis. Paths are
// what the game bound ("game") and what GamePort bound on the device for it ("device"), without the part every path shares.
//
// A place among the kMaxActions is taken by the first answer of an action, not by its creation: a pose or a vibration, which a game never reads as a state, takes none. What is
// known of an action before it is read (its name and its bindings) is kept in a separate table, itself limited.
#pragma once

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstdio>
#include <map>
#include <mutex>
#include <set>
#include <string>
#include <vector>

namespace gp {

class ActionTrace {
public:
    static constexpr size_t kMaxActions = 60;
    static constexpr size_t kMaxKnown = 600;  // actions whose name and bindings are kept before they are read
    static constexpr size_t kMaxPaths = 6;
    static constexpr float kStep = 0.05f;

    /** The game created an action: its name is kept for the report. A name that is not made of the characters of an OpenXR name is cleaned. */
    void Register(uint64_t id, const std::string& name) {
        std::lock_guard<std::mutex> lock(mutex_);
        Meta* meta = MetaFor(id);
        if (meta) meta->name = Clean(name);
    }

    /** What the game bound the action to, or what GamePort bound for it on the device (a path with the same text is kept once). */
    void Bind(uint64_t id, const std::string& path, bool device) {
        std::lock_guard<std::mutex> lock(mutex_);
        Meta* meta = MetaFor(id);
        if (!meta) return;
        std::vector<std::string>& list = device ? meta->device : meta->game;
        const std::string shown = Shorten(path);
        if (list.size() >= kMaxPaths || std::find(list.begin(), list.end(), shown) != list.end()) return;
        list.push_back(shown);
    }

    /** The device's side of an action is rebuilt each time the table is given again: what was kept for it goes. */
    void ClearDevice(uint64_t id) {
        std::lock_guard<std::mutex> lock(mutex_);
        Meta* meta = MetaFor(id);
        if (meta) meta->device.clear();
    }

    /** One answer: [kind] 'b', 'f' or 'v'; [active] what the runtime said; [value] the value (for a stick, its larger axis). */
    void Note(uint64_t id, char kind, bool active, float value) {
        std::lock_guard<std::mutex> lock(mutex_);
        Slot* slot = SlotFor(id);
        if (!slot) return;
        slot->kind = kind;
        slot->reads++;
        if (!active) return;
        slot->active++;
        if (!slot->seen) {
            slot->seen = true;
            slot->first = value;
            slot->max = value;
        } else if (std::fabs(value - slot->last) > (kind == 'b' ? 0.5f : kStep)) {
            slot->changes++;
        }
        slot->last = value;
        if (value > slot->max) slot->max = value;
    }

    /** Everything is forgotten: the instance of the game was destroyed, and the one that may follow in the same process starts from nothing. */
    void Reset() {
        std::lock_guard<std::mutex> lock(mutex_);
        order_.clear();
        slots_.clear();
        over_.clear();
        meta_.clear();
    }

    std::string Format() const {
        std::lock_guard<std::mutex> lock(mutex_);
        std::set<uint64_t> known(over_);
        for (const auto& entry : meta_) known.insert(entry.first);
        for (const auto& entry : slots_) known.insert(entry.first);
        std::string text = "actions=" + std::to_string(known.size()) + "|shown=" + std::to_string(slots_.size()) + "\n";
        static const Meta none;
        for (const auto& [id, slot] : order_) {
            const Slot& s = *slot;
            const auto found = meta_.find(id);
            const Meta& m = found != meta_.end() ? found->second : none;
            text += "action=" + (m.name.empty() ? std::string("?") : m.name) + "|kind=" + std::string(1, s.kind) + "|reads=" + std::to_string(s.reads) + "|active=" + std::to_string(s.active) +
                    "|changes=" + std::to_string(s.changes) + "|first=" + Value(s) + "|last=" + Value(s, true) + "|max=" + (s.seen ? Number(s.max) : std::string("-")) +
                    "|game=" + Join(m.game) + "|device=" + Join(m.device) + "\n";
        }
        return text;
    }

    size_t Shown() const {
        std::lock_guard<std::mutex> lock(mutex_);
        return slots_.size();
    }

private:
    struct Slot {
        char kind = 'b';
        uint32_t reads = 0;
        uint32_t active = 0;
        uint32_t changes = 0;
        bool seen = false;
        float first = 0;
        float last = 0;
        float max = 0;
    };

    struct Meta {
        std::string name;
        std::vector<std::string> game;
        std::vector<std::string> device;
    };

    Meta* MetaFor(uint64_t id) {
        auto found = meta_.find(id);
        if (found != meta_.end()) return &found->second;
        if (meta_.size() >= kMaxKnown) return nullptr;
        return &meta_[id];
    }

    Slot* SlotFor(uint64_t id) {
        auto found = slots_.find(id);
        if (found != slots_.end()) return &found->second;
        // A game with many actions: the first ones read are kept, the others are only counted (once each), so the file stays small.
        if (slots_.size() >= kMaxActions) {
            if (over_.size() < 2000) over_.insert(id);
            return nullptr;
        }
        Slot* slot = &slots_[id];
        order_.push_back({id, slot});
        return slot;
    }

    static std::string Clean(const std::string& name) {
        std::string out;
        for (char c : name) out += (c == '|' || c == '\n' || c == '\r' || c == ';') ? '_' : c;
        return out.substr(0, 80);
    }

    // "/user/hand/left/input/trigger/value" -> "left/trigger/value": the part every path has is left out.
    static std::string Shorten(const std::string& path) {
        std::string out = path;
        const std::string prefix = "/user/hand/";
        if (out.compare(0, prefix.size(), prefix) == 0) out = out.substr(prefix.size());
        const size_t input = out.find("/input/");
        if (input != std::string::npos) out = out.substr(0, input) + "/" + out.substr(input + 7);
        for (char& c : out) if (c == '|' || c == ';' || c == '\n' || c == '\r') c = '_';
        return out.substr(0, 60);
    }

    static std::string Number(float v) {
        char buffer[32];
        std::snprintf(buffer, sizeof(buffer), "%.2f", (double)v);
        return buffer;
    }

    static std::string Value(const Slot& s, bool last = false) { return s.seen ? Number(last ? s.last : s.first) : std::string("-"); }

    static std::string Join(const std::vector<std::string>& list) {
        std::string out;
        for (const std::string& item : list) out += (out.empty() ? "" : ";") + item;
        return out.empty() ? std::string("-") : out;
    }

    mutable std::mutex mutex_;
    std::map<uint64_t, Slot> slots_;                      // a map never moves its elements: the pointers of order_ stay good
    std::vector<std::pair<uint64_t, Slot*>> order_;       // in the order the actions were first read
    std::set<uint64_t> over_;                             // the actions read beyond the ones shown, each counted once
    std::map<uint64_t, Meta> meta_;                       // name and bindings of the actions the game created, read or not
};

}  // namespace gp
