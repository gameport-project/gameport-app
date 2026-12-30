// GamePort's own sharpening of the game's image: FidelityFX RCAS, the sharpening half of AMD's FSR 1 (MIT license), run on the Vulkan queue the game renders with. Used on a Pico only, whose
// compositor's sharpening cannot be seen. Only the centre of each eye's view is sharpened (an ellipse that fades out), the part the lenses show crisp: the whole image cost too much.
//
// When the game releases a swapchain image (xrReleaseSwapchainImage) the layer copies it to a scratch image of its own, then draws it back over the image through the RCAS
// shader (a full screen triangle, one per array layer). The image goes back to the runtime in the layout the runtime expects (color attachment). Nothing here touches a game
// that does not use Vulkan, a format it does not know, or a swapchain that cannot be read back: those frames go out as the game made them. A failure of any Vulkan call turns the
// whole thing off for the rest of the session (the game goes on, unsharpened) and says so in the log.
//
// Needs <vulkan/vulkan.h> and <openxr/openxr.h> (with XR_USE_GRAPHICS_API_VULKAN) included before this file.
#pragma once

#include <dlfcn.h>
#include <math.h>
#include <stdlib.h>
#include <string.h>

#include <algorithm>
#include <atomic>
#include <chrono>
#include <deque>
#include <map>
#include <mutex>
#include <vector>

#include "fsr_shaders.h"

namespace gp {

class FsrPass {
public:
    // How much of the work is done, to find which step costs (test file, "stage="): an empty submission, the layout changes, the copy too, or everything.
    enum Stage { kSubmitOnly = 1, kBarriers = 2, kCopy = 3, kAll = 4 };
    std::atomic<int> stage{kAll};

    // A part of the image to sharpen: the array layer, the rectangle (pixels) and the centre of the view in it.
    struct Area {
        uint32_t layer;
        int32_t x, y;
        uint32_t width, height;
        float centreX, centreY, halfX, halfY;
    };

    // Called once the session exists, with the Vulkan binding the game gave. Returns whether the pass can run.
    bool Attach(const XrGraphicsBindingVulkanKHR& binding, void* loader = nullptr) {
        std::lock_guard<std::mutex> lock(mutex_);
        ReleaseAll();
        failed_ = false;
        device_ = binding.device;
        physical_ = binding.physicalDevice;
        queueFamily_ = binding.queueFamilyIndex;
        // The loader the game's device was made with, when it is not the system's (gpu_driver.h).
        void* vulkan = loader;
        if (!vulkan) vulkan = dlopen("libvulkan.so", RTLD_NOW | RTLD_NOLOAD);
        if (!vulkan) vulkan = dlopen("libvulkan.so", RTLD_NOW);
        if (!vulkan) { Fail("no libvulkan"); return false; }
        auto getInstanceProc = reinterpret_cast<PFN_vkGetInstanceProcAddr>(dlsym(vulkan, "vkGetInstanceProcAddr"));
        if (!getInstanceProc) { Fail("no vkGetInstanceProcAddr"); return false; }
        auto getDeviceProc = reinterpret_cast<PFN_vkGetDeviceProcAddr>(getInstanceProc(binding.instance, "vkGetDeviceProcAddr"));
        getPhysicalMemory_ = reinterpret_cast<PFN_vkGetPhysicalDeviceMemoryProperties>(getInstanceProc(binding.instance, "vkGetPhysicalDeviceMemoryProperties"));
        if (!getDeviceProc || !getPhysicalMemory_) { Fail("no device proc address"); return false; }
#define GP_FSR_LOAD(name) name##_ = reinterpret_cast<PFN_##name>(getDeviceProc(device_, #name)); if (!name##_) { Fail("missing " #name); return false; }
        GP_FSR_LOAD(vkGetDeviceQueue) GP_FSR_LOAD(vkQueueSubmit)
        GP_FSR_LOAD(vkCreateImage) GP_FSR_LOAD(vkDestroyImage) GP_FSR_LOAD(vkGetImageMemoryRequirements)
        GP_FSR_LOAD(vkAllocateMemory) GP_FSR_LOAD(vkFreeMemory) GP_FSR_LOAD(vkBindImageMemory)
        GP_FSR_LOAD(vkCreateImageView) GP_FSR_LOAD(vkDestroyImageView)
        GP_FSR_LOAD(vkCreateRenderPass) GP_FSR_LOAD(vkDestroyRenderPass)
        GP_FSR_LOAD(vkCreateFramebuffer) GP_FSR_LOAD(vkDestroyFramebuffer)
        GP_FSR_LOAD(vkCreateShaderModule) GP_FSR_LOAD(vkDestroyShaderModule)
        GP_FSR_LOAD(vkCreateDescriptorSetLayout) GP_FSR_LOAD(vkDestroyDescriptorSetLayout)
        GP_FSR_LOAD(vkCreatePipelineLayout) GP_FSR_LOAD(vkDestroyPipelineLayout)
        GP_FSR_LOAD(vkCreateGraphicsPipelines) GP_FSR_LOAD(vkDestroyPipeline)
        GP_FSR_LOAD(vkCreateSampler) GP_FSR_LOAD(vkDestroySampler)
        GP_FSR_LOAD(vkCreateDescriptorPool) GP_FSR_LOAD(vkDestroyDescriptorPool)
        GP_FSR_LOAD(vkAllocateDescriptorSets) GP_FSR_LOAD(vkUpdateDescriptorSets)
        GP_FSR_LOAD(vkCreateCommandPool) GP_FSR_LOAD(vkDestroyCommandPool)
        GP_FSR_LOAD(vkAllocateCommandBuffers) GP_FSR_LOAD(vkFreeCommandBuffers) GP_FSR_LOAD(vkBeginCommandBuffer) GP_FSR_LOAD(vkEndCommandBuffer)
        GP_FSR_LOAD(vkResetCommandBuffer)
        GP_FSR_LOAD(vkCmdPipelineBarrier) GP_FSR_LOAD(vkCmdCopyImage)
        GP_FSR_LOAD(vkCmdBeginRenderPass) GP_FSR_LOAD(vkCmdEndRenderPass)
        GP_FSR_LOAD(vkCmdBindPipeline) GP_FSR_LOAD(vkCmdBindDescriptorSets) GP_FSR_LOAD(vkCmdPushConstants)
        GP_FSR_LOAD(vkCmdSetViewport) GP_FSR_LOAD(vkCmdSetScissor) GP_FSR_LOAD(vkCmdDraw)
        GP_FSR_LOAD(vkGetFenceStatus) GP_FSR_LOAD(vkCreateFence) GP_FSR_LOAD(vkDestroyFence) GP_FSR_LOAD(vkWaitForFences) GP_FSR_LOAD(vkResetFences)
#undef GP_FSR_LOAD
        vkGetDeviceQueue_(device_, queueFamily_, binding.queueIndex, &queue_);
        if (!queue_) { Fail("no queue"); return false; }
        attached_ = true;
        return true;
    }

