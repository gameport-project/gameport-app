#pragma once
// Counts of the frame calls a game makes, for the problem report: how many xrWaitFrame, xrBeginFrame, xrEndFrame, xrAcquireSwapchainImage and xrReleaseSwapchainImage in each
// window of 10 seconds and in the whole run, how many layers each xrEndFrame carried (least and most), how many xrEndFrame had no layer at all, the swapchains the game made (size and
// format), and how long ago the last xrEndFrame was. A game that waits for frames ninety times a second and never ends one (a black screen) shows at once.
//
// Always on, and cheap: a few relaxed atomic additions per call. Nothing is read from an image, and nothing the game or the player gave is kept. Pure logic (no OpenXR, no file): the
// layer asks Due() and, when it is true, writes what Roll() returns; the text is bounded (the last windows only, a few swapchains).
#include <atomic>
#include <cstdint>
#include <cstdio>
#include <mutex>
#include <string>
#include <vector>

namespace gp {

class FrameCounters {
public:
    static constexpr int64_t kWindowMs = 10000;
    static constexpr size_t kMaxWindowLines = 48;
    static constexpr size_t kMaxSwapchainLines = 16;

    void Wait(int64_t now) { Touch(now); wait_.fetch_add(1, std::memory_order_relaxed); }
    void Begin(int64_t now) { Touch(now); begin_.fetch_add(1, std::memory_order_relaxed); }
    void Acquire(int64_t now) { Touch(now); acquire_.fetch_add(1, std::memory_order_relaxed); }
    void Release(int64_t now) { Touch(now); release_.fetch_add(1, std::memory_order_relaxed); }

    /** An xrEndFrame with [layers] layers in its list. */
    void End(int64_t now, uint32_t layers) {
        Touch(now);
        end_.fetch_add(1, std::memory_order_relaxed);
        if (layers == 0) endEmpty_.fetch_add(1, std::memory_order_relaxed);
        Lower(layersMin_, layers);
        Raise(layersMax_, layers);
        lastEnd_.store(now, std::memory_order_relaxed);
    }

    /** A swapchain the runtime accepted: only the first few are described, all are counted. */
    void Swapchain(int64_t now, uint32_t width, uint32_t height, int64_t format, uint32_t arraySize, uint32_t samples) {
        Touch(now);
        const uint32_t n = swapchains_.fetch_add(1, std::memory_order_relaxed) + 1;
        std::lock_guard<std::mutex> lock(mutex_);
        if (swapchainLines_.size() < kMaxSwapchainLines) {
            char line[200];
            std::snprintf(line, sizeof line, "swapchain n=%u t=%lld width=%u height=%u format=%lld array=%u samples=%u", n, (long long)(now - start()), width, height,
                          (long long)format, arraySize, samples);
            swapchainLines_.push_back(line);
        }
    }

    /** True when the window that began at the first call or at the last roll has lasted its 10 seconds. */
    bool Due(int64_t now) const {
        const int64_t began = windowStart_.load(std::memory_order_relaxed);
        return began >= 0 && now - began >= kWindowMs;
    }

    /** Closes the window (if due; another thread rolling at the same time makes this return an empty text) and gives the whole file's text. */
    std::string Roll(int64_t now) {
        std::unique_lock<std::mutex> lock(mutex_, std::try_to_lock);
        if (!lock.owns_lock() || !Due(now)) return std::string();
        CloseWindow(now);
        return TextLocked(now, false);
    }

    /** The whole file's text now, the open window closed as it is (the end of the session). */
    std::string Final(int64_t now) {
        std::lock_guard<std::mutex> lock(mutex_);
        if (windowStart_.load(std::memory_order_relaxed) < 0) return std::string();
        CloseWindow(now);
        return TextLocked(now, true);
    }

private:
    // Counters of the window in progress (the totals are the closed windows plus these).
    struct Window {
        uint64_t wait = 0, begin = 0, end = 0, acquire = 0, release = 0, endEmpty = 0;
        uint32_t layersMin = UINT32_MAX, layersMax = 0;
    };

    int64_t start() const { return start_.load(std::memory_order_relaxed); }

    void Touch(int64_t now) {
        if (windowStart_.load(std::memory_order_relaxed) >= 0) return;
        int64_t expected = -1;
        if (windowStart_.compare_exchange_strong(expected, now)) start_.store(now);
    }

