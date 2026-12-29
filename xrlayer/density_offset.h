// The crash of the Pico 4's Vulkan driver at the first frames of a Unity 6 game made for the Steam Frame, and what the layer takes off to avoid it (pure logic, tested on the host by
// scripts/test_xr_layer.sh; the calls themselves are in gameport_xr_layer.cpp).
//
// Unity's OpenXR plugin asks for swapchain images whose density map can be moved (VK_IMAGE_CREATE_FRAGMENT_DENSITY_MAP_OFFSET_BIT, chained as XrVulkanSwapchainCreateInfoMETA) as soon as
// XR_META_foveation_eye_tracked is enabled, without looking at whether the headset follows the eyes; the rest of the engine does look, and never moves the map on a headset that does
// not. The driver of the Snapdragon XR2 (board "kona") reads a null pointer when it draws a pass with such an image directly (SIGSEGV at 0x1c in vkEndCommandBuffer, 0x16da00 of the build
// below). The runtime lists the extension and the game reads that list before the layer is loaded, so it cannot be hidden from the game: the flag it leads to is taken off instead.
// The other flags (the subsampled images of the fixed foveation, 0x4000) stay.
#pragma once

#include <cstddef>
#include <cstdint>
#include <cstring>
#include <string>

namespace gp {

constexpr uint32_t kDensityOffsetFlag = 0x8000;  // VK_IMAGE_CREATE_FRAGMENT_DENSITY_MAP_OFFSET_BIT

// The devices whose driver has the fault: a Pico on the first Snapdragon XR2. A Quest 2 has the same chip and Meta's own driver, a Pico 4 Ultra another chip: neither is concerned.
inline bool HasDensityOffsetFault(bool pico, const std::string& boardPlatform) { return pico && boardPlatform == "kona"; }

// The start of every OpenXR structure.
struct ChainedStructure {
    int32_t type;
    const void* next;
};

// XrVulkanSwapchainCreateInfoMETA, written here so that the test needs no OpenXR header.
struct VulkanSwapchainCreateInfo {
    int32_t type;
    const void* next;
    uint32_t createFlags;
    uint32_t usageFlags;
};
constexpr int32_t kVulkanSwapchainCreateInfoType = 1000227000;

// The size of the structures that may be chained to a swapchain's description, or 0 for one that is not known (it cannot be copied then).
inline size_t SwapchainStructureSize(int32_t type) {
    switch (type) {
        case kVulkanSwapchainCreateInfoType: return sizeof(VulkanSwapchainCreateInfo);
        case 1000114001: return 24;  // XrSwapchainCreateInfoFoveationFB
        case 1000070000: return 24;  // XrAndroidSurfaceSwapchainCreateInfoFB
        case 1000053005: return 24;  // XrSecondaryViewConfigurationSwapchainCreateInfoMSFT
        case 1000014000: return 32;  // XrVulkanSwapchainFormatListCreateInfoKHR
        default: return 0;
    }
}

// The structures chained to a swapchain's description, without the flag above. The game's own structures are never written to: those up to the one that holds the flag are copied, the
// ones after it stay the game's. Lives as long as the call the chain is given to.
class ChainWithoutDensityOffset {
public:
    enum class Outcome {
        kNotAsked,  // no structure holds the flag: the chain is the game's
        kRemoved,   // Chain() is the one to give
        kUnknown,   // a structure of an unknown size comes before it, or too many: the chain is left as the game made it
    };