    bool Attached() const { return attached_ && !failed_; }

    // Whether the pass turned itself off after a Vulkan error.
    bool Failed() const { return failed_; }

    // Whether the pass can work on this swapchain: a color image it knows how to read back, with its images seen.
    bool CanSharpen(XrSwapchain handle) {
        std::lock_guard<std::mutex> lock(mutex_);
        auto found = swaps_.find(handle);
        return attached_ && !failed_ && found != swaps_.end() && found->second.eligible && !found->second.images.empty();
    }

    // The session is going away: everything made for it goes.
    void Detach() {
        std::lock_guard<std::mutex> lock(mutex_);
        ReleaseAll();
        attached_ = false;
    }

    // A swapchain was made: kept when it is a color image the pass can read back (the usage includes color attachment and transfer source).
    void NoteSwapchain(XrSwapchain handle, const XrSwapchainCreateInfo& info) {
        std::lock_guard<std::mutex> lock(mutex_);
        if (!attached_) return;
        Swap swap;
        swap.format = (VkFormat)info.format;
        swap.width = info.width;
        swap.height = info.height;
        swap.layers = info.arraySize > 0 ? info.arraySize : 1;
        bool subsampled = false;
        for (const auto* link = reinterpret_cast<const XrBaseInStructure*>(info.next); link; link = link->next) {
            if (link->type == XR_TYPE_VULKAN_SWAPCHAIN_CREATE_INFO_META) {
                subsampled = (reinterpret_cast<const XrVulkanSwapchainCreateInfoMETA*>(link)->additionalCreateFlags & VK_IMAGE_CREATE_SUBSAMPLED_BIT_EXT) != 0;
            }
        }
        const char* refused = nullptr;
        if (info.usageFlags & XR_SWAPCHAIN_USAGE_DEPTH_STENCIL_ATTACHMENT_BIT) refused = "depth";
        else if (!(info.usageFlags & XR_SWAPCHAIN_USAGE_COLOR_ATTACHMENT_BIT)) refused = "not a color attachment";
        else if (!(info.usageFlags & XR_SWAPCHAIN_USAGE_TRANSFER_SRC_BIT)) refused = "cannot be read back";
        else if (info.createFlags & XR_SWAPCHAIN_CREATE_PROTECTED_CONTENT_BIT) refused = "protected content";
        else if (info.sampleCount != 1 || info.faceCount != 1 || info.mipCount != 1) refused = "multisampled, cube or mipmapped";
        else if (!Supported(swap.format)) refused = "format not handled";
        else if (subsampled) refused = "subsampled image";
        swap.eligible = refused == nullptr;
        __android_log_print(ANDROID_LOG_INFO, "GPXR", "FSR: swapchain %p %ux%u x%u format %d usage 0x%llx: %s", (void*)handle, swap.width, swap.height, swap.layers, (int)swap.format,
                            (unsigned long long)info.usageFlags, refused ? refused : "can be sharpened");
        swaps_[handle] = std::move(swap);
    }

    void NoteImages(XrSwapchain handle, const XrSwapchainImageVulkanKHR* images, uint32_t count) {
        std::lock_guard<std::mutex> lock(mutex_);
        auto found = swaps_.find(handle);
        if (found == swaps_.end() || !images) return;
        found->second.images.clear();
        for (uint32_t i = 0; i < count; i++) found->second.images.push_back(images[i].image);
    }

    void NoteAcquire(XrSwapchain handle, uint32_t index) {
        std::lock_guard<std::mutex> lock(mutex_);
        auto found = swaps_.find(handle);
        if (found != swaps_.end()) found->second.acquired.push_back(index);
    }

    void Forget(XrSwapchain handle) {
        std::lock_guard<std::mutex> lock(mutex_);
        auto found = swaps_.find(handle);
        if (found == swaps_.end()) return;
        // Objects whose work did not finish are left as they are: destroying them would be worse than losing their memory.
        if (WaitAll()) DestroySwap(found->second);
        swaps_.erase(found);
    }