    static void Lower(std::atomic<uint32_t>& to, uint32_t value) {
        uint32_t seen = to.load(std::memory_order_relaxed);
        while (value < seen && !to.compare_exchange_weak(seen, value, std::memory_order_relaxed)) {}
    }
    static void Raise(std::atomic<uint32_t>& to, uint32_t value) {
        uint32_t seen = to.load(std::memory_order_relaxed);
        while (value > seen && !to.compare_exchange_weak(seen, value, std::memory_order_relaxed)) {}
    }

    void CloseWindow(int64_t now) {
        Window w;
        w.wait = wait_.exchange(0);
        w.begin = begin_.exchange(0);
        w.end = end_.exchange(0);
        w.acquire = acquire_.exchange(0);
        w.release = release_.exchange(0);
        w.endEmpty = endEmpty_.exchange(0);
        w.layersMin = layersMin_.exchange(UINT32_MAX);
        w.layersMax = layersMax_.exchange(0);
        const int64_t from = windowStart_.load(std::memory_order_relaxed);
        windowStart_.store(now, std::memory_order_relaxed);
        total_.wait += w.wait;
        total_.begin += w.begin;
        total_.end += w.end;
        total_.acquire += w.acquire;
        total_.release += w.release;
        total_.endEmpty += w.endEmpty;
        if (w.layersMin < total_.layersMin) total_.layersMin = w.layersMin;
        if (w.layersMax > total_.layersMax) total_.layersMax = w.layersMax;
        windows_++;
        const int64_t lastEnd = lastEnd_.load(std::memory_order_relaxed);
        char line[360];
        std::snprintf(line, sizeof line, "window=%u from=%lld to=%lld wait=%llu begin=%llu end=%llu acquire=%llu release=%llu endEmpty=%llu layersMin=%d layersMax=%u sinceLastEndMs=%lld",
                      windows_, (long long)(from - start()), (long long)(now - start()), (unsigned long long)w.wait, (unsigned long long)w.begin, (unsigned long long)w.end,
                      (unsigned long long)w.acquire, (unsigned long long)w.release, (unsigned long long)w.endEmpty, w.end == 0 ? -1 : (int)w.layersMin, w.layersMax,
                      (long long)(lastEnd < 0 ? -1 : now - lastEnd));
        windowLines_.push_back(line);
        if (windowLines_.size() > kMaxWindowLines) windowLines_.erase(windowLines_.begin());
    }

    std::string TextLocked(int64_t now, bool ended) const {
        std::string text;
        for (const auto& l : swapchainLines_) { text += l; text += '\n'; }
        for (const auto& l : windowLines_) { text += l; text += '\n'; }
        const int64_t lastEnd = lastEnd_.load(std::memory_order_relaxed);
        char line[420];
        std::snprintf(line, sizeof line,
                      "total t=%lld windows=%u wait=%llu begin=%llu end=%llu acquire=%llu release=%llu endEmpty=%llu layersMin=%d layersMax=%u swapchains=%u sinceLastEndMs=%lld sessionEnded=%s",
                      (long long)(now - start()), windows_, (unsigned long long)total_.wait, (unsigned long long)total_.begin, (unsigned long long)total_.end,
                      (unsigned long long)total_.acquire, (unsigned long long)total_.release, (unsigned long long)total_.endEmpty, total_.end == 0 ? -1 : (int)total_.layersMin,
                      total_.layersMax, swapchains_.load(), (long long)(lastEnd < 0 ? -1 : now - lastEnd), ended ? "yes" : "no");
        text += line;
        text += '\n';
        return text;
    }

    std::atomic<uint64_t> wait_{0}, begin_{0}, end_{0}, acquire_{0}, release_{0}, endEmpty_{0};
    std::atomic<uint32_t> layersMin_{UINT32_MAX}, layersMax_{0}, swapchains_{0};
    std::atomic<int64_t> lastEnd_{-1};
    std::atomic<int64_t> windowStart_{-1};
    std::atomic<int64_t> start_{0};
    mutable std::mutex mutex_;
    Window total_;
    uint32_t windows_ = 0;
    std::vector<std::string> windowLines_;
    std::vector<std::string> swapchainLines_;
};

}  // namespace gp
