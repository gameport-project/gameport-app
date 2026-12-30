// The parts of the other-driver loading that need no device (gpu_driver.h), so that they can be tested on a computer.
#pragma once

#include <stdint.h>
#include <string.h>

#include <string>

namespace gp {
namespace gpu {

// Whether the module at [path] is one of the game's own, so that its Vulkan lookups are the ones to send to the chosen driver: a library installed with the package [packageName]
// (its folder under /data/app is the package name followed by a dash). GamePort's layer and the OpenXR loader, installed with the game, keep the device's.
inline bool GameLibrary(const char* path, const std::string& packageName) {
    if (!path || packageName.empty()) return false;
    if (strstr(path, "/data/app/") == nullptr && strstr(path, "/mnt/expand/") == nullptr) return false;
    if (strstr(path, ("/" + packageName + "-").c_str()) == nullptr) return false;
    return strstr(path, "libXrApiLayer") == nullptr && strstr(path, "libopenxr_loader") == nullptr;
}

// Whether a device is answered by the maker's own driver and not by a chosen one: by the driver's id (8 is VK_DRIVER_ID_QUALCOMM_PROPRIETARY), else, for a driver that gives none, by
// the name Qualcomm's gives its chips. A game that looked Vulkan up before GamePort did keeps the device's driver although the chosen one was opened.
inline bool DeviceDriverAnswers(uint32_t driverId, const char* deviceName) {
    if (driverId != 0) return driverId == 8;
    return deviceName != nullptr && strncmp(deviceName, "Adreno", 6) == 0;
}

// A Vulkan driver version as it is encoded, in the three numbers it is named by ("512.772.0", "26.3.0").
inline std::string VersionText(uint32_t version) {
    return std::to_string(version >> 22) + "." + std::to_string((version >> 12) & 0x3ffu) + "." + std::to_string(version & 0xfffu);
}

// The value of GamePort's density map at a texel: every pixel drawn near the middle of the image, one in two on each side around it, one in four at the edges. Flat: every pixel,
// for a game that turns its foveation off.
inline uint8_t DensityAt(uint32_t x, uint32_t y, uint32_t width, uint32_t height, int level) {
    const float u = (x + 0.5f) / width * 2 - 1, v = (y + 0.5f) / height * 2 - 1, far = u * u + v * v;
    if (level <= 0) return 255;
    float sharp = level == 1 ? 0.25f : level == 2 ? 0.16f : 0.09f, middle = level == 1 ? 0.64f : level == 2 ? 0.42f : 0.25f;
    if (level >= 10) {  // a free strength: the sharp middle shrinks from nearly the whole image to a quarter of its width
        const float radius = 0.95f - 0.8f * level / 100;
        sharp = radius * radius;
        middle = (radius + 0.2f) * (radius + 0.2f);
    }
    // Near the top of the free range the far edges are drawn with an eighth of the detail instead of a quarter.
    return far < sharp ? 255 : far < middle ? 127 : level >= 80 ? 31 : 63;
}

// The package of a process: "com.example.game:ue" belongs to "com.example.game".
inline std::string PackageOfProcess(const std::string& process) { return process.substr(0, process.find(':')); }

}  // namespace gpu
}  // namespace gp
