// Which libraries of a game have their Vulkan lookups sent to the chosen driver, and how a driver version reads (xrlayer/gpu_driver_rules.h).
#include <assert.h>
#include <stdio.h>

#include "../gpu_driver_rules.h"

int main() {
    using gp::gpu::GameLibrary;
    const std::string game = "com.example.game";
    assert(GameLibrary("/data/app/~~a==/com.example.game-b==/lib/arm64/libUnreal.so", game));
    assert(GameLibrary("/data/app/~~a==/com.example.game-b==/base.apk!/lib/arm64-v8a/libunity.so", game));
    assert(!GameLibrary("/data/app/~~a==/com.example.game-b==/lib/arm64/libXrApiLayer_gameport.so", game));
    assert(!GameLibrary("/data/app/~~a==/com.example.game-b==/lib/arm64/libopenxr_loader.so", game));
    assert(!GameLibrary("/data/app/~~a==/com.example.gamer-b==/lib/arm64/libunity.so", game));
    assert(!GameLibrary("/data/app/~~a==/com.vendor.runtime-b==/lib/arm64/libopenxr_runtime.so", game));
    assert(!GameLibrary("/system/lib64/libvulkan.so", game));
    assert(!GameLibrary("/data/app/~~a==/com.example.game-b==/lib/arm64/libUnreal.so", ""));
    assert(gp::gpu::PackageOfProcess("com.example.game:ue") == game);
    assert(gp::gpu::VersionText((512u << 22) | (772u << 12)) == "512.772.0");
    assert(gp::gpu::VersionText((26u << 22) | (3u << 12)) == "26.3.0");
    using gp::gpu::DeviceDriverAnswers;
    assert(DeviceDriverAnswers(8, "Adreno (TM) 650"));
    assert(!DeviceDriverAnswers(18, "Turnip Adreno (TM) 650"));
    assert(!DeviceDriverAnswers(18, "Adreno (TM) 650"));
    assert(DeviceDriverAnswers(0, "Adreno (TM) 650") && !DeviceDriverAnswers(0, "Turnip Adreno (TM) 650") && !DeviceDriverAnswers(0, nullptr));
    using gp::gpu::DensityAt;
    assert(DensityAt(27, 27, 54, 54, 1) == 255 && DensityAt(27, 45, 54, 54, 1) == 127 && DensityAt(0, 0, 54, 54, 1) == 63);
    assert(DensityAt(0, 0, 54, 54, 0) == 255);
    printf("gpu_driver_rules: ok\n");
    return 0;
}
