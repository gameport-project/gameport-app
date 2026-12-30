// The Vulkan driver the player chose for a game, in place of the device's own.
//
// The game's lookups of Vulkan functions are sent to a second copy of the system's Vulkan loader, opened in the game's process only with the chosen driver behind it
// (libadrenotools, BSD-2). Nothing is changed when no driver is chosen. The files and the choice come from GamePort through the hook, in the environment:
//   GAMEPORT_XR_GPU_DRIVER  the driver library, in the game's private files (empty: the device's own driver)
//   GAMEPORT_XR_GPU_HOOKS   the folder of libadrenotools' two helper libraries
//   GAMEPORT_XR_GPU_STATE   the folder where what happens is written, for the hook at the next start and for reports
//   GAMEPORT_XR_GPU_DEBUG   the driver's own settings (TU_DEBUG for Turnip), from GamePort's list of drivers
//   GAMEPORT_XR_GPU_QUIRKS  what the driver needs: "fences" (gpu_fence.h), "density" (gpu_density.h)
//   GAMEPORT_XR_GPU_KEY     which choice this is, so that a failure is put down to it and not to a later one
//
// The way back: "trying" is written before the driver is opened and removed once the game has shown its images. A game that dies before that leaves it there, and the
// hook then starts it with the device's driver (GpuDriverFiles, in the hook).
//
// Only games that find Vulkan by dlsym are reached (Unreal, Unity). One linked to libvulkan directly keeps the device's driver, and the report says so.
//
// The redirection has to be in place before the game's first lookup. Unity looks Vulkan up before it starts OpenXR, so the hook loads this layer when the game's process
// starts (InstallEarly).
#pragma once

#ifndef __ANDROID__

// Host tests of the layer: no driver is ever loaded there.
namespace gp {
namespace gpu {
inline bool Active() { return false; }
inline bool OwnDensity() { return false; }
inline void Install() {}
inline void InstallEarly() {}
inline void* Loader() { return nullptr; }
template <class Instance, class Device> inline void NoteDevice(Instance, Device) {}
inline void NoteNoVulkan() {}
inline void FrameShown() {}
}  // namespace gpu
}  // namespace gp

#else

#include <dlfcn.h>
#include <elf.h>
#include <link.h>
#include <stdio.h>
#include <stdlib.h>
#include <sys/mman.h>
#include <sys/stat.h>
#include <unistd.h>

#include <atomic>
#include <mutex>
#include <string>

#include <android/log.h>

#include "adrenotools/driver.h"
#include "gpu_driver_rules.h"
#include "gpu_fence.h"