    // The game is about to release the oldest image it acquired: sharpen it in place when asked to. strength is 0 to 1.
    bool Sharpen(XrSwapchain handle, float strength, const std::vector<Area>& asked) {
        std::lock_guard<std::mutex> lock(mutex_);
        auto found = swaps_.find(handle);
        if (found == swaps_.end() || found->second.acquired.empty()) return false;
        Swap& swap = found->second;
        const size_t index = swap.acquired.front();
        swap.acquired.pop_front();
        if (!attached_ || failed_ || strength <= 0.0f || !swap.eligible || index >= swap.images.size()) return false;
        // Each area held within the image; the rectangle is what is copied and drawn.
        std::vector<Area> areas;
        for (Area area : asked) {
            if (area.layer >= swap.layers) continue;
            const int32_t x0 = area.x < 0 ? 0 : area.x, y0 = area.y < 0 ? 0 : area.y;
            const int64_t x1 = std::min<int64_t>((int64_t)area.x + area.width, swap.width), y1 = std::min<int64_t>((int64_t)area.y + area.height, swap.height);
            if (x1 <= x0 || y1 <= y0) continue;
            area.x = x0;
            area.y = y0;
            area.width = (uint32_t)(x1 - x0);
            area.height = (uint32_t)(y1 - y0);
            areas.push_back(area);
        }
        if (areas.empty()) return false;
        if (!EnsureShared(swap.format) || !EnsureSwap(swap)) return false;
        const int wanted = stage.load();
        PerImage& per = swap.perImage[index];
        // Never waited for on the game's thread: while the image's last work is still running, this image goes out as the game made it.
        if (per.submitted) {
            if (vkGetFenceStatus_(device_, per.fence) != VK_SUCCESS) { skipped_++; return false; }
            vkResetFences_(device_, 1, &per.fence);
            per.submitted = false;
        }
        if (!EnsureImageViews(swap, index) || !EnsureCommands(per)) return false;
        const auto waited = std::chrono::steady_clock::now();
        // Writing the commands costs some games dearly (Moss II on a Pico: 40 ms each time), so they are written once for each image and only again when what they do changes.
        // A game that changes its image's size all the time (dynamic resolution) gets no burst of writing: an image written less than two seconds ago keeps what it has.
        const bool changed = !per.recorded || per.strength != strength || per.stage != wanted || !Same(per.areas, areas);
        if (changed && (!per.recorded || waited - per.recordedAt >= std::chrono::seconds(2))) {
            if (!Record(swap, index, per.command, areas, strength, wanted)) return false;
            per.recorded = true;
            per.recordedAt = waited;
            per.strength = strength;
            per.stage = wanted;
            per.areas = areas;
            recorded_++;
        }
        const auto written = std::chrono::steady_clock::now();
        VkSubmitInfo submit{VK_STRUCTURE_TYPE_SUBMIT_INFO};
        submit.commandBufferCount = 1;
        submit.pCommandBuffers = &per.command;
        const VkResult result = vkQueueSubmit_(queue_, 1, &submit, per.fence);
        const auto sent = std::chrono::steady_clock::now();
        if (result != VK_SUCCESS) { Fail("vkQueueSubmit", (int)result); return false; }
        per.submitted = true;
        const auto ms = [](auto from, auto to) { return std::chrono::duration<float, std::milli>(to - from).count(); };
        sumRecord_ += ms(waited, written);
        sumSubmit_ += ms(written, sent);
        worstRecord_ = std::max(worstRecord_, ms(waited, written));
        // Said for the first frame, then every five seconds while it runs: proof that the pass goes on, and what it takes.
        frames_++;
        const auto now = std::chrono::steady_clock::now();
        if (now - toldAt_ >= std::chrono::seconds(5)) {
            toldAt_ = now;
            __android_log_print(ANDROID_LOG_INFO, "GPXR", "FSR: %llu image(s) sharpened, swapchain %p %ux%u x%u, strength %.2f, stage %d; per image: writing %.2f ms (worst %.2f, written %llu time(s)), sending %.2f ms, %llu left as they were",
                                (unsigned long long)frames_, (void*)handle, swap.width, swap.height, swap.layers, strength, wanted, sumRecord_ / frames_, worstRecord_,
                                (unsigned long long)recorded_, sumSubmit_ / frames_, (unsigned long long)skipped_);
            frames_ = recorded_ = skipped_ = 0;
            sumRecord_ = sumSubmit_ = worstRecord_ = 0.0f;
        }
        return true;
    }

private:
    struct Swap;
    struct PerImage {
        std::vector<VkImageView> views;
        std::vector<VkFramebuffer> framebuffers;
        VkCommandBuffer command = VK_NULL_HANDLE;  // freed with the pool
        VkFence fence = VK_NULL_HANDLE;
        bool submitted = false;
        bool recorded = false;
        std::chrono::steady_clock::time_point recordedAt{};
        float strength = 0.0f;
        int stage = 0;
        std::vector<Area> areas;
    };

    // Whether what is written for [a] still does for [b]: small moves of the rectangle (a few tens of pixels) do not show at the faded edge.
    static bool Same(const std::vector<Area>& a, const std::vector<Area>& b) {
        constexpr int32_t kClose = 64;
        if (a.size() != b.size()) return false;
        for (size_t i = 0; i < a.size(); i++) {
            if (a[i].layer != b[i].layer || abs(a[i].x - b[i].x) > kClose || abs(a[i].y - b[i].y) > kClose || abs((int32_t)a[i].width - (int32_t)b[i].width) > kClose ||
                abs((int32_t)a[i].height - (int32_t)b[i].height) > kClose) return false;
            if (fabsf(a[i].centreX - b[i].centreX) > kClose / 2 || fabsf(a[i].centreY - b[i].centreY) > kClose / 2) return false;
        }
        return true;
    }

    bool EnsureCommands(PerImage& per) {
        if (per.command) return true;
        VkCommandBufferAllocateInfo allocate{VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO};
        allocate.commandPool = commandPool_;
        allocate.level = VK_COMMAND_BUFFER_LEVEL_PRIMARY;
        allocate.commandBufferCount = 1;
        VkResult r = vkAllocateCommandBuffers_(device_, &allocate, &per.command);
        if (r != VK_SUCCESS) { per.command = VK_NULL_HANDLE; Fail("vkAllocateCommandBuffers", (int)r); return false; }
        VkFenceCreateInfo fence{VK_STRUCTURE_TYPE_FENCE_CREATE_INFO};
        r = vkCreateFence_(device_, &fence, nullptr, &per.fence);
        if (r != VK_SUCCESS) { Fail("vkCreateFence", (int)r); return false; }
        return true;
    }

