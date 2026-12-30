// The density map (foveation) of a game on another driver (gpu_driver.h), made on that driver.
//
// The runtime's map is written by the device's own driver, in a way Turnip does not read right. GamePort gives the game a map of its own in its place: full density in the
// middle of the image, less around (gpu_driver_rules.h). It is never used with the device's own driver. Measured with one Unreal game on a Pico 4 Ultra: the main pass went
// from 20.1 to 12.4 ms. The shape follows the foveation level, and the middle is the image's, not each eye's optical centre.
//
// When a map cannot be made or filled, the runtime's stays.
#pragma once

#include <dlfcn.h>
#include <stdlib.h>
#include <string.h>

#include <map>
#include <mutex>
#include <set>

#include <openxr/openxr.h>
#include <openxr/openxr_platform.h>
#include <vulkan/vulkan.h>

#include "gpu_driver_rules.h"
#include "gpu_fence.h"

namespace gp {
namespace gpu {
namespace density {

struct Map {
    VkImage image = VK_NULL_HANDLE;
    VkDeviceMemory memory = VK_NULL_HANDLE;
    uint32_t width = 0, height = 0, layers = 1;
    int level = 1;
};

struct Chain {
    XrSession session = XR_NULL_HANDLE;
    uint32_t layers = 1;
    int level = 1;  // 0 draws every pixel, 3 keeps the smallest sharp middle
    Map map;
};

struct Session {
    VkInstance instance = VK_NULL_HANDLE;
    VkPhysicalDevice physical = VK_NULL_HANDLE;
    VkDevice device = VK_NULL_HANDLE;
    uint32_t family = 0, index = 0;
    void* loader = nullptr;
};

struct All {
    std::mutex mutex;
    std::map<XrSession, Session> sessions;
    std::map<XrSwapchain, Chain> chains;
    std::map<XrFoveationProfileFB, int> levels;
};

inline All& The() {
    static All* all = new All;
    return *all;
}

// The loader's own functions, so that none of this work goes through the wrappers of gpu_fence.h.
struct Calls {
    const Session& session;
    PFN_vkGetDeviceProcAddr get;
    PFN_vkGetPhysicalDeviceMemoryProperties memory;
    explicit Calls(const Session& of) : session(of) {
        get = reinterpret_cast<PFN_vkGetDeviceProcAddr>(dlsym(of.loader, "vkGetDeviceProcAddr"));
        const auto instance = reinterpret_cast<PFN_vkGetInstanceProcAddr>(dlsym(of.loader, "vkGetInstanceProcAddr"));
        memory = instance ? reinterpret_cast<PFN_vkGetPhysicalDeviceMemoryProperties>(instance(of.instance, "vkGetPhysicalDeviceMemoryProperties")) : nullptr;
    }
    bool Ready() const { return get && memory; }
    template <class F> F Get(const char* name) const { return reinterpret_cast<F>(get(session.device, name)); }
    uint32_t HostType(uint32_t bits) const {
        VkPhysicalDeviceMemoryProperties all{};
        memory(session.physical, &all);
        const VkMemoryPropertyFlags want = VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT | VK_MEMORY_PROPERTY_HOST_COHERENT_BIT;
        for (uint32_t i = 0; i < all.memoryTypeCount; i++)
            if ((bits >> i & 1) && (all.memoryTypes[i].propertyFlags & want) == want) return i;
        return 0;
    }
};

// Writes the map's texels through a staging buffer, on the game's queue, and leaves the image ready to be read as a density map. What was made for it is freed.
inline bool Fill(const Calls& vk, const Map& map) {
    __android_log_print(ANDROID_LOG_INFO, "GPXR", "density map %ux%u written at foveation level %d", map.width, map.height, map.level);
    const VkDevice device = vk.session.device;
    const VkDeviceSize layer = static_cast<VkDeviceSize>(map.width) * map.height * 2;
    VkBuffer buffer = VK_NULL_HANDLE;
    VkDeviceMemory staging = VK_NULL_HANDLE;
    VkCommandPool pool = VK_NULL_HANDLE;
    VkFence fence = VK_NULL_HANDLE;
    bool filled = false;
    do {
        VkBufferCreateInfo buffers{VK_STRUCTURE_TYPE_BUFFER_CREATE_INFO};
        buffers.size = layer * map.layers;
        buffers.usage = VK_BUFFER_USAGE_TRANSFER_SRC_BIT;
        if (vk.Get<PFN_vkCreateBuffer>("vkCreateBuffer")(device, &buffers, nullptr, &buffer) != VK_SUCCESS) break;
        VkMemoryRequirements needs{};
        vk.Get<PFN_vkGetBufferMemoryRequirements>("vkGetBufferMemoryRequirements")(device, buffer, &needs);
        VkMemoryAllocateInfo allocation{VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO, nullptr, needs.size, vk.HostType(needs.memoryTypeBits)};
        if (vk.Get<PFN_vkAllocateMemory>("vkAllocateMemory")(device, &allocation, nullptr, &staging) != VK_SUCCESS) break;
        void* to = nullptr;
        if (vk.Get<PFN_vkBindBufferMemory>("vkBindBufferMemory")(device, buffer, staging, 0) != VK_SUCCESS) break;
        if (vk.Get<PFN_vkMapMemory>("vkMapMemory")(device, staging, 0, VK_WHOLE_SIZE, 0, &to) != VK_SUCCESS) break;
        uint8_t* texel = static_cast<uint8_t*>(to);
        for (uint32_t i = 0; i < map.layers; i++)
            for (uint32_t y = 0; y < map.height; y++)
                for (uint32_t x = 0; x < map.width; x++, texel += 2) texel[0] = texel[1] = DensityAt(x, y, map.width, map.height, map.level);

        VkCommandPoolCreateInfo pools{VK_STRUCTURE_TYPE_COMMAND_POOL_CREATE_INFO};
        pools.queueFamilyIndex = vk.session.family;
        if (vk.Get<PFN_vkCreateCommandPool>("vkCreateCommandPool")(device, &pools, nullptr, &pool) != VK_SUCCESS) break;
        VkCommandBufferAllocateInfo buffersOf{VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO, nullptr, pool, VK_COMMAND_BUFFER_LEVEL_PRIMARY, 1};
        VkCommandBuffer commands = VK_NULL_HANDLE;
        if (vk.Get<PFN_vkAllocateCommandBuffers>("vkAllocateCommandBuffers")(device, &buffersOf, &commands) != VK_SUCCESS) break;
        VkCommandBufferBeginInfo begin{VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO};
        begin.flags = VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT;
        if (vk.Get<PFN_vkBeginCommandBuffer>("vkBeginCommandBuffer")(commands, &begin) != VK_SUCCESS) break;
        const auto barrier = vk.Get<PFN_vkCmdPipelineBarrier>("vkCmdPipelineBarrier");
        VkImageMemoryBarrier change{VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER};
        change.srcQueueFamilyIndex = change.dstQueueFamilyIndex = VK_QUEUE_FAMILY_IGNORED;
        change.image = map.image;
        change.subresourceRange = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, map.layers};
        // What was there is thrown away; the game's earlier reads of it end first.
        change.oldLayout = VK_IMAGE_LAYOUT_UNDEFINED;
        change.newLayout = VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL;
        change.dstAccessMask = VK_ACCESS_TRANSFER_WRITE_BIT;
        barrier(commands, VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT, 0, 0, nullptr, 0, nullptr, 1, &change);
        VkBufferImageCopy copy{};
        copy.imageSubresource = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, map.layers};
        copy.imageExtent = {map.width, map.height, 1};
        vk.Get<PFN_vkCmdCopyBufferToImage>("vkCmdCopyBufferToImage")(commands, buffer, map.image, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 1, &copy);
        change.oldLayout = VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL;
        change.newLayout = VK_IMAGE_LAYOUT_FRAGMENT_DENSITY_MAP_OPTIMAL_EXT;
        change.srcAccessMask = VK_ACCESS_TRANSFER_WRITE_BIT;
        change.dstAccessMask = VK_ACCESS_MEMORY_READ_BIT;
        barrier(commands, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, 0, 0, nullptr, 0, nullptr, 1, &change);
        if (vk.Get<PFN_vkEndCommandBuffer>("vkEndCommandBuffer")(commands) != VK_SUCCESS) break;

