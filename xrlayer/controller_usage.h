// What the game's controls did while it ran, for the report (controller-usage.txt): for each action the game read, how often, whether a control answered it, and whether
// it was really used (a value away from rest); for each pose, whether the runtime gave a place for it; the vibrations; the controls the runtime really bound to each action;
// and the controllers the runtime made active, over time. Pure logic, no OpenXR, so it is tested on the host (scripts/test_xr_layer.sh, test/controller_usage_test.cpp). The
// layer feeds it and writes Format() to xr_controller_usage.txt; the hook hands that file to GamePort, which puts it in the report.
//
// Format, one fact per line, fields joined by '|':
//   v=1|session_s=<s>|actions_read=<n>|shown=<n>|truncated=<0|1>
//   use|<action id>|<name>|kind=<b|f|v>|reads=<n>|active=<n>|nonzero=<n>|presses=<n>|max_x=<v>|max_y=<v or ->|t1=<+s or ->
//   pose|<action id>|<name>|hand=<hand or ->|state_reads=<n>|state_active=<n>|located=<n>|pos_valid=<n>|ori_valid=<n>|t1=<+s or ->
//   hold|<action id>|<name>|hand=<hand or ->|presses=<n>|longest_ms=<n>      the longest time a boolean action stayed pressed in one go, for each hand it was asked for
//   palm|hand=<hand>|bound=<palm_ext|grip_surface|grip>|n=<samples>|pitch=<deg>|yaw=<deg>|roll=<deg>|q=<x,y,z,w>   the rotation measured from the game's grip space to its palm space
//   hap|<action id>|<name>|calls=<n>
//   src|<action id>|<name>|n=<n>|<path>,<path>...                the controls the runtime said are bound to the action (xrEnumerateBoundSourcesForAction)
//   profile|t=<+s>|left=<profile or ->|right=<profile or ->      the controllers the runtime made active, when it changed
// "Used" is told by "nonzero": the answers that were active and away from rest (a boolean on, a float above kFloatRest, a stick past kStickRest on one of its axes);
// "presses" counts the times it went from rest to pressed (a boolean turning on, a float or a stick passing kPress). Times are seconds since the first answer counted.
#pragma once

#include <algorithm>
#include <atomic>
#include <cmath>
#include <cstdint>
#include <cstdio>
#include <functional>
#include <map>
#include <mutex>
#include <set>
#include <string>
#include <unordered_map>
#include <vector>

namespace gp {

class ControllerUsage {
public:
    static constexpr size_t kMaxActions = 400;
    static constexpr size_t kMaxPoses = 64;
    static constexpr size_t kMaxSpaces = 256;
    static constexpr size_t kMaxSources = 8;
    static constexpr size_t kMaxProfileChanges = 32;
    static constexpr size_t kMaxBytes = 160 * 1024;
    static constexpr float kFloatRest = 0.1f;
    static constexpr float kStickRest = 0.2f;
    static constexpr float kPress = 0.5f;

    // One answer about an action: [kind] 'b', 'f' or 'v'; [x], [y] the value (y only for a stick).
    void Note(uint64_t action, char kind, bool active, float x, float y, int64_t nowMs) {
        std::lock_guard<std::mutex> lock(mutex_);
        Start(nowMs);
        Use* u = UseFor(action);
        if (!u) return;
        u->kind = kind;
        u->reads++;
        if (!active) { u->pressed = false; return; }
        u->active++;
        const float ax = std::fabs(x), ay = std::fabs(y);
        const float level = kind == 'v' ? std::max(ax, ay) : ax;
        const bool away = kind == 'b' ? x > 0.5f : kind == 'f' ? ax > kFloatRest : (ax > kStickRest || ay > kStickRest);
        if (away) {
            u->nonzero++;
            if (u->t1 < 0) u->t1 = nowMs - startMs_;
        }
        const bool pressed = kind == 'b' ? x > 0.5f : level > kPress;
        if (pressed && !u->pressed) u->presses++;
        u->pressed = pressed;
        if (ax > u->maxX) u->maxX = ax;
        if (ay > u->maxY) u->maxY = ay;
    }

    // An answer about a boolean action for one hand ("-" for none): how long it stays pressed in one go (a game that wants a button held for two seconds, such as RUMBLE's
    // first measurement, can then be told apart from one that is only tapped).
    void NoteHold(uint64_t action, const std::string& hand, bool pressed, int64_t nowMs) {
        std::lock_guard<std::mutex> lock(mutex_);
        Start(nowMs);
        const auto key = std::make_pair(action, hand);
        auto found = holds_.find(key);
        if (found == holds_.end()) {
            if (!pressed || holds_.size() >= kMaxPoses * 4) return;
            found = holds_.emplace(key, Hold{}).first;
        }
        Hold& h = found->second;
        if (pressed) {
            if (!h.down) { h.down = true; h.since = nowMs; h.presses++; }
            h.longest = std::max(h.longest, nowMs - h.since);
        } else {
            h.down = false;
        }
    }