    bool Record(Swap& swap, size_t index, VkCommandBuffer cmd, const std::vector<Area>& areas, float strength, int wanted) {
        vkResetCommandBuffer_(cmd, 0);
        VkCommandBufferBeginInfo begin{VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO};
        if (vkBeginCommandBuffer_(cmd, &begin) != VK_SUCCESS) { Fail("vkBeginCommandBuffer"); return false; }
        const VkImage image = swap.images[index];
        const VkImageSubresourceRange all{VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, swap.layers};
        // The game left the image as a color attachment. It becomes the copy's source; the scratch image takes the copy.
        VkImageMemoryBarrier toCopy[2]{};
        toCopy[0].sType = VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER;
        toCopy[0].srcAccessMask = VK_ACCESS_MEMORY_WRITE_BIT;
        toCopy[0].dstAccessMask = VK_ACCESS_TRANSFER_READ_BIT;
        toCopy[0].oldLayout = VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL;
        toCopy[0].newLayout = VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL;
        toCopy[0].srcQueueFamilyIndex = toCopy[0].dstQueueFamilyIndex = VK_QUEUE_FAMILY_IGNORED;
        toCopy[0].image = image;
        toCopy[0].subresourceRange = all;
        toCopy[1] = toCopy[0];
        toCopy[1].srcAccessMask = VK_ACCESS_SHADER_READ_BIT;
        toCopy[1].dstAccessMask = VK_ACCESS_TRANSFER_WRITE_BIT;
        toCopy[1].oldLayout = VK_IMAGE_LAYOUT_UNDEFINED;
        toCopy[1].newLayout = VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL;
        toCopy[1].image = swap.scratch;
        if (wanted >= kBarriers) vkCmdPipelineBarrier_(cmd, VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT, 0, 0, nullptr, 0, nullptr, 2, toCopy);
        std::vector<VkImageCopy> regions;
        for (const Area& area : areas) {
            // One pixel wider than what is drawn: the filter reads its neighbours.
            const int32_t x0 = area.x > 0 ? area.x - 1 : 0, y0 = area.y > 0 ? area.y - 1 : 0;
            const uint32_t x1 = std::min<uint32_t>((uint32_t)area.x + area.width + 1, swap.width), y1 = std::min<uint32_t>((uint32_t)area.y + area.height + 1, swap.height);
            VkImageCopy region{};
            region.srcSubresource = {VK_IMAGE_ASPECT_COLOR_BIT, 0, area.layer, 1};
            region.dstSubresource = {VK_IMAGE_ASPECT_COLOR_BIT, 0, area.layer, 1};
            region.srcOffset = region.dstOffset = {x0, y0, 0};
            region.extent = {x1 - (uint32_t)x0, y1 - (uint32_t)y0, 1};
            regions.push_back(region);
        }
        if (wanted >= kCopy) vkCmdCopyImage_(cmd, image, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, swap.scratch, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, (uint32_t)regions.size(), regions.data());
        // The scratch image is read by the shader, the game's image is drawn on again.
        VkImageMemoryBarrier toDraw[2]{};
        toDraw[0] = toCopy[0];
        toDraw[0].srcAccessMask = VK_ACCESS_TRANSFER_READ_BIT;
        toDraw[0].dstAccessMask = VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT | VK_ACCESS_COLOR_ATTACHMENT_READ_BIT;
        toDraw[0].oldLayout = VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL;
        toDraw[0].newLayout = VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL;
        toDraw[1] = toCopy[1];
        toDraw[1].srcAccessMask = VK_ACCESS_TRANSFER_WRITE_BIT;
        toDraw[1].dstAccessMask = VK_ACCESS_SHADER_READ_BIT;
        toDraw[1].oldLayout = VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL;
        toDraw[1].newLayout = VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL;
        if (wanted >= kBarriers) vkCmdPipelineBarrier_(cmd, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT | VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT, 0, 0, nullptr, 0, nullptr, 2, toDraw);
        Shared& shared = shared_[swap.format];
        struct Push { float centre[2]; float halfAxes[2]; float sharp; int32_t gamma; };
        for (const Area& area : areas) {
            if (wanted < kAll) break;
            VkRenderPassBeginInfo pass{VK_STRUCTURE_TYPE_RENDER_PASS_BEGIN_INFO};
            pass.renderPass = shared.renderPass;
            pass.framebuffer = swap.perImage[index].framebuffers[area.layer];
            // Only the area is drawn: what is outside it stays as the game made it.
            const VkRect2D rect{{area.x, area.y}, {area.width, area.height}};
            pass.renderArea = rect;
            vkCmdBeginRenderPass_(cmd, &pass, VK_SUBPASS_CONTENTS_INLINE);
            vkCmdBindPipeline_(cmd, VK_PIPELINE_BIND_POINT_GRAPHICS, shared.pipeline);
            const VkViewport viewport{(float)area.x, (float)area.y, (float)area.width, (float)area.height, 0.0f, 1.0f};
            vkCmdSetViewport_(cmd, 0, 1, &viewport);
            vkCmdSetScissor_(cmd, 0, 1, &rect);
            vkCmdBindDescriptorSets_(cmd, VK_PIPELINE_BIND_POINT_GRAPHICS, pipelineLayout_, 0, 1, &swap.sets[area.layer], 0, nullptr);
            const Push push{{area.centreX, area.centreY}, {area.halfX, area.halfY}, strength, IsSrgb(swap.format) ? 1 : 0};
            vkCmdPushConstants_(cmd, pipelineLayout_, VK_SHADER_STAGE_FRAGMENT_BIT, 0, sizeof(push), &push);
            vkCmdDraw_(cmd, 3, 1, 0, 0);
            vkCmdEndRenderPass_(cmd);
        }
        if (vkEndCommandBuffer_(cmd) != VK_SUCCESS) { Fail("vkEndCommandBuffer"); return false; }
        return true;
    }

    struct Swap {
        VkFormat format = VK_FORMAT_UNDEFINED;
        uint32_t width = 0, height = 0, layers = 1;
        bool eligible = false;
        std::deque<uint32_t> acquired;  // oldest first: the one the next release gives back
        VkDescriptorPool pool = VK_NULL_HANDLE;
        std::vector<VkImage> images;
        // Made on first use.
        bool ready = false;
        VkImage scratch = VK_NULL_HANDLE;
        VkDeviceMemory memory = VK_NULL_HANDLE;
        std::vector<VkImageView> scratchViews;
        std::vector<VkDescriptorSet> sets;
        std::vector<PerImage> perImage;
    };
    struct Shared {
        VkRenderPass renderPass = VK_NULL_HANDLE;
        VkPipeline pipeline = VK_NULL_HANDLE;
    };