    explicit ChainWithoutDensityOffset(const void* next) : chain_(next) {
        int last = -1, index = 0;
        for (const void* at = next; at && index < kLongest; at = Head(at).next, index++) {
            if (Head(at).type != kVulkanSwapchainCreateInfoType) continue;
            const uint32_t flags = Vulkan(at).createFlags;
            if (!present_) asked_ = flags;
            present_ = true;
            if (flags & kDensityOffsetFlag) last = index;
        }
        given_ = asked_;
        if (last < 0) return;
        outcome_ = Outcome::kUnknown;
        if (last >= kCopies) return;
        const void* at = next;
        for (int i = 0; i <= last; i++, at = Head(at).next) {
            const size_t size = SwapchainStructureSize(Head(at).type);
            if (size == 0) {
                unknownType_ = Head(at).type;
                return;
            }
            memcpy(copies_[i], at, size);
            if (Head(at).type == kVulkanSwapchainCreateInfoType) {
                VulkanSwapchainCreateInfo copy = Vulkan(at);
                copy.createFlags &= ~kDensityOffsetFlag;
                memcpy(copies_[i], &copy, sizeof(copy));
            }
            if (i > 0) {
                const void* here = copies_[i];
                memcpy(copies_[i - 1] + offsetof(ChainedStructure, next), &here, sizeof(here));
            }
        }
        given_ = asked_ & ~kDensityOffsetFlag;
        chain_ = copies_[0];
        outcome_ = Outcome::kRemoved;
    }
    ChainWithoutDensityOffset(const ChainWithoutDensityOffset&) = delete;
    ChainWithoutDensityOffset& operator=(const ChainWithoutDensityOffset&) = delete;

    Outcome outcome() const { return outcome_; }
    const void* Chain() const { return chain_; }
    // Whether the game chained flags of its own, those it asked for and those given.
    bool present() const { return present_; }
    uint32_t asked() const { return asked_; }
    uint32_t given() const { return given_; }
    int32_t unknownType() const { return unknownType_; }

private:
    static constexpr int kCopies = 8;
    static constexpr int kLongest = 32;
    static ChainedStructure Head(const void* at) {
        ChainedStructure head;
        memcpy(&head, at, sizeof(head));
        return head;
    }
    static VulkanSwapchainCreateInfo Vulkan(const void* at) {
        VulkanSwapchainCreateInfo info;
        memcpy(&info, at, sizeof(info));
        return info;
    }

    alignas(8) unsigned char copies_[kCopies][32];
    const void* chain_;
    Outcome outcome_ = Outcome::kNotAsked;
    bool present_ = false;
    uint32_t asked_ = 0;
    uint32_t given_ = 0;
    int32_t unknownType_ = 0;
};

// The driver the fault was read in (Qualcomm's build 76b617b5a7 of 31 October 2022), and the instruction that leads to it.
constexpr const char* kFaultyDriverBuildId = "498bee18c754df4ee617b150722c3f73";
constexpr uint64_t kFaultyDriverBranch = 0x16d96c;

// The build id in the notes of an ELF file ([size] bytes at [notes]) in lowercase hexadecimal, or "" when there is none or the notes are cut.
inline std::string BuildIdOfNotes(const unsigned char* notes, size_t size) {
    auto padded = [](size_t length) { return (length + 3) & ~size_t{3}; };
    size_t at = 0;
    while (notes && size - at >= 12) {
        uint32_t nameSize, descriptionSize, type;
        memcpy(&nameSize, notes + at, 4);
        memcpy(&descriptionSize, notes + at + 4, 4);
        memcpy(&type, notes + at + 8, 4);
        at += 12;
        if (nameSize > size - at || padded(nameSize) > size - at) return "";
        const unsigned char* name = notes + at;
        at += padded(nameSize);
        if (descriptionSize > size - at) return "";
        if (type == 3 && nameSize == 4 && memcmp(name, "GNU", 4) == 0) {
            static const char* kDigits = "0123456789abcdef";
            std::string id;
            for (size_t i = 0; i < descriptionSize; i++) {
                id += kDigits[notes[at + i] >> 4];
                id += kDigits[notes[at + i] & 15];
            }
            return id;
        }
        if (padded(descriptionSize) > size - at) return "";
        at += padded(descriptionSize);
    }
    return "";
}

// What the four bytes at kFaultyDriverBranch say of the driver.
inline const char* DriverBranchMeaning(const unsigned char bytes[4]) {
    uint32_t instruction;
    memcpy(&instruction, bytes, 4);
    if (instruction == 0x1400000f) return "always taken, a driver someone changed";
    if ((instruction & 0xfffffff0u) == 0x540001e0u) return "conditional, the maker's driver";
    return "not one that is known";
}

}  // namespace gp
