// "Is the GPU done?" answered without waiting, for a game on a driver that stays inside that question (gpu_driver.h).
//
// vkGetFenceStatus has to answer at once. With Turnip 26.3.0 R9 on a Pico's kernel it stays until the work is done, so the CPU and the GPU take turns: measured with one
// game, 24 images a second, and 37 with this (worn on a Pico 4 Ultra). One helper thread for each queue waits for the fences in the order they were submitted, and the
// game's questions and waits are answered from what the helpers have seen. A fence is given back (reset, destroyed, exported) only once its helper has let go of it.
//
// A fence that was not seen submitted (never submitted, created signalled, an image acquired with it, a queue not asked through vkGetDeviceQueue) is the driver's to answer.
// Not covered: vkGetSemaphoreCounterValue, which may have the same fault (not seen, not measured).
#pragma once

#include <stdint.h>
#include <string.h>

#include <atomic>
#include <chrono>
#include <condition_variable>
#include <deque>
#include <map>
#include <memory>
#include <mutex>
#include <thread>
#include <utility>
#include <vector>

#include <vulkan/vulkan.h>

namespace gp {
namespace gpu {
namespace fence {

// The driver's own functions, as the game was given them.
struct Real {
    PFN_vkGetDeviceProcAddr deviceProc = nullptr;
    PFN_vkGetDeviceQueue getQueue = nullptr;
    PFN_vkGetDeviceQueue2 getQueue2 = nullptr;
    PFN_vkQueueSubmit submit = nullptr;
    PFN_vkQueueSubmit2 submit2 = nullptr;
    PFN_vkQueueBindSparse bindSparse = nullptr;
    PFN_vkGetFenceStatus status = nullptr;
    PFN_vkWaitForFences wait = nullptr;
    PFN_vkResetFences reset = nullptr;
    PFN_vkDestroyFence destroy = nullptr;
    PFN_vkImportFenceFdKHR importFd = nullptr;
    PFN_vkGetFenceFdKHR exportFd = nullptr;
    PFN_vkQueueWaitIdle queueIdle = nullptr;
    PFN_vkDeviceWaitIdle deviceIdle = nullptr;
    PFN_vkDestroyDevice destroyDevice = nullptr;
};

struct Queue {
    std::deque<VkFence> waiting;
    std::thread helper;
    bool stop = false;
};

struct Entry {
    VkQueue queue = VK_NULL_HANDLE;
    VkResult result = VK_SUCCESS;
    bool done = false;  // its helper has seen the answer and let go
};

struct Device {
    std::map<VkFence, Entry> fences;
    std::map<VkQueue, std::shared_ptr<Queue>> queues;
};

struct All {
    std::mutex mutex;
    std::condition_variable changed;
    // What was found for one device (vkGetDeviceProcAddr), and under no device what the loader gave for all of them.
    std::map<VkDevice, Real> real;
    std::map<VkDevice, Device> devices;
    std::map<VkQueue, VkDevice> owners;
    PFN_vkGetInstanceProcAddr instanceProc = nullptr;
};

// Never destroyed: a helper may still be waiting when the process ends.
inline All& The() {
    static All* all = new All;
    return *all;
}

// Whether the questions are answered here; without it the functions are only wrapped for the lock below.
inline std::atomic<bool> answering{true};

// A queue is one thread's at a time: taken around the game's submits and waits for idle, and by GamePort's own work on the game's queue (gpu_density.h).
inline std::mutex& QueueLock() {
    static std::mutex* lock = new std::mutex;
    return *lock;
}

// The function to call for a device: its own, or else the loader's.
template <class F>
inline F For(VkDevice device, F Real::*member) {
    All& all = The();
    std::lock_guard<std::mutex> lock(all.mutex);
    for (VkDevice key : {device, static_cast<VkDevice>(VK_NULL_HANDLE)}) {
        const auto found = all.real.find(key);
        if (found != all.real.end() && found->second.*member) return found->second.*member;
    }
    for (const auto& other : all.real)
        if (other.second.*member) return other.second.*member;
    return nullptr;
}

inline VkDevice Owner(VkQueue queue) {
    All& all = The();
    std::lock_guard<std::mutex> lock(all.mutex);
    const auto found = all.owners.find(queue);
    return found == all.owners.end() ? static_cast<VkDevice>(VK_NULL_HANDLE) : found->second;
}

// The entry of a fence that was seen submitted, or null. The lock is held by the caller.
inline const Entry* Tracked(VkDevice device, VkFence fence) {
    const auto found = The().devices.find(device);
    if (found == The().devices.end()) return nullptr;
    const auto entry = found->second.fences.find(fence);
    return entry == found->second.fences.end() ? nullptr : &entry->second;
}

inline void Helper(VkDevice device, std::shared_ptr<Queue> queue, PFN_vkWaitForFences wait) {
    All& all = The();
    std::unique_lock<std::mutex> lock(all.mutex);
    for (;;) {
        all.changed.wait(lock, [&] { return queue->stop || !queue->waiting.empty(); });
        if (queue->waiting.empty()) return;
        const VkFence next = queue->waiting.front();
        queue->waiting.pop_front();
        lock.unlock();
        const VkResult result = wait(device, 1, &next, VK_TRUE, UINT64_MAX);
        lock.lock();
        Entry& entry = all.devices[device].fences[next];
        entry.result = result;
        entry.done = true;
        all.changed.notify_all();
    }
}

// One submit, of any kind: the fence is known before the driver gets it, so that no question about it reaches the driver, and handed to the queue's helper once submitted.
template <class Call>
inline VkResult Submitted(VkQueue queue, VkFence fence, Call call) {
    const VkDevice device = Owner(queue);
    const PFN_vkWaitForFences wait = For(device, &Real::wait);
    const auto held = [&] {
        std::lock_guard<std::mutex> own(QueueLock());
        return call(device);
    };
    if (!answering || !fence || !device || !wait) return held();
    All& all = The();
    {
        std::lock_guard<std::mutex> lock(all.mutex);
        all.devices[device].fences[fence] = Entry{queue};
    }
    const VkResult result = held();
    std::lock_guard<std::mutex> lock(all.mutex);
    Device& state = all.devices[device];
    if (result != VK_SUCCESS) {
        state.fences.erase(fence);
    } else {
        std::shared_ptr<Queue>& of = state.queues[queue];
        if (!of) {
            of = std::make_shared<Queue>();
            of->helper = std::thread(Helper, device, of, wait);
        }
        of->waiting.push_back(fence);
    }
    all.changed.notify_all();
    return result;
}

// Waits until the helpers have let go of these fences, then forgets them: from here they are the driver's again.
inline void GiveBack(VkDevice device, uint32_t count, const VkFence* fences) {
    All& all = The();
    std::unique_lock<std::mutex> lock(all.mutex);
    for (uint32_t i = 0; i < count; i++) {
        all.changed.wait(lock, [&] {
            const Entry* entry = Tracked(device, fences[i]);
            return !entry || entry->done;
        });
        const auto found = all.devices.find(device);
        if (found != all.devices.end()) found->second.fences.erase(fences[i]);
    }
}

// Waits until the helpers have caught up with a queue, or with all of them (null).
inline void CatchUp(VkDevice device, VkQueue queue) {
    All& all = The();
    std::unique_lock<std::mutex> lock(all.mutex);
    all.changed.wait(lock, [&] {
        const auto found = all.devices.find(device);
        if (found == all.devices.end()) return true;
        for (const auto& fence : found->second.fences)
            if (!fence.second.done && (!queue || fence.second.queue == queue)) return false;
        return true;
    });
}

inline void Got(VkDevice device, const VkQueue* queue) {
    if (!queue || !*queue) return;
    std::lock_guard<std::mutex> lock(The().mutex);
    The().owners[*queue] = device;
}

inline VKAPI_ATTR void VKAPI_CALL GetQueue(VkDevice device, uint32_t family, uint32_t index, VkQueue* queue) {
    For(device, &Real::getQueue)(device, family, index, queue);
    Got(device, queue);
}

inline VKAPI_ATTR void VKAPI_CALL GetQueue2(VkDevice device, const VkDeviceQueueInfo2* info, VkQueue* queue) {
    For(device, &Real::getQueue2)(device, info, queue);
    Got(device, queue);
}

inline VKAPI_ATTR VkResult VKAPI_CALL Submit(VkQueue queue, uint32_t count, const VkSubmitInfo* submits, VkFence fence) {
    return Submitted(queue, fence, [&](VkDevice device) { return For(device, &Real::submit)(queue, count, submits, fence); });
}

inline VKAPI_ATTR VkResult VKAPI_CALL Submit2(VkQueue queue, uint32_t count, const VkSubmitInfo2* submits, VkFence fence) {
    return Submitted(queue, fence, [&](VkDevice device) { return For(device, &Real::submit2)(queue, count, submits, fence); });
}

inline VKAPI_ATTR VkResult VKAPI_CALL BindSparse(VkQueue queue, uint32_t count, const VkBindSparseInfo* binds, VkFence fence) {
    return Submitted(queue, fence, [&](VkDevice device) { return For(device, &Real::bindSparse)(queue, count, binds, fence); });
}

inline VKAPI_ATTR VkResult VKAPI_CALL Status(VkDevice device, VkFence fence) {
    {
        std::lock_guard<std::mutex> lock(The().mutex);
        if (const Entry* entry = Tracked(device, fence)) return entry->done ? entry->result : VK_NOT_READY;
    }
    return For(device, &Real::status)(device, fence);
}

// Answered from what the helpers see when every fence is tracked, a wait of no time and a wait for any one of them included; otherwise the driver's.
inline VKAPI_ATTR VkResult VKAPI_CALL Wait(VkDevice device, uint32_t count, const VkFence* fences, VkBool32 every, uint64_t timeout) {
    All& all = The();
    {
        std::unique_lock<std::mutex> lock(all.mutex);
        bool tracked = count > 0;
        for (uint32_t i = 0; i < count; i++) tracked = tracked && Tracked(device, fences[i]);
        if (tracked) {
            VkResult result = VK_SUCCESS;
            const auto over = [&] {
                uint32_t done = 0;
                for (uint32_t i = 0; i < count; i++) {
                    const Entry* entry = Tracked(device, fences[i]);
                    if (entry && !entry->done) continue;
                    if (entry && entry->result != VK_SUCCESS) result = entry->result;
                    done++;
                }
                return every ? done == count : done > 0;
            };
            // A wait long enough to overflow the clock is a wait without end.
            if (timeout >= 1000000000000000000ull) all.changed.wait(lock, over);
            else if (!all.changed.wait_for(lock, std::chrono::nanoseconds(timeout), over)) return VK_TIMEOUT;
            return result;
        }
    }
    return For(device, &Real::wait)(device, count, fences, every, timeout);
}

inline VKAPI_ATTR VkResult VKAPI_CALL Reset(VkDevice device, uint32_t count, const VkFence* fences) {
    GiveBack(device, count, fences);
    return For(device, &Real::reset)(device, count, fences);
}

inline VKAPI_ATTR void VKAPI_CALL Destroy(VkDevice device, VkFence fence, const VkAllocationCallbacks* allocator) {
    if (fence) GiveBack(device, 1, &fence);
    For(device, &Real::destroy)(device, fence, allocator);
}

inline VKAPI_ATTR VkResult VKAPI_CALL ImportFd(VkDevice device, const VkImportFenceFdInfoKHR* info) {
    if (info) GiveBack(device, 1, &info->fence);
    return For(device, &Real::importFd)(device, info);
}

// An export can reset the fence under the helper's feet: it lets go first.
inline VKAPI_ATTR VkResult VKAPI_CALL ExportFd(VkDevice device, const VkFenceGetFdInfoKHR* info, int* fd) {
    if (info) GiveBack(device, 1, &info->fence);
    return For(device, &Real::exportFd)(device, info, fd);
}

inline VKAPI_ATTR VkResult VKAPI_CALL QueueIdle(VkQueue queue) {
    const VkDevice device = Owner(queue);
    VkResult result;
    {
        std::lock_guard<std::mutex> own(QueueLock());
        result = For(device, &Real::queueIdle)(queue);
    }
    if (result == VK_SUCCESS && device) CatchUp(device, queue);
    return result;
}

inline VKAPI_ATTR VkResult VKAPI_CALL DeviceIdle(VkDevice device) {
    VkResult result;
    {
        std::lock_guard<std::mutex> own(QueueLock());
        result = For(device, &Real::deviceIdle)(device);
    }
    if (result == VK_SUCCESS) CatchUp(device, VK_NULL_HANDLE);
    return result;
}

inline VKAPI_ATTR void VKAPI_CALL DestroyDevice(VkDevice device, const VkAllocationCallbacks* allocator) {
    const PFN_vkDestroyDevice destroyDevice = For(device, &Real::destroyDevice);
    if (device) {
        All& all = The();
        std::vector<std::shared_ptr<Queue>> queues;
        {
            std::lock_guard<std::mutex> lock(all.mutex);
            for (auto& queue : all.devices[device].queues) {
                queue.second->stop = true;
                queues.push_back(queue.second);
            }
            all.changed.notify_all();
        }
        // Each helper finishes what it was given, then ends.
        for (auto& queue : queues) queue->helper.join();
        std::lock_guard<std::mutex> lock(all.mutex);
        all.devices.erase(device);
        all.real.erase(device);
        for (auto owner = all.owners.begin(); owner != all.owners.end();) owner = owner->second == device ? all.owners.erase(owner) : std::next(owner);
    }
    if (destroyDevice) destroyDevice(device, allocator);
}

inline VKAPI_ATTR PFN_vkVoidFunction VKAPI_CALL DeviceProc(VkDevice device, const char* name);
inline VKAPI_ATTR PFN_vkVoidFunction VKAPI_CALL InstanceProc(VkInstance instance, const char* name);

// What the game is given for a function of the driver's loader: one of the above, or the function itself. [device] is the one it was asked for, null for the loader's own.
inline PFN_vkVoidFunction Wrap(const char* name, PFN_vkVoidFunction found, VkDevice device = VK_NULL_HANDLE) {
    if (!found || !name) return found;
    if (strcmp(name, "vkGetInstanceProcAddr") == 0) {
        if (found == reinterpret_cast<PFN_vkVoidFunction>(InstanceProc)) return found;
        std::lock_guard<std::mutex> lock(The().mutex);
        The().instanceProc = reinterpret_cast<PFN_vkGetInstanceProcAddr>(found);
        return reinterpret_cast<PFN_vkVoidFunction>(InstanceProc);
    }
#define GP_FENCE(text, member, mine)                                           \
    if (strcmp(name, text) == 0) {                                             \
        if (found == reinterpret_cast<PFN_vkVoidFunction>(mine)) return found; \
        std::lock_guard<std::mutex> lock(The().mutex);                         \
        The().real[device].member = reinterpret_cast<decltype(Real::member)>(found); \
        return reinterpret_cast<PFN_vkVoidFunction>(mine);                     \
    }
    GP_FENCE("vkGetDeviceProcAddr", deviceProc, DeviceProc)
    GP_FENCE("vkGetDeviceQueue", getQueue, GetQueue)
    GP_FENCE("vkGetDeviceQueue2", getQueue2, GetQueue2)
    GP_FENCE("vkQueueSubmit", submit, Submit)
    GP_FENCE("vkQueueSubmit2", submit2, Submit2)
    GP_FENCE("vkQueueSubmit2KHR", submit2, Submit2)
    GP_FENCE("vkQueueBindSparse", bindSparse, BindSparse)
    GP_FENCE("vkGetFenceStatus", status, Status)
    GP_FENCE("vkWaitForFences", wait, Wait)
    GP_FENCE("vkResetFences", reset, Reset)
    GP_FENCE("vkDestroyFence", destroy, Destroy)
    GP_FENCE("vkImportFenceFdKHR", importFd, ImportFd)
    GP_FENCE("vkGetFenceFdKHR", exportFd, ExportFd)
    GP_FENCE("vkQueueWaitIdle", queueIdle, QueueIdle)
    GP_FENCE("vkDeviceWaitIdle", deviceIdle, DeviceIdle)
    GP_FENCE("vkDestroyDevice", destroyDevice, DestroyDevice)
#undef GP_FENCE
    return found;
}

inline VKAPI_ATTR PFN_vkVoidFunction VKAPI_CALL DeviceProc(VkDevice device, const char* name) {
    return Wrap(name, For(device, &Real::deviceProc)(device, name), device);
}

inline VKAPI_ATTR PFN_vkVoidFunction VKAPI_CALL InstanceProc(VkInstance instance, const char* name) {
    PFN_vkGetInstanceProcAddr real;
    {
        std::lock_guard<std::mutex> lock(The().mutex);
        real = The().instanceProc;
    }
    return Wrap(name, real(instance, name));
}

}  // namespace fence
}  // namespace gpu
}  // namespace gp
