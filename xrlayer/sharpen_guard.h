// Watches what GamePort's own sharpening does to a game's frame rate, and puts it right without the player doing anything: a game the pass slows down (Moss II: 90 frames a second to 22)
// first gets the pass at another moment of the frame, and if that one slows it too, no pass at all. No game is named: only what is measured decides.
//
// Each way of doing it is tried against a short measure of the game without the pass. A trial that comes out slow is followed by a measure without the pass, and a game that recovers
// counts one strike against the pass. Only [kStrikes] strikes in a row (slow with it, fast without it, and again) put it aside: a change of scene may look like one, hardly like several. The watch goes on for the whole session: a loading screen or a menu running at full rate says nothing of the game itself,
// so a pass that did well there is looked at again as soon as the rate falls, and now and then while it stays low. Only what was found against the pass is kept for later runs. No dependency, so that it can be tested on the development machine.
#pragma once

#include <algorithm>
#include <vector>

namespace gp {

class SharpenGuard {
public:
    // The moment the pass runs: when the game releases the image, or just before the frame is ended. Off: this game gets no pass.
    enum Mode { kAtRelease = 0, kAtEndFrame = 1, kOff = 2 };
    enum Event { kNothing, kPassed, kSlow, kConfirmed, kSceneOnly, kStrike };

    static constexpr int kWindow = 90, kSettle = 15, kConfirmWindow = 60, kMaxInconclusive = 3;
    // Windows between two looks while running: after a fall of the rate, and while the rate simply stays low (the measure it was compared with may have been of a slow scene).
    static constexpr int kCooldown = 10, kLowRateEvery = 40;
    static constexpr float kLowRateMs = 20.0f;
    static constexpr int kStrikes = 3;

    // What an earlier run found against the pass: the modes before this one are not tried again. The one taken is still measured like any other.
    void Restore(int mode) {
        mode_ = mode < 0 ? 0 : (mode > kOff ? kOff : mode);
        Rest();
    }

    // The sharpening is not asked for: whatever was being measured is dropped, what was decided stays.
    void Rest() {
        phase_ = kBase;
        samples_.clear();
        passSamples_.clear();
        skip_ = kSettle;
    }

    Mode mode() const { return (Mode)mode_; }
    bool Off() const { return mode_ == kOff; }
    // Whether this frame is to be sharpened: not while the game is being measured without the pass.
    bool Apply() const { return mode_ != kOff && (phase_ == kTrial || phase_ == kActive); }

    // One frame that showed an image while the sharpening is asked for: the time since the one before, and the time spent in the pass.
    Event Frame(float intervalMs, float passMs) {
        if (mode_ == kOff || intervalMs <= 0.0f || intervalMs > 500.0f) return kNothing;  // a pause is not a measure
        if (skip_ > 0) { skip_--; return kNothing; }
        samples_.push_back(intervalMs);
        passSamples_.push_back(passMs);
        const int wanted = phase_ == kConfirm ? kConfirmWindow : kWindow;
        if ((int)samples_.size() < wanted) return kNothing;
        const float interval = Median(samples_), pass = Median(passSamples_);
        samples_.clear();
        passSamples_.clear();
        lastInterval_ = interval;
        lastPass_ = pass;
        switch (phase_) {
            case kBase:
                base_ = interval;
                Enter(kTrial);
                return kNothing;
            case kTrial:
                if (pass > 4.0f || (interval > base_ * 1.25f && interval - base_ > 3.0f)) {
                    slow_ = interval;
                    Enter(kConfirm);
                    return kSlow;
                }
                Enter(kActive);
                since_ = 0;
                strikes_ = 0;
                return kPassed;
            case kConfirm:
                base_ = interval;
                if (interval < slow_ * 0.75f) {
                    // The game recovers without the pass.
                    if (++strikes_ < kStrikes) {
                        Enter(kTrial);
                        return kStrike;
                    }
                    strikes_ = 0;
                    mode_++;
                    inconclusive_ = 0;
                    Enter(kTrial);
                    return kConfirmed;
                }
                // Just as slow without it: the scene. After a few such rounds the pass stays.
                strikes_ = 0;
                if (++inconclusive_ >= kMaxInconclusive) {
                    inconclusive_ = 0;
                    since_ = 0;
                    Enter(kActive);
                } else {
                    Enter(kTrial);
                }
                return kSceneOnly;
            case kActive: {
                since_++;
                const bool fell = since_ >= kCooldown && interval > base_ * 1.4f && interval - base_ > 6.0f;
                const bool low = since_ >= kLowRateEvery && interval > kLowRateMs;
                const bool first = since_ == 1 && interval > base_ * 1.4f && interval - base_ > 6.0f;  // right after the trial: the game left its loading screen
                if (base_ > 0.0f && (fell || low || first)) {
                    since_ = 0;
                    slow_ = interval;
                    Enter(kConfirm);
                    return kSlow;
                }
                return kNothing;
            }
        }
        return kNothing;
    }

    float base() const { return base_; }
    float lastInterval() const { return lastInterval_; }
    float lastPass() const { return lastPass_; }

private:
    enum Phase { kBase, kTrial, kConfirm, kActive };

    void Enter(Phase phase) {
        phase_ = phase;
        skip_ = kSettle;
    }

    static float Median(std::vector<float> values) {
        std::nth_element(values.begin(), values.begin() + values.size() / 2, values.end());
        return values[values.size() / 2];
    }

    int mode_ = kAtRelease;
    Phase phase_ = kBase;
    float base_ = 0.0f, slow_ = 0.0f, lastInterval_ = 0.0f, lastPass_ = 0.0f;
    int skip_ = kSettle, inconclusive_ = 0, since_ = 0, strikes_ = 0;
    std::vector<float> samples_, passSamples_;
};

}  // namespace gp