    static bool IsSrgb(VkFormat f) { return f == VK_FORMAT_R8G8B8A8_SRGB || f == VK_FORMAT_B8G8R8A8_SRGB || f == VK_FORMAT_A8B8G8R8_SRGB_PACK32; }
    static bool Supported(VkFormat f) {
        return IsSrgb(f) || f == VK_FORMAT_R8G8B8A8_UNORM || f == VK_FORMAT_B8G8R8A8_UNORM || f == VK_FORMAT_A8B8G8R8_UNORM_PACK32 || f == VK_FORMAT_A2B10G10R10_UNORM_PACK32;
    }

    void Fail(const char* what, int code = 0) {
        if (failed_) return;
        failed_ = true;
        __android_log_print(ANDROID_LOG_INFO, "GPXR", "FSR: turned off for this session (%s, %d)", what, code);
    }

    // Whether every submitted work is over.
    bool WaitAll() {
        bool over = true;
        for (auto& entry : swaps_) {
            for (PerImage& per : entry.second.perImage) {
                if (!per.submitted || !per.fence) continue;
                // A fence that did not signal keeps its command buffer pending: the pass stops there.
                if (vkWaitForFences_(device_, 1, &per.fence, VK_TRUE, 200'000'000ull) != VK_SUCCESS) { Fail("a fence did not signal in time"); over = false; continue; }
                per.submitted = false;
            }
        }
        return over;
    }

    void DestroySwap(Swap& swap) {
        if (!device_) return;
        for (PerImage& per : swap.perImage) {
            if (per.command) vkFreeCommandBuffers_(device_, commandPool_, 1, &per.command);
            if (per.fence) vkDestroyFence_(device_, per.fence, nullptr);
            for (VkFramebuffer fb : per.framebuffers) if (fb) vkDestroyFramebuffer_(device_, fb, nullptr);
            for (VkImageView view : per.views) if (view) vkDestroyImageView_(device_, view, nullptr);
        }
        swap.perImage.clear();
        for (VkImageView view : swap.scratchViews) if (view) vkDestroyImageView_(device_, view, nullptr);
        swap.scratchViews.clear();
        if (swap.scratch) vkDestroyImage_(device_, swap.scratch, nullptr);
        if (swap.memory) vkFreeMemory_(device_, swap.memory, nullptr);
        swap.scratch = VK_NULL_HANDLE;
        swap.memory = VK_NULL_HANDLE;
        if (swap.pool) vkDestroyDescriptorPool_(device_, swap.pool, nullptr);
        swap.pool = VK_NULL_HANDLE;
        swap.sets.clear();  // the sets go with their pool
        swap.ready = false;
    }

    void ReleaseAll() {
        if (!device_ || !vkDestroyImage_) { swaps_.clear(); return; }
        if (!WaitAll()) { swaps_.clear(); shared_.clear(); baseReady_ = false; device_ = VK_NULL_HANDLE; commandPool_ = VK_NULL_HANDLE; pipelineLayout_ = VK_NULL_HANDLE; setLayout_ = VK_NULL_HANDLE; sampler_ = VK_NULL_HANDLE; vert_ = frag_ = VK_NULL_HANDLE; return; }
        for (auto& entry : swaps_) DestroySwap(entry.second);
        swaps_.clear();
        for (auto& entry : shared_) {
            if (entry.second.pipeline) vkDestroyPipeline_(device_, entry.second.pipeline, nullptr);
            if (entry.second.renderPass) vkDestroyRenderPass_(device_, entry.second.renderPass, nullptr);
        }
        shared_.clear();
        if (commandPool_) vkDestroyCommandPool_(device_, commandPool_, nullptr);
        commandPool_ = VK_NULL_HANDLE;
        if (pipelineLayout_) vkDestroyPipelineLayout_(device_, pipelineLayout_, nullptr);
        pipelineLayout_ = VK_NULL_HANDLE;
        if (setLayout_) vkDestroyDescriptorSetLayout_(device_, setLayout_, nullptr);
        setLayout_ = VK_NULL_HANDLE;
        if (sampler_) vkDestroySampler_(device_, sampler_, nullptr);
        sampler_ = VK_NULL_HANDLE;
        if (vert_) vkDestroyShaderModule_(device_, vert_, nullptr);
        if (frag_) vkDestroyShaderModule_(device_, frag_, nullptr);
        vert_ = frag_ = VK_NULL_HANDLE;
        baseReady_ = false;
        device_ = VK_NULL_HANDLE;
    }

