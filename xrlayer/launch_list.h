// The launches of a game on a device whose driver has the fault of density_offset.h, one line each, kept from one launch to the next: a crash that comes at random is judged on several
// launches, and one report at the end tells them all (pure logic, tested on the host by scripts/test_xr_layer.sh; the file itself is written in gameport_xr_layer.cpp).
#pragma once

#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <string>
#include <vector>

namespace gp {

class LaunchList {
public:
    static constexpr size_t kKept = 40;
    static constexpr int64_t kEveryMs = 5000;

    // The launches before this one, out of the text the last one left; what is not a line of this list is left out.
    explicit LaunchList(const std::string& text) {
        for (size_t at = 0; at < text.size();) {
            size_t end = text.find('\n', at);
            if (end == std::string::npos) end = text.size();
            const std::string line = text.substr(at, end - at);
            at = end + 1;
            const int number = NumberOf(line);
            if (number <= 0 || line.size() > 300) continue;
            before_.push_back(line);
            last_ = number;
        }
        Trim(kKept);
    }

    const std::vector<std::string>& before() const { return before_; }
    int number() const { return last_ + 1; }

    // This launch begins: [clock] as a person reads it, the flags the game asks for and those the runtime is given.
    void Begin(const std::string& clock, uint32_t asked, uint32_t given, int64_t nowMs) {
        char text[160];
        snprintf(text, sizeof(text), "launch %d, %s, image flags asked 0x%x, given 0x%x", number(), clock.c_str(), asked, given);
        head_ = text;
        startedMs_ = nowMs;
        nextMs_ = nowMs;
    }

    // One more image sent to the headset; true when the text is to be written again: at the first ones, where the crash comes, then every few seconds.
    bool Frame(int64_t nowMs) {
        frames_++;
        aliveMs_ = nowMs - startedMs_;
        if (frames_ != 1 && frames_ != 10 && nowMs < nextMs_) return false;
        nextMs_ = nowMs + kEveryMs;
        return true;
    }

    std::string Text() const {
        std::string text;
        const size_t skipped = before_.size() >= kKept ? before_.size() - (kKept - 1) : 0;
        for (size_t i = skipped; i < before_.size(); i++) text += before_[i] + "\n";
        char tail[96];
        if (frames_ == 0) snprintf(tail, sizeof(tail), ", no image yet");
        else snprintf(tail, sizeof(tail), ", %lld images, alive %lld s after the start", (long long)frames_, (long long)(aliveMs_ / 1000));
        return text + head_ + tail + "\n";
    }

private:
    static int NumberOf(const std::string& line) { return line.rfind("launch ", 0) == 0 ? atoi(line.c_str() + 7) : 0; }
    void Trim(size_t most) {
        if (before_.size() > most) before_.erase(before_.begin(), before_.end() - (long)most);
    }

    std::vector<std::string> before_;
    std::string head_;
    int last_ = 0;
    int64_t startedMs_ = 0, nextMs_ = 0, aliveMs_ = 0, frames_ = 0;
};

}  // namespace gp