    // The rotation of the palm space relative to the grip space measured for one hand (a whole line after "palm|"): kept once per hand, written by Format.
    void NotePalm(const std::string& hand, const std::string& line) {
        std::lock_guard<std::mutex> lock(mutex_);
        if (palms_.size() < 4 || palms_.count(hand)) palms_[hand] = line;
    }

    // An answer about a pose action, for the hand it was asked for ("-" for none).
    void NotePose(uint64_t action, const std::string& hand, bool active, int64_t nowMs) {
        std::lock_guard<std::mutex> lock(mutex_);
        Start(nowMs);
        Pose* p = PoseFor(action, hand);
        if (!p) return;
        p->stateReads++;
        if (active) p->stateActive++;
    }

    // The game made a space that follows a pose action.
    void Space(uint64_t space, uint64_t action, const std::string& hand) {
        std::lock_guard<std::mutex> lock(mutex_);
        if (spaces_.size() >= kMaxSpaces) return;
        spaces_[space] = {action, hand};
        spaceCount_.store(spaces_.size());
    }

    void ForgetSpace(uint64_t space) {
        if (spaceCount_.load() == 0) return;
        std::lock_guard<std::mutex> lock(mutex_);
        spaces_.erase(space);
        spaceCount_.store(spaces_.size());
    }

    // The runtime located [space]: counted only when it is one of the spaces of a pose action.
    void Located(uint64_t space, bool positionValid, bool orientationValid, int64_t nowMs) {
        if (spaceCount_.load() == 0) return;
        std::lock_guard<std::mutex> lock(mutex_);
        auto found = spaces_.find(space);
        if (found == spaces_.end()) return;
        Start(nowMs);
        Pose* p = PoseFor(found->second.first, found->second.second);
        if (!p) return;
        p->located++;
        if (positionValid) p->posValid++;
        if (orientationValid) p->oriValid++;
        if (positionValid && p->t1 < 0) p->t1 = nowMs - startMs_;
    }

    void Haptic(uint64_t action) {
        std::lock_guard<std::mutex> lock(mutex_);
        auto found = haptics_.find(action);
        if (found != haptics_.end()) found->second++;
        else if (haptics_.size() < kMaxActions) haptics_[action] = 1;
    }

    // The controls the runtime binds to [action] now (replaces what was said before).
    void Sources(uint64_t action, const std::vector<std::string>& paths, size_t total) {
        std::lock_guard<std::mutex> lock(mutex_);
        if (sources_.size() >= kMaxActions && !sources_.count(action)) return;
        Bound& b = sources_[action];
        b.total = total;
        b.paths.assign(paths.begin(), paths.begin() + std::min(paths.size(), kMaxSources));
    }

    // The controllers the runtime made active; kept when they changed.
    void ActiveProfile(const std::string& left, const std::string& right, int64_t nowMs) {
        std::lock_guard<std::mutex> lock(mutex_);
        Start(nowMs);
        if (!changes_.empty() && changes_.back().left == left && changes_.back().right == right) return;
        if (changes_.size() >= kMaxProfileChanges) return;
        changes_.push_back({nowMs - startMs_, left, right});
    }

    void Reset() {
        std::lock_guard<std::mutex> lock(mutex_);
        uses_.clear();
        useOrder_.clear();
        overSeen_.clear();
        over_ = 0;
        poses_.clear();
        holds_.clear();
        palms_.clear();
        spaces_.clear();
        spaceCount_.store(0);
        haptics_.clear();
        sources_.clear();
        changes_.clear();
        startMs_ = -1;
        lastMs_ = -1;
    }

