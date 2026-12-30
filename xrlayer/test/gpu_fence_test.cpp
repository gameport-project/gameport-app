// "Is the GPU done?" answered without waiting (../gpu_fence.h), against a fake driver whose fences are signalled by the test.
#undef NDEBUG
#include <assert.h>
#include <stdio.h>

#include <atomic>
#include <chrono>

#include "../gpu_fence.h"

using namespace std::chrono_literals;

namespace {
std::atomic<bool> signalled[8];
std::atomic<int> asked{0}, waited{0}, resets{0}, exported{0}, second{0};

VkFence Fence(int i) { return (VkFence)(uintptr_t)(i + 1); }
int At(VkFence f) { return (int)(uintptr_t)f - 1; }
VkDevice DeviceNumber(int i) { return (VkDevice)(uintptr_t)(100 + i); }

void Until(int i) {
    while (!signalled[i]) std::this_thread::sleep_for(1ms);
}

VkResult VKAPI_CALL FakeStatus(VkDevice, VkFence) { asked++; return VK_SUCCESS; }
VkResult VKAPI_CALL FakeStatus2(VkDevice, VkFence) { second++; return VK_SUCCESS; }
VkResult VKAPI_CALL FakeWait(VkDevice, uint32_t n, const VkFence* f, VkBool32, uint64_t ns) {
    if (ns != UINT64_MAX) waited++;
    else
        for (uint32_t i = 0; i < n; i++) Until(At(f[i]));
    return VK_SUCCESS;
}
VkResult VKAPI_CALL FakeSubmit(VkQueue, uint32_t, const VkSubmitInfo*, VkFence) { return VK_SUCCESS; }
VkResult VKAPI_CALL FakeReset(VkDevice, uint32_t, const VkFence*) { resets++; return VK_SUCCESS; }
void VKAPI_CALL FakeDestroy(VkDevice, VkFence, const VkAllocationCallbacks*) {}
VkResult VKAPI_CALL FakeExport(VkDevice, const VkFenceGetFdInfoKHR*, int*) { exported++; return VK_SUCCESS; }
VkResult VKAPI_CALL FakeQueueIdle(VkQueue) { return VK_SUCCESS; }
void VKAPI_CALL FakeDestroyDevice(VkDevice, const VkAllocationCallbacks*) {}
void VKAPI_CALL FakeGetQueue(VkDevice device, uint32_t, uint32_t index, VkQueue* q) { *q = (VkQueue)(uintptr_t)((uintptr_t)device * 10 + index); }

template <class T>
T Given(const char* name, T fake, VkDevice device = VK_NULL_HANDLE) {
    return reinterpret_cast<T>(gp::gpu::fence::Wrap(name, reinterpret_cast<PFN_vkVoidFunction>(fake), device));
}
}  // namespace

int main() {
    auto status = Given("vkGetFenceStatus", &FakeStatus);
    auto wait = Given("vkWaitForFences", &FakeWait);
    auto submit = Given("vkQueueSubmit", &FakeSubmit);
    auto reset = Given("vkResetFences", &FakeReset);
    Given("vkDestroyFence", &FakeDestroy);
    auto exportFd = Given("vkGetFenceFdKHR", &FakeExport);
    auto queueIdle = Given("vkQueueWaitIdle", &FakeQueueIdle);
    auto destroyDevice = Given("vkDestroyDevice", &FakeDestroyDevice);
    auto getQueue = Given("vkGetDeviceQueue", &FakeGetQueue);
    assert(status != &FakeStatus && submit != &FakeSubmit);
    const VkDevice device = DeviceNumber(0);
    VkQueue first = VK_NULL_HANDLE, other = VK_NULL_HANDLE;
    getQueue(device, 0, 0, &first);
    getQueue(device, 0, 1, &other);

    // A fence not seen submitted is the driver's to answer.
    assert(status(device, Fence(0)) == VK_SUCCESS && asked == 1);
    submit((VkQueue)(uintptr_t)999999, 0, nullptr, Fence(0));
    assert(status(device, Fence(0)) == VK_SUCCESS && asked == 2);

    // Submitted ones are answered at once, waits of no time and for any one included, without the driver.
    const VkFence a = Fence(1), b = Fence(2), c = Fence(3);
    submit(first, 0, nullptr, a);
    submit(first, 0, nullptr, b);
    submit(other, 0, nullptr, c);
    const VkFence both[] = {a, c};
    assert(status(device, a) == VK_NOT_READY && asked == 2);
    assert(wait(device, 2, both, VK_FALSE, 0) == VK_TIMEOUT);
    assert(wait(device, 1, &a, VK_TRUE, 1000000) == VK_TIMEOUT);

    // One queue does not hold back another's answers.
    signalled[3] = true;
    assert(wait(device, 2, both, VK_FALSE, UINT64_MAX) == VK_SUCCESS && waited == 0);
    assert(status(device, c) == VK_SUCCESS && status(device, a) == VK_NOT_READY);

    // Reset waits for the helper to let go, then the fence is the driver's again.
    std::atomic<bool> given{false};
    std::thread resetting([&] { reset(device, 1, &a); given = true; });
    std::this_thread::sleep_for(20ms);
    assert(!given && resets == 0);
    signalled[1] = true;
    resetting.join();
    assert(resets == 1 && status(device, a) == VK_SUCCESS && asked == 3);

    // After a queue is idle every fence of it reads signalled.
    signalled[2] = true;
    assert(queueIdle(first) == VK_SUCCESS && status(device, b) == VK_SUCCESS && asked == 3);

    // An export forgets the fence.
    int fd = 0;
    VkFenceGetFdInfoKHR info{};
    info.fence = c;
    exportFd(device, &info, &fd);
    assert(exported == 1 && status(device, c) == VK_SUCCESS && asked == 4);

    // A second device keeps its own functions and fences.
    const VkDevice next = DeviceNumber(1);
    auto status2 = Given("vkGetFenceStatus", &FakeStatus2, next);
    status2(next, Fence(4));
    status(device, Fence(4));
    assert(second == 1 && asked == 5);

    // Destroying a device ends its helpers once they are done.
    submit(first, 0, nullptr, Fence(5));
    std::thread later([] { std::this_thread::sleep_for(20ms); signalled[5] = true; });
    destroyDevice(device, nullptr);
    assert(signalled[5] && status(device, Fence(5)) == VK_SUCCESS && asked == 6);
    later.join();
    puts("gpu_fence ok");
    return 0;
}