        const VkFenceCreateInfo fences{VK_STRUCTURE_TYPE_FENCE_CREATE_INFO};
        if (vk.Get<PFN_vkCreateFence>("vkCreateFence")(device, &fences, nullptr, &fence) != VK_SUCCESS) break;
        VkQueue queue = VK_NULL_HANDLE;
        vk.Get<PFN_vkGetDeviceQueue>("vkGetDeviceQueue")(device, vk.session.family, vk.session.index, &queue);
        VkSubmitInfo submit{VK_STRUCTURE_TYPE_SUBMIT_INFO};
        submit.commandBufferCount = 1;
        submit.pCommandBuffers = &commands;
        {
            std::lock_guard<std::mutex> own(fence::QueueLock());
            if (vk.Get<PFN_vkQueueSubmit>("vkQueueSubmit")(queue, 1, &submit, fence) != VK_SUCCESS) break;
        }
        filled = vk.Get<PFN_vkWaitForFences>("vkWaitForFences")(device, 1, &fence, VK_TRUE, UINT64_MAX) == VK_SUCCESS;
    } while (false);
    if (fence) vk.Get<PFN_vkDestroyFence>("vkDestroyFence")(device, fence, nullptr);
    if (pool) vk.Get<PFN_vkDestroyCommandPool>("vkDestroyCommandPool")(device, pool, nullptr);
    if (buffer) vk.Get<PFN_vkDestroyBuffer>("vkDestroyBuffer")(device, buffer, nullptr);
    if (staging) vk.Get<PFN_vkFreeMemory>("vkFreeMemory")(device, staging, nullptr);
    return filled;
}

inline void Free(const Calls& vk, Map& map) {
    if (map.image) vk.Get<PFN_vkDestroyImage>("vkDestroyImage")(vk.session.device, map.image, nullptr);
    if (map.memory) vk.Get<PFN_vkFreeMemory>("vkFreeMemory")(vk.session.device, map.memory, nullptr);
    map = Map{};
}

inline bool Make(const Calls& vk, Map& map) {
    const VkDevice device = vk.session.device;
    const VkImageCreateInfo images{VK_STRUCTURE_TYPE_IMAGE_CREATE_INFO, nullptr, 0, VK_IMAGE_TYPE_2D, VK_FORMAT_R8G8_UNORM, {map.width, map.height, 1}, 1, map.layers,
                                   VK_SAMPLE_COUNT_1_BIT, VK_IMAGE_TILING_OPTIMAL, VK_IMAGE_USAGE_FRAGMENT_DENSITY_MAP_BIT_EXT | VK_IMAGE_USAGE_TRANSFER_DST_BIT,
                                   VK_SHARING_MODE_EXCLUSIVE, 0, nullptr, VK_IMAGE_LAYOUT_UNDEFINED};
    if (vk.Get<PFN_vkCreateImage>("vkCreateImage")(device, &images, nullptr, &map.image) != VK_SUCCESS) return false;
    VkMemoryRequirements needs{};
    vk.Get<PFN_vkGetImageMemoryRequirements>("vkGetImageMemoryRequirements")(device, map.image, &needs);
    const VkMemoryAllocateInfo allocation{VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO, nullptr, needs.size, vk.HostType(needs.memoryTypeBits)};
    return vk.Get<PFN_vkAllocateMemory>("vkAllocateMemory")(device, &allocation, nullptr, &map.memory) == VK_SUCCESS &&
           vk.Get<PFN_vkBindImageMemory>("vkBindImageMemory")(device, map.image, map.memory, 0) == VK_SUCCESS && Fill(vk, map);
}

inline void Bound(XrSession session, const XrGraphicsBindingVulkanKHR& binding, void* loader) {
    std::lock_guard<std::mutex> lock(The().mutex);
    The().sessions[session] = {binding.instance, binding.physicalDevice, binding.device, binding.queueFamilyIndex, binding.queueIndex, loader};
}

// The player's foveation (GAMEPORT_XR_FOVEATION), else [asked]: it holds from the first map, as a game may never give its swapchain a profile again.
inline int Chosen(int asked) {
    const char* said = getenv("GAMEPORT_XR_FOVEATION");
    if (!said || said[0] < '0' || said[0] > '9') return asked;
    const int value = atoi(said);
    return value <= 3 || (value >= 10 && value <= 100) ? value : asked;
}

inline void Swapchain(XrSwapchain swapchain, XrSession session, uint32_t layers) {
    std::lock_guard<std::mutex> lock(The().mutex);
    Chain chain;
    chain.session = session;
    chain.layers = layers ? layers : 1;
    The().chains[swapchain] = chain;
}

// The map to give the game in place of the runtime's, null to keep the runtime's.
inline VkImage ImageFor(XrSwapchain swapchain, uint32_t width, uint32_t height) {
    All& all = The();
    std::lock_guard<std::mutex> lock(all.mutex);
    const auto chain = all.chains.find(swapchain);
    if (chain == all.chains.end() || !width || !height) return VK_NULL_HANDLE;
    Map& map = chain->second.map;
    if (map.image) return map.width == width && map.height == height ? map.image : VK_NULL_HANDLE;
    const auto session = all.sessions.find(chain->second.session);
    if (session == all.sessions.end() || !session->second.loader) return VK_NULL_HANDLE;
    const Calls vk(session->second);
    if (!vk.Ready()) return VK_NULL_HANDLE;
    map.width = width;
    map.height = height;
    map.layers = chain->second.layers;
    map.level = Chosen(chain->second.level);
    if (!Make(vk, map)) Free(vk, map);
    return map.image;
}

inline void Profile(XrFoveationProfileFB profile, int level) {
    std::lock_guard<std::mutex> lock(The().mutex);
    The().levels[profile] = level;
}

inline void ForgetProfile(XrFoveationProfileFB profile) {
    std::lock_guard<std::mutex> lock(The().mutex);
    The().levels.erase(profile);
}

// The game gave a swapchain a foveation: the map is written again only when the level changes.
inline void Update(XrSwapchain swapchain, XrFoveationProfileFB profile) {
    All& all = The();
    std::lock_guard<std::mutex> lock(all.mutex);
    const auto chain = all.chains.find(swapchain);
    if (chain == all.chains.end()) return;
    const auto found = all.levels.find(profile);
    chain->second.level = Chosen(found == all.levels.end() ? 1 : found->second);
    Map& map = chain->second.map;
    const auto session = all.sessions.find(chain->second.session);
    if (!map.image || map.level == chain->second.level || session == all.sessions.end()) return;
    map.level = chain->second.level;
    const Calls vk(session->second);
    if (vk.Ready()) Fill(vk, map);
}

// The game must be done with a swapchain's images when it destroys it; the wait makes sure of the map. The lock of the module is held by the caller.
inline void Release(Chain& chain) {
    const auto session = The().sessions.find(chain.session);
    if (!chain.map.image || session == The().sessions.end()) return;
    const Calls vk(session->second);
    if (!vk.Ready()) return;
    {
        std::lock_guard<std::mutex> own(fence::QueueLock());
        vk.Get<PFN_vkDeviceWaitIdle>("vkDeviceWaitIdle")(vk.session.device);
    }
    Free(vk, chain.map);
}

inline void Forget(XrSwapchain swapchain) {
    All& all = The();
    std::lock_guard<std::mutex> lock(all.mutex);
    const auto chain = all.chains.find(swapchain);
    if (chain == all.chains.end()) return;
    Release(chain->second);
    all.chains.erase(chain);
}

inline void ForgetSession(XrSession session) {
    All& all = The();
    std::lock_guard<std::mutex> lock(all.mutex);
    for (auto chain = all.chains.begin(); chain != all.chains.end();) {
        if (chain->second.session != session) {
            ++chain;
            continue;
        }
        Release(chain->second);
        chain = all.chains.erase(chain);
    }
    all.sessions.erase(session);
    all.levels.clear();
}

}  // namespace density
}  // namespace gpu
}  // namespace gp