    // [label]: what is written for an action ("a17|leftappmenu"), by its handle.
    std::string Format(const std::function<std::string(uint64_t)>& label) const {
        std::lock_guard<std::mutex> lock(mutex_);
        std::string body;
        size_t shown = 0;
        bool cut = false;
        for (uint64_t action : useOrder_) {
            auto known = uses_.find(action);
            if (known == uses_.end()) continue;
            const Use& u = known->second;
            const std::string line = "use|" + label(action) + "|kind=" + std::string(1, u.kind) + "|reads=" + std::to_string(u.reads) + "|active=" + std::to_string(u.active) +
                                     "|nonzero=" + std::to_string(u.nonzero) + "|presses=" + std::to_string(u.presses) + "|max_x=" + Number(u.maxX) +
                                     "|max_y=" + (u.kind == 'v' ? Number(u.maxY) : std::string("-")) + "|t1=" + Seconds(u.t1) + "\n";
            if (body.size() + line.size() > kMaxBytes - 32 * 1024) { cut = true; continue; }
            body += line;
            shown++;
        }
        for (const auto& [key, p] : poses_) {
            body += "pose|" + label(key.first) + "|hand=" + (key.second.empty() ? std::string("-") : key.second) + "|state_reads=" + std::to_string(p.stateReads) +
                    "|state_active=" + std::to_string(p.stateActive) + "|located=" + std::to_string(p.located) + "|pos_valid=" + std::to_string(p.posValid) +
                    "|ori_valid=" + std::to_string(p.oriValid) + "|t1=" + Seconds(p.t1) + "\n";
        }
        for (const auto& [key, hold] : holds_) {
            body += "hold|" + label(key.first) + "|hand=" + (key.second.empty() ? std::string("-") : key.second) + "|presses=" + std::to_string(hold.presses) +
                    "|longest_ms=" + std::to_string(hold.longest) + "\n";
        }
        for (const auto& [hand, line] : palms_) body += "palm|hand=" + hand + "|" + line + "\n";
        for (const auto& [action, calls] : haptics_) body += "hap|" + label(action) + "|calls=" + std::to_string(calls) + "\n";
        for (const auto& [action, b] : sources_) {
            std::string list;
            for (const std::string& path : b.paths) list += (list.empty() ? "" : ",") + path;
            body += "src|" + label(action) + "|n=" + std::to_string(b.total) + "|" + (list.empty() ? std::string("-") : list) + "\n";
        }
        for (const Change& c : changes_) body += "profile|t=" + Seconds(c.atMs) + "|left=" + (c.left.empty() ? "-" : c.left) + "|right=" + (c.right.empty() ? "-" : c.right) + "\n";
        const size_t read = useOrder_.size() + over_;
        const int64_t session = startMs_ < 0 || lastMs_ < startMs_ ? 0 : (lastMs_ - startMs_) / 1000;
        std::string head = "v=1|session_s=" + std::to_string(session) + "|actions_read=" + std::to_string(read) + "|shown=" + std::to_string(shown) +
                           "|truncated=" + (cut || over_ > 0 ? "1" : "0") + "\n";
        if (cut || over_ > 0) head += "truncated=1|what=actions_read|kept=" + std::to_string(shown) + "|total=" + std::to_string(read) + "\n";
        return head + body;
    }

private:
    struct Use {
        char kind = 'b';
        uint32_t reads = 0, active = 0, nonzero = 0, presses = 0;
        float maxX = 0, maxY = 0;
        int64_t t1 = -1;
        bool pressed = false;
    };
    struct Hold { bool down = false; int64_t since = 0, longest = 0; uint32_t presses = 0; };
    struct Pose { uint32_t stateReads = 0, stateActive = 0, located = 0, posValid = 0, oriValid = 0; int64_t t1 = -1; };
    struct Bound { size_t total = 0; std::vector<std::string> paths; };
    struct Change { int64_t atMs; std::string left, right; };

    void Start(int64_t nowMs) {
        if (startMs_ < 0 || nowMs < startMs_) startMs_ = nowMs;
        if (nowMs > lastMs_) lastMs_ = nowMs;
    }

    Use* UseFor(uint64_t action) {
        auto found = uses_.find(action);
        if (found != uses_.end()) return &found->second;
        if (uses_.size() >= kMaxActions) {
            if (overSeen_.size() < 4000 && overSeen_.insert(action).second) over_++;
            return nullptr;
        }
        useOrder_.push_back(action);
        return &uses_[action];
    }

    Pose* PoseFor(uint64_t action, const std::string& hand) {
        const auto key = std::make_pair(action, hand);
        auto found = poses_.find(key);
        if (found != poses_.end()) return &found->second;
        if (poses_.size() >= kMaxPoses) return nullptr;
        return &poses_[key];
    }

    static std::string Number(float v) {
        char buffer[32];
        std::snprintf(buffer, sizeof(buffer), "%.2f", (double)v);
        return buffer;
    }

    static std::string Seconds(int64_t ms) { return ms < 0 ? std::string("-") : "+" + std::to_string(ms / 1000); }

    mutable std::mutex mutex_;
    std::unordered_map<uint64_t, Use> uses_;
    std::map<std::string, std::string> palms_;
    std::vector<uint64_t> useOrder_;
    std::set<uint64_t> overSeen_;  // the actions read beyond the ones kept, each counted once
    size_t over_ = 0;
    std::map<std::pair<uint64_t, std::string>, Hold> holds_;
    std::map<std::pair<uint64_t, std::string>, Pose> poses_;
    std::unordered_map<uint64_t, std::pair<uint64_t, std::string>> spaces_;  // space -> (action, hand)
    std::atomic<size_t> spaceCount_{0};
    std::map<uint64_t, uint32_t> haptics_;
    std::map<uint64_t, Bound> sources_;
    std::vector<Change> changes_;
    int64_t startMs_ = -1;
    int64_t lastMs_ = -1;
};

}  // namespace gp