namespace gp {
namespace gpu {

#define GP_GPU_LOG(...) __android_log_print(ANDROID_LOG_INFO, "GPVK", __VA_ARGS__)

// Frames with a layer after which a start counts as made.
constexpr int kFramesOfAStart = 3600;  // about a minute: a driver may only fail once the first level loads

struct State {
    std::string driver, hooks, folder, key, debug, package;
    bool fences = false, density = false;
    std::atomic<void*> library{nullptr};
    std::atomic<bool> bypassed{false};  // the chosen driver was opened, but the game's device is the maker's
    std::atomic<int> frames{0};
    std::once_flag opened;
};

inline State& TheState() {
    static State state;
    static const bool read = [] {
        const auto env = [](const char* name) {
            const char* value = getenv(name);
            return std::string(value ? value : "");
        };
        state.driver = env("GAMEPORT_XR_GPU_DRIVER");
        state.hooks = env("GAMEPORT_XR_GPU_HOOKS");
        state.folder = env("GAMEPORT_XR_GPU_STATE");
        state.key = env("GAMEPORT_XR_GPU_KEY");
        state.debug = env("GAMEPORT_XR_GPU_DEBUG");
        const std::string quirks = env("GAMEPORT_XR_GPU_QUIRKS");
        state.fences = quirks.find("fences") != std::string::npos;
        state.density = quirks.find("density") != std::string::npos;
        fence::answering = state.fences;
        char process[256] = {0};
        if (FILE* in = fopen("/proc/self/cmdline", "r")) {
            if (!fgets(process, sizeof(process), in)) process[0] = 0;
            fclose(in);
        }
        state.package = PackageOfProcess(process);
        return true;
    }();
    (void)read;
    return state;
}

// Whether the game runs on the chosen driver.
inline bool Active() { return TheState().library.load() != nullptr && !TheState().bypassed.load(); }

// Whether the foveation map is GamePort's: only with a chosen driver that needs it, never with the device's own.
inline bool OwnDensity() { return Active() && TheState().density; }

inline void Write(const char* name, const std::string& text) {
    const State& state = TheState();
    if (state.folder.empty()) return;
    const std::string path = state.folder + "/" + name, part = path + ".part";
    if (FILE* out = fopen(part.c_str(), "w")) {
        fputs(text.c_str(), out);
        fclose(out);
        rename(part.c_str(), path.c_str());
    }
}

inline void Remove(const char* name) {
    const State& state = TheState();
    if (!state.folder.empty()) unlink((state.folder + "/" + name).c_str());
}

// The loader with the chosen driver, opened at the game's first lookup; null keeps the device's.
inline void* Open() {
    State& state = TheState();
    std::call_once(state.opened, [&state] {
        const size_t slash = state.driver.rfind('/');
        if (slash == std::string::npos || state.hooks.empty() || state.folder.empty()) return;
        Write("trying", state.key + " " + std::to_string((int)getpid()) + "\n");
        const std::string folder = state.driver.substr(0, slash + 1), name = state.driver.substr(slash + 1), hooks = state.hooks + "/";
        if (!state.debug.empty()) setenv("TU_DEBUG", state.debug.c_str(), 1);
        void* library = adrenotools_open_libvulkan(RTLD_NOW, ADRENOTOOLS_DRIVER_CUSTOM, nullptr, hooks.c_str(), folder.c_str(), name.c_str(), nullptr, nullptr);
        GP_GPU_LOG("driver %s: %s", name.c_str(), library ? "opened" : "not opened, the device's is kept");
        if (!library) {
            Write("failed", state.key + "\n");
            Remove("trying");
        }
        state.library.store(library);
    });
    return state.library.load();
}

// The function [name] of the chosen loader, with what the driver needs around it; null when that loader does not have it.
inline void* Chosen(void* library, const char* name) {
    void* found = dlsym(library, name);
    if (!found || (!TheState().fences && !TheState().density)) return found;
    return reinterpret_cast<void*>(fence::Wrap(name, reinterpret_cast<PFN_vkVoidFunction>(found)));
}

// Stands in for dlsym in the game's libraries. The last call stays a tail call, so that dlsym still sees who really asked.
inline void* HookedDlsym(void* handle, const char* name) {
    if (name && name[0] == 'v' && name[1] == 'k') {
        void* library = Open();
        if (library && !TheState().bypassed.load()) {
            if (void* found = Chosen(library, name)) return found;
        }
    }
    return dlsym(handle, name);
}

inline int Redirect(struct dl_phdr_info* info, size_t, void*) {
    if (!GameLibrary(info->dlpi_name, TheState().package)) return 0;
    const ElfW(Dyn)* dyn = nullptr;
    for (int i = 0; i < info->dlpi_phnum; i++)
        if (info->dlpi_phdr[i].p_type == PT_DYNAMIC) dyn = reinterpret_cast<const ElfW(Dyn)*>(info->dlpi_addr + info->dlpi_phdr[i].p_vaddr);
    if (!dyn) return 0;
    const ElfW(Sym)* symbols = nullptr;
    const char* strings = nullptr;
    const ElfW(Rela)* tables[2] = {nullptr, nullptr};
    size_t sizes[2] = {0, 0};
    for (; dyn->d_tag != DT_NULL; dyn++) {
        const uintptr_t at = info->dlpi_addr + dyn->d_un.d_ptr;
        if (dyn->d_tag == DT_SYMTAB) symbols = reinterpret_cast<const ElfW(Sym)*>(at);
        if (dyn->d_tag == DT_STRTAB) strings = reinterpret_cast<const char*>(at);
        if (dyn->d_tag == DT_JMPREL) tables[0] = reinterpret_cast<const ElfW(Rela)*>(at);
        if (dyn->d_tag == DT_PLTRELSZ) sizes[0] = dyn->d_un.d_val;
        if (dyn->d_tag == DT_RELA) tables[1] = reinterpret_cast<const ElfW(Rela)*>(at);
        if (dyn->d_tag == DT_RELASZ) sizes[1] = dyn->d_un.d_val;
    }
    if (!symbols || !strings) return 0;
    const long page = sysconf(_SC_PAGESIZE);
    // A module of a game that looks Vulkan up may also call it directly (Unity's libngfx does): those calls must reach the same loader, or objects of one are handed to the
    // other and the game dies. Only once the game's own lookups have opened the chosen driver: a game linked to libvulkan alone keeps the device's.
    void* library = TheState().bypassed.load() ? nullptr : TheState().library.load();
    int changed = 0;
    for (int t = 0; t < 2; t++) {
        for (size_t i = 0; tables[t] && i < sizes[t] / sizeof(ElfW(Rela)); i++) {
            const uint32_t symbol = ELF64_R_SYM(tables[t][i].r_info);
            if (!symbol) continue;
            const char* name = strings + symbols[symbol].st_name;
            void* stand_in = nullptr;
            if (strcmp(name, "dlsym") == 0) stand_in = reinterpret_cast<void*>(HookedDlsym);
            else if (library && symbols[symbol].st_shndx == SHN_UNDEF && name[0] == 'v' && name[1] == 'k') stand_in = Chosen(library, name);  // imports only: a wrapper may define variables of these names
            if (!stand_in) continue;
            void** slot = reinterpret_cast<void**>(info->dlpi_addr + tables[t][i].r_offset);
            void* start = reinterpret_cast<void*>(reinterpret_cast<uintptr_t>(slot) & ~(uintptr_t)(page - 1));
            if (mprotect(start, page, PROT_READ | PROT_WRITE) != 0) continue;
            *slot = stand_in;
            changed++;
        }
    }
    if (changed) GP_GPU_LOG("%s: its Vulkan lookups go to the chosen driver", strrchr(info->dlpi_name, '/') ? strrchr(info->dlpi_name, '/') + 1 : info->dlpi_name);
    return 0;
}

// Called when the game makes its OpenXR instance and again with its session, for the libraries loaded in between. Does nothing without a chosen driver.
inline void Install() {
    if (TheState().driver.empty()) return;
    dl_iterate_phdr(Redirect, nullptr);
}

// Called when the game's process starts, before any of its libraries. Unity's engine is loaded here, ahead of the game, so that its lookups are redirected before it makes
// the first one; its own loading later finds it already there and starts it as usual. Does nothing without a chosen driver.
inline void InstallEarly() {
    if (TheState().driver.empty()) return;
    if (dlopen("libunity.so", RTLD_NOW)) GP_GPU_LOG("Unity's engine loaded ahead of the game");
    Install();
}

// The loader the game's device was made with: GamePort's own Vulkan work goes through the same one.
inline void* Loader() {
    if (Active()) return TheState().library.load();
    void* library = dlopen("libvulkan.so", RTLD_NOW | RTLD_NOLOAD);
    return library ? library : dlopen("libvulkan.so", RTLD_NOW);
}

// The driver the game renders with, written down for the report: the chosen one or the device's, with the name and version the driver gives itself.
inline void NoteDevice(VkInstance instance, VkPhysicalDevice device) {
    void* loader = Loader();
    if (!loader || !instance || !device) return;
    auto get = reinterpret_cast<PFN_vkGetInstanceProcAddr>(dlsym(loader, "vkGetInstanceProcAddr"));
    if (!get) return;
    auto read = reinterpret_cast<PFN_vkGetPhysicalDeviceProperties>(get(instance, "vkGetPhysicalDeviceProperties"));
    if (!read) return;
    VkPhysicalDeviceProperties properties{};
    read(device, &properties);
    if (TheState().library.load()) {
        // What answers for the device is the proof, not that the chosen driver was opened.
        VkPhysicalDeviceDriverProperties driver{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_DRIVER_PROPERTIES};
        auto read2 = reinterpret_cast<PFN_vkGetPhysicalDeviceProperties2>(get(instance, "vkGetPhysicalDeviceProperties2"));
        if (read2) {
            VkPhysicalDeviceProperties2 all{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_PROPERTIES_2, &driver};
            read2(device, &all);
        }
        const bool bypassed = DeviceDriverAnswers(driver.driverID, properties.deviceName);
        TheState().bypassed.store(bypassed);
        if (bypassed) {
            GP_GPU_LOG("the game's device is the maker's driver's: the chosen one is not used");
        }
    }
    Write("used", std::string("chosen=") + (Active() ? "1" : "0") + "\nname=" + properties.deviceName + "\nversion=" + VersionText(properties.driverVersion) + "\n");
}

// A game that renders without Vulkan: a driver opened by a mere lookup is not the one that draws.
inline void NoteNoVulkan() {
    if (TheState().library.load()) TheState().bypassed.store(true);
}

// One frame with something to show. Once there are enough of them the start is made, and the mark of the try is taken away.
inline void FrameShown() {
    // Counted when the chosen driver was opened, used or not: a game that goes on leaves no mark behind, one that dies goes back to the device's driver.
    if (!TheState().library.load()) return;
    if (TheState().frames.fetch_add(1) + 1 == kFramesOfAStart) Remove("trying");
}

#undef GP_GPU_LOG

}  // namespace gpu
}  // namespace gp

#endif  // __ANDROID__