    // What every swapchain shares: the sampler, layouts, pool, shaders, command buffers.
    bool EnsureBase() {
        if (baseReady_) return true;
        VkSamplerCreateInfo sampler{VK_STRUCTURE_TYPE_SAMPLER_CREATE_INFO};
        sampler.magFilter = sampler.minFilter = VK_FILTER_NEAREST;
        sampler.mipmapMode = VK_SAMPLER_MIPMAP_MODE_NEAREST;
        sampler.addressModeU = sampler.addressModeV = sampler.addressModeW = VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE;
        VkResult r = vkCreateSampler_(device_, &sampler, nullptr, &sampler_);
        if (r != VK_SUCCESS) { Fail("vkCreateSampler", (int)r); return false; }
        VkDescriptorSetLayoutBinding binding{0, VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER, 1, VK_SHADER_STAGE_FRAGMENT_BIT, nullptr};
        VkDescriptorSetLayoutCreateInfo layout{VK_STRUCTURE_TYPE_DESCRIPTOR_SET_LAYOUT_CREATE_INFO};
        layout.bindingCount = 1;
        layout.pBindings = &binding;
        r = vkCreateDescriptorSetLayout_(device_, &layout, nullptr, &setLayout_);
        if (r != VK_SUCCESS) { Fail("vkCreateDescriptorSetLayout", (int)r); return false; }
        VkPushConstantRange range{VK_SHADER_STAGE_FRAGMENT_BIT, 0, 24};
        VkPipelineLayoutCreateInfo plLayout{VK_STRUCTURE_TYPE_PIPELINE_LAYOUT_CREATE_INFO};
        plLayout.setLayoutCount = 1;
        plLayout.pSetLayouts = &setLayout_;
        plLayout.pushConstantRangeCount = 1;
        plLayout.pPushConstantRanges = &range;
        r = vkCreatePipelineLayout_(device_, &plLayout, nullptr, &pipelineLayout_);
        if (r != VK_SUCCESS) { Fail("vkCreatePipelineLayout", (int)r); return false; }
        VkShaderModuleCreateInfo module{VK_STRUCTURE_TYPE_SHADER_MODULE_CREATE_INFO};
        module.codeSize = sizeof(kRcasVert);
        module.pCode = kRcasVert;
        r = vkCreateShaderModule_(device_, &module, nullptr, &vert_);
        if (r != VK_SUCCESS) { Fail("vertex shader", (int)r); return false; }
        module.codeSize = sizeof(kRcasFrag);
        module.pCode = kRcasFrag;
        r = vkCreateShaderModule_(device_, &module, nullptr, &frag_);
        if (r != VK_SUCCESS) { Fail("fragment shader", (int)r); return false; }
        VkCommandPoolCreateInfo commandPool{VK_STRUCTURE_TYPE_COMMAND_POOL_CREATE_INFO};
        commandPool.flags = VK_COMMAND_POOL_CREATE_RESET_COMMAND_BUFFER_BIT;
        commandPool.queueFamilyIndex = queueFamily_;
        r = vkCreateCommandPool_(device_, &commandPool, nullptr, &commandPool_);
        if (r != VK_SUCCESS) { Fail("vkCreateCommandPool", (int)r); return false; }
        baseReady_ = true;
        return true;
    }

    // The render pass and the pipeline for one format.
    bool EnsureShared(VkFormat format) {
        if (!EnsureBase()) return false;
        if (shared_.count(format)) return shared_[format].pipeline != VK_NULL_HANDLE;
        Shared made;
        VkAttachmentDescription color{};
        color.format = format;
        color.samples = VK_SAMPLE_COUNT_1_BIT;
        color.loadOp = VK_ATTACHMENT_LOAD_OP_DONT_CARE;
        color.storeOp = VK_ATTACHMENT_STORE_OP_STORE;
        color.stencilLoadOp = VK_ATTACHMENT_LOAD_OP_DONT_CARE;
        color.stencilStoreOp = VK_ATTACHMENT_STORE_OP_DONT_CARE;
        color.initialLayout = VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL;
        color.finalLayout = VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL;
        VkAttachmentReference reference{0, VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL};
        VkSubpassDescription subpass{};
        subpass.pipelineBindPoint = VK_PIPELINE_BIND_POINT_GRAPHICS;
        subpass.colorAttachmentCount = 1;
        subpass.pColorAttachments = &reference;
        VkRenderPassCreateInfo pass{VK_STRUCTURE_TYPE_RENDER_PASS_CREATE_INFO};
        pass.attachmentCount = 1;
        pass.pAttachments = &color;
        pass.subpassCount = 1;
        pass.pSubpasses = &subpass;
        VkResult r = vkCreateRenderPass_(device_, &pass, nullptr, &made.renderPass);
        if (r != VK_SUCCESS) { Fail("vkCreateRenderPass", (int)r); return false; }
        VkPipelineShaderStageCreateInfo stages[2]{};
        stages[0].sType = stages[1].sType = VK_STRUCTURE_TYPE_PIPELINE_SHADER_STAGE_CREATE_INFO;
        stages[0].stage = VK_SHADER_STAGE_VERTEX_BIT;
        stages[0].module = vert_;
        stages[0].pName = "main";
        stages[1].stage = VK_SHADER_STAGE_FRAGMENT_BIT;
        stages[1].module = frag_;
        stages[1].pName = "main";
        VkPipelineVertexInputStateCreateInfo vertexInput{VK_STRUCTURE_TYPE_PIPELINE_VERTEX_INPUT_STATE_CREATE_INFO};
        VkPipelineInputAssemblyStateCreateInfo assembly{VK_STRUCTURE_TYPE_PIPELINE_INPUT_ASSEMBLY_STATE_CREATE_INFO};
        assembly.topology = VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST;
        VkPipelineViewportStateCreateInfo viewport{VK_STRUCTURE_TYPE_PIPELINE_VIEWPORT_STATE_CREATE_INFO};
        viewport.viewportCount = 1;
        viewport.scissorCount = 1;
        VkPipelineRasterizationStateCreateInfo raster{VK_STRUCTURE_TYPE_PIPELINE_RASTERIZATION_STATE_CREATE_INFO};
        raster.polygonMode = VK_POLYGON_MODE_FILL;
        raster.cullMode = VK_CULL_MODE_NONE;
        raster.frontFace = VK_FRONT_FACE_COUNTER_CLOCKWISE;
        raster.lineWidth = 1.0f;
        VkPipelineMultisampleStateCreateInfo multisample{VK_STRUCTURE_TYPE_PIPELINE_MULTISAMPLE_STATE_CREATE_INFO};
        multisample.rasterizationSamples = VK_SAMPLE_COUNT_1_BIT;
        VkPipelineColorBlendAttachmentState blendAttachment{};
        blendAttachment.colorWriteMask = VK_COLOR_COMPONENT_R_BIT | VK_COLOR_COMPONENT_G_BIT | VK_COLOR_COMPONENT_B_BIT | VK_COLOR_COMPONENT_A_BIT;
        VkPipelineColorBlendStateCreateInfo blend{VK_STRUCTURE_TYPE_PIPELINE_COLOR_BLEND_STATE_CREATE_INFO};
        blend.attachmentCount = 1;
        blend.pAttachments = &blendAttachment;
        const VkDynamicState dynamicStates[] = {VK_DYNAMIC_STATE_VIEWPORT, VK_DYNAMIC_STATE_SCISSOR};
        VkPipelineDynamicStateCreateInfo dynamic{VK_STRUCTURE_TYPE_PIPELINE_DYNAMIC_STATE_CREATE_INFO};
        dynamic.dynamicStateCount = 2;
        dynamic.pDynamicStates = dynamicStates;
        VkGraphicsPipelineCreateInfo pipeline{VK_STRUCTURE_TYPE_GRAPHICS_PIPELINE_CREATE_INFO};
        pipeline.stageCount = 2;
        pipeline.pStages = stages;
        pipeline.pVertexInputState = &vertexInput;
        pipeline.pInputAssemblyState = &assembly;
        pipeline.pViewportState = &viewport;
        pipeline.pRasterizationState = &raster;
        pipeline.pMultisampleState = &multisample;
        pipeline.pColorBlendState = &blend;
        pipeline.pDynamicState = &dynamic;
        pipeline.layout = pipelineLayout_;
        pipeline.renderPass = made.renderPass;
        r = vkCreateGraphicsPipelines_(device_, VK_NULL_HANDLE, 1, &pipeline, nullptr, &made.pipeline);
        if (r != VK_SUCCESS) { vkDestroyRenderPass_(device_, made.renderPass, nullptr); Fail("vkCreateGraphicsPipelines", (int)r); return false; }
        shared_[format] = made;
        return true;
    }

