// Host test of what the layer takes off a swapchain for the driver of the Pico 4 (xrlayer/density_offset.h). Run by scripts/test_xr_layer.sh.
#include <cstdio>
#include <string>
#include <vector>

#include "../density_offset.h"

namespace {

int g_failures = 0;
#define CHECK(condition)                                                                 \
    do {                                                                                 \
        if (!(condition)) {                                                              \
            std::printf("FAILED: %s (line %d)\n", #condition, __LINE__);                 \
            g_failures++;                                                                \
        }                                                                                \
    } while (0)

using Outcome = gp::ChainWithoutDensityOffset::Outcome;

struct Foveation {
    int32_t type = 1000114001;
    const void* next = nullptr;
    uint64_t flags = 2;
};

const gp::VulkanSwapchainCreateInfo* Vulkan(const void* at) { return static_cast<const gp::VulkanSwapchainCreateInfo*>(at); }

void OnlyThePicoWithTheFirstXr2() {
    CHECK(gp::HasDensityOffsetFault(true, "kona"));
    CHECK(!gp::HasDensityOffsetFault(false, "kona"));  // a Quest 2: the same chip, another driver
    CHECK(!gp::HasDensityOffsetFault(true, "anorak"));  // a Pico 4 Ultra
    CHECK(!gp::HasDensityOffsetFault(true, ""));
}

void NothingToTakeOff() {
    gp::ChainWithoutDensityOffset none(nullptr);
    CHECK(none.outcome() == Outcome::kNotAsked && none.Chain() == nullptr && !none.present());
    Foveation foveation;
    gp::ChainWithoutDensityOffset other(&foveation);
    CHECK(other.outcome() == Outcome::kNotAsked && other.Chain() == &foveation && !other.present());
    gp::VulkanSwapchainCreateInfo subsampled{gp::kVulkanSwapchainCreateInfoType, nullptr, 0x4000, 3};
    gp::ChainWithoutDensityOffset kept(&subsampled);
    CHECK(kept.outcome() == Outcome::kNotAsked && kept.Chain() == &subsampled);
    CHECK(kept.present() && kept.asked() == 0x4000 && kept.given() == 0x4000);
}

void TheFlagIsTakenOffAndTheRestStays() {
    Foveation foveation;
    const gp::VulkanSwapchainCreateInfo game{gp::kVulkanSwapchainCreateInfoType, &foveation, 0xc000, 7};
    gp::ChainWithoutDensityOffset chain(&game);
    CHECK(chain.outcome() == Outcome::kRemoved && chain.asked() == 0xc000 && chain.given() == 0x4000);
    CHECK(Vulkan(chain.Chain())->type == gp::kVulkanSwapchainCreateInfoType);
    CHECK(Vulkan(chain.Chain())->createFlags == 0x4000 && Vulkan(chain.Chain())->usageFlags == 7);
    CHECK(Vulkan(chain.Chain())->next == &foveation);  // what comes after stays the game's
    CHECK(game.createFlags == 0xc000 && game.next == &foveation);  // the game's own structure is not written to
}

void WhatComesBeforeIsCopied() {
    Foveation last;
    gp::VulkanSwapchainCreateInfo game{gp::kVulkanSwapchainCreateInfoType, &last, 0x8000, 0};
    Foveation first;
    first.flags = 5;
    first.next = &game;
    gp::ChainWithoutDensityOffset chain(&first);
    CHECK(chain.outcome() == Outcome::kRemoved);
    const Foveation* copy = static_cast<const Foveation*>(chain.Chain());
    CHECK(copy != &first && copy->type == first.type && copy->flags == 5);
    CHECK(copy->next != &game && Vulkan(copy->next)->createFlags == 0 && Vulkan(copy->next)->next == &last);
    CHECK(first.next == &game && game.createFlags == 0x8000);
}

void AnUnknownStructureBeforeLeavesTheChain() {
    gp::VulkanSwapchainCreateInfo game{gp::kVulkanSwapchainCreateInfoType, nullptr, 0x8000, 0};
    Foveation unknown;
    unknown.type = 42;
    unknown.next = &game;
    gp::ChainWithoutDensityOffset chain(&unknown);
    CHECK(chain.outcome() == Outcome::kUnknown && chain.unknownType() == 42 && chain.Chain() == &unknown && chain.given() == 0x8000);
    // After it, the unknown one changes nothing.
    Foveation tail;
    tail.type = 42;
    gp::VulkanSwapchainCreateInfo before{gp::kVulkanSwapchainCreateInfoType, &tail, 0x8000, 0};
    gp::ChainWithoutDensityOffset fine(&before);
    CHECK(fine.outcome() == Outcome::kRemoved && Vulkan(fine.Chain())->next == &tail);
}

void ALongChainIsLeft() {
    gp::VulkanSwapchainCreateInfo game{gp::kVulkanSwapchainCreateInfoType, nullptr, 0x8000, 0};
    std::vector<Foveation> many(8);
    for (size_t i = 0; i < many.size(); i++) many[i].next = i + 1 < many.size() ? static_cast<const void*>(&many[i + 1]) : &game;
    gp::ChainWithoutDensityOffset chain(&many[0]);
    CHECK(chain.outcome() == Outcome::kUnknown && chain.Chain() == &many[0]);
    // One that loops does not hang.
    many[7].next = &many[0];
    gp::ChainWithoutDensityOffset loop(&many[0]);
    CHECK(loop.outcome() == Outcome::kNotAsked);
}

std::vector<unsigned char> Note(const std::string& name, uint32_t type, const std::vector<unsigned char>& description) {
    std::vector<unsigned char> out;
    for (uint32_t value : {(uint32_t)name.size(), (uint32_t)description.size(), type}) for (int i = 0; i < 4; i++) out.push_back((unsigned char)(value >> (8 * i)));
    for (char c : name) out.push_back((unsigned char)c);
    while (out.size() % 4) out.push_back(0);
    out.insert(out.end(), description.begin(), description.end());
    while (out.size() % 4) out.push_back(0);
    return out;
}

void TheBuildIdIsRead() {
    std::vector<unsigned char> notes = Note(std::string("Android\0", 8), 1, {29, 0, 0, 0});
    const std::vector<unsigned char> id = Note(std::string("GNU\0", 4), 3, {0x49, 0x8b, 0xee, 0x18, 0xc7, 0x54, 0xdf, 0x4e, 0xe6, 0x17, 0xb1, 0x50, 0x72, 0x2c, 0x3f, 0x73});
    notes.insert(notes.end(), id.begin(), id.end());
    CHECK(gp::BuildIdOfNotes(notes.data(), notes.size()) == gp::kFaultyDriverBuildId);
    // Cut anywhere, it reads nothing past the end and gives no id.
    for (size_t size = 0; size < notes.size(); size++) CHECK(gp::BuildIdOfNotes(notes.data(), size).empty());
    CHECK(gp::BuildIdOfNotes(nullptr, 0).empty());
    const std::vector<unsigned char> huge(12, 0xff);
    CHECK(gp::BuildIdOfNotes(huge.data(), huge.size()).empty());
}

void TheInstructionIsNamed() {
    const unsigned char changed[4] = {0x0f, 0x00, 0x00, 0x14}, lower[4] = {0xe9, 0x01, 0x00, 0x54}, equal[4] = {0xe0, 0x01, 0x00, 0x54}, other[4] = {0, 0, 0, 0};
    CHECK(std::string(gp::DriverBranchMeaning(changed)).find("someone changed") != std::string::npos);
    CHECK(std::string(gp::DriverBranchMeaning(lower)).find("maker's") != std::string::npos);
    CHECK(std::string(gp::DriverBranchMeaning(equal)).find("maker's") != std::string::npos);
    CHECK(std::string(gp::DriverBranchMeaning(other)).find("not one") != std::string::npos);
}

}  // namespace

int main() {
    OnlyThePicoWithTheFirstXr2();
    NothingToTakeOff();
    TheFlagIsTakenOffAndTheRestStays();
    WhatComesBeforeIsCopied();
    AnUnknownStructureBeforeLeavesTheChain();
    ALongChainIsLeft();
    TheBuildIdIsRead();
    TheInstructionIsNamed();
    if (g_failures == 0) std::printf("density_offset_test: all passed\n");
    return g_failures == 0 ? 0 : 1;
}