    // The scratch image of a swapchain (one layer of the copy each) and the descriptors that read it.
    bool EnsureSwap(Swap& swap) {
        if (swap.ready) return true;
        VkImageCreateInfo info{VK_STRUCTURE_TYPE_IMAGE_CREATE_INFO};
        info.imageType = VK_IMAGE_TYPE_2D;
        info.format = swap.format;
        info.extent = {swap.width, swap.height, 1};
        info.mipLevels = 1;
        info.arrayLayers = swap.layers;
        info.samples = VK_SAMPLE_COUNT_1_BIT;
        info.tiling = VK_IMAGE_TILING_OPTIMAL;
        info.usage = VK_IMAGE_USAGE_TRANSFER_DST_BIT | VK_IMAGE_USAGE_SAMPLED_BIT;
        info.sharingMode = VK_SHARING_MODE_EXCLUSIVE;
        info.initialLayout = VK_IMAGE_LAYOUT_UNDEFINED;
        VkResult r = vkCreateImage_(device_, &info, nullptr, &swap.scratch);
        if (r != VK_SUCCESS) { Fail("scratch image", (int)r); return false; }
        VkMemoryRequirements need{};
        vkGetImageMemoryRequirements_(device_, swap.scratch, &need);
        VkPhysicalDeviceMemoryProperties memory{};
        getPhysicalMemory_(physical_, &memory);
        uint32_t type = UINT32_MAX;
        for (uint32_t i = 0; i < memory.memoryTypeCount; i++) {
            if ((need.memoryTypeBits & (1u << i)) && (memory.memoryTypes[i].propertyFlags & VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT)) { type = i; break; }
        }
        if (type == UINT32_MAX) { Fail("no memory type"); return false; }
        VkMemoryAllocateInfo allocate{VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO};
        allocate.allocationSize = need.size;
        allocate.memoryTypeIndex = type;
        r = vkAllocateMemory_(device_, &allocate, nullptr, &swap.memory);
        if (r != VK_SUCCESS) { Fail("scratch memory", (int)r); return false; }
        r = vkBindImageMemory_(device_, swap.scratch, swap.memory, 0);
        if (r != VK_SUCCESS) { Fail("bind scratch", (int)r); return false; }
        // A pool for each swapchain, gone with it: a game makes new swapchains many times in a session.
        VkDescriptorPoolSize size{VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER, swap.layers};
        VkDescriptorPoolCreateInfo pool{VK_STRUCTURE_TYPE_DESCRIPTOR_POOL_CREATE_INFO};
        pool.maxSets = swap.layers;
        pool.poolSizeCount = 1;
        pool.pPoolSizes = &size;
        r = vkCreateDescriptorPool_(device_, &pool, nullptr, &swap.pool);
        if (r != VK_SUCCESS) { Fail("vkCreateDescriptorPool", (int)r); return false; }
        swap.scratchViews.assign(swap.layers, VK_NULL_HANDLE);
        swap.sets.assign(swap.layers, VK_NULL_HANDLE);
        for (uint32_t layer = 0; layer < swap.layers; layer++) {
            VkImageViewCreateInfo view{VK_STRUCTURE_TYPE_IMAGE_VIEW_CREATE_INFO};
            view.image = swap.scratch;
            view.viewType = VK_IMAGE_VIEW_TYPE_2D;
            view.format = swap.format;
            view.subresourceRange = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, layer, 1};
            r = vkCreateImageView_(device_, &view, nullptr, &swap.scratchViews[layer]);
            if (r != VK_SUCCESS) { Fail("scratch view", (int)r); return false; }
            VkDescriptorSetAllocateInfo set{VK_STRUCTURE_TYPE_DESCRIPTOR_SET_ALLOCATE_INFO};
            set.descriptorPool = swap.pool;
            set.descriptorSetCount = 1;
            set.pSetLayouts = &setLayout_;
            r = vkAllocateDescriptorSets_(device_, &set, &swap.sets[layer]);
            if (r != VK_SUCCESS) { Fail("descriptor set", (int)r); return false; }
            VkDescriptorImageInfo image{sampler_, swap.scratchViews[layer], VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL};
            VkWriteDescriptorSet write{VK_STRUCTURE_TYPE_WRITE_DESCRIPTOR_SET};
            write.dstSet = swap.sets[layer];
            write.descriptorCount = 1;
            write.descriptorType = VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER;
            write.pImageInfo = &image;
            vkUpdateDescriptorSets_(device_, 1, &write, 0, nullptr);
        }
        swap.perImage.assign(swap.images.size(), PerImage{});
        swap.ready = true;
        return true;
    }

    // The views and framebuffers over one image of the swapchain, one per layer.
    bool EnsureImageViews(Swap& swap, size_t index) {
        PerImage& per = swap.perImage[index];
        if (!per.framebuffers.empty()) return true;
        per.views.assign(swap.layers, VK_NULL_HANDLE);
        per.framebuffers.assign(swap.layers, VK_NULL_HANDLE);
        for (uint32_t layer = 0; layer < swap.layers; layer++) {
            VkImageViewCreateInfo view{VK_STRUCTURE_TYPE_IMAGE_VIEW_CREATE_INFO};
            view.image = swap.images[index];
            view.viewType = VK_IMAGE_VIEW_TYPE_2D;
            view.format = swap.format;
            view.subresourceRange = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, layer, 1};
            VkResult r = vkCreateImageView_(device_, &view, nullptr, &per.views[layer]);
            if (r != VK_SUCCESS) { Fail("image view", (int)r); return false; }
            VkFramebufferCreateInfo framebuffer{VK_STRUCTURE_TYPE_FRAMEBUFFER_CREATE_INFO};
            framebuffer.renderPass = shared_[swap.format].renderPass;
            framebuffer.attachmentCount = 1;
            framebuffer.pAttachments = &per.views[layer];
            framebuffer.width = swap.width;
            framebuffer.height = swap.height;
            framebuffer.layers = 1;
            r = vkCreateFramebuffer_(device_, &framebuffer, nullptr, &per.framebuffers[layer]);
            if (r != VK_SUCCESS) { Fail("framebuffer", (int)r); return false; }
        }
        return true;
    }

    std::mutex mutex_;
    bool attached_ = false;
    bool failed_ = false;
    bool baseReady_ = false;
    uint64_t frames_ = 0;
    uint64_t skipped_ = 0;
    uint64_t recorded_ = 0;
    float worstRecord_ = 0;
    float sumRecord_ = 0, sumSubmit_ = 0;
    std::chrono::steady_clock::time_point toldAt_{};
    VkDevice device_ = VK_NULL_HANDLE;
    VkPhysicalDevice physical_ = VK_NULL_HANDLE;
    uint32_t queueFamily_ = 0;
    VkQueue queue_ = VK_NULL_HANDLE;
    PFN_vkGetPhysicalDeviceMemoryProperties getPhysicalMemory_ = nullptr;
    VkSampler sampler_ = VK_NULL_HANDLE;
    VkDescriptorSetLayout setLayout_ = VK_NULL_HANDLE;
    VkPipelineLayout pipelineLayout_ = VK_NULL_HANDLE;
    VkShaderModule vert_ = VK_NULL_HANDLE, frag_ = VK_NULL_HANDLE;
    VkCommandPool commandPool_ = VK_NULL_HANDLE;
    std::map<XrSwapchain, Swap> swaps_;
    std::map<VkFormat, Shared> shared_;

#define GP_FSR_PFN(name) PFN_##name name##_ = nullptr;
    GP_FSR_PFN(vkGetDeviceQueue) GP_FSR_PFN(vkQueueSubmit)
    GP_FSR_PFN(vkCreateImage) GP_FSR_PFN(vkDestroyImage) GP_FSR_PFN(vkGetImageMemoryRequirements)
    GP_FSR_PFN(vkAllocateMemory) GP_FSR_PFN(vkFreeMemory) GP_FSR_PFN(vkBindImageMemory)
    GP_FSR_PFN(vkCreateImageView) GP_FSR_PFN(vkDestroyImageView)
    GP_FSR_PFN(vkCreateRenderPass) GP_FSR_PFN(vkDestroyRenderPass)
    GP_FSR_PFN(vkCreateFramebuffer) GP_FSR_PFN(vkDestroyFramebuffer)
    GP_FSR_PFN(vkCreateShaderModule) GP_FSR_PFN(vkDestroyShaderModule)
    GP_FSR_PFN(vkCreateDescriptorSetLayout) GP_FSR_PFN(vkDestroyDescriptorSetLayout)
    GP_FSR_PFN(vkCreatePipelineLayout) GP_FSR_PFN(vkDestroyPipelineLayout)
    GP_FSR_PFN(vkCreateGraphicsPipelines) GP_FSR_PFN(vkDestroyPipeline)
    GP_FSR_PFN(vkCreateSampler) GP_FSR_PFN(vkDestroySampler)
    GP_FSR_PFN(vkCreateDescriptorPool) GP_FSR_PFN(vkDestroyDescriptorPool)
    GP_FSR_PFN(vkAllocateDescriptorSets) GP_FSR_PFN(vkUpdateDescriptorSets)
    GP_FSR_PFN(vkCreateCommandPool) GP_FSR_PFN(vkDestroyCommandPool)
    GP_FSR_PFN(vkAllocateCommandBuffers) GP_FSR_PFN(vkFreeCommandBuffers) GP_FSR_PFN(vkBeginCommandBuffer) GP_FSR_PFN(vkEndCommandBuffer)
    GP_FSR_PFN(vkResetCommandBuffer)
    GP_FSR_PFN(vkCmdPipelineBarrier) GP_FSR_PFN(vkCmdCopyImage)
    GP_FSR_PFN(vkCmdBeginRenderPass) GP_FSR_PFN(vkCmdEndRenderPass)
    GP_FSR_PFN(vkCmdBindPipeline) GP_FSR_PFN(vkCmdBindDescriptorSets) GP_FSR_PFN(vkCmdPushConstants)
    GP_FSR_PFN(vkCmdSetViewport) GP_FSR_PFN(vkCmdSetScissor) GP_FSR_PFN(vkCmdDraw)
    GP_FSR_PFN(vkGetFenceStatus) GP_FSR_PFN(vkCreateFence) GP_FSR_PFN(vkDestroyFence) GP_FSR_PFN(vkWaitForFences) GP_FSR_PFN(vkResetFences)
#undef GP_FSR_PFN
};

}  // namespace gp
