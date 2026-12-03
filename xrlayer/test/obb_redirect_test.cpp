// Host test of where the layer sends a game's access to the expansion folder of its original package (xrlayer/obb_redirect.h). Run by scripts/test_xr_layer.sh.
#include <cstdio>
#include <string>

#include "../obb_redirect.h"

namespace {

int g_failures = 0;
#define CHECK(condition)                                                                 \
    do {                                                                                 \
        if (!(condition)) {                                                              \
            std::printf("FAILED: %s (line %d)\n", #condition, __LINE__);                 \
            g_failures++;                                                                \
        }                                                                                \
    } while (0)

const std::string kOriginal = "com.TriangleFactory.Forefront";
const std::string kInstalled = "com.gameport.g2981220";

std::string Map(const std::string& path) { return gp::MapObbPath(path, kOriginal, kInstalled); }

}  // namespace

int main() {
    // The relative form Forefront's catalog carries, and the absolute forms of the same folder.
    CHECK(Map("sdcard/Android/obb/com.TriangleFactory.Forefront/map_sandbox_scenes_all.bundle") ==
          "/sdcard/Android/obb/com.gameport.g2981220/map_sandbox_scenes_all.bundle");
    CHECK(Map("/sdcard/Android/obb/com.TriangleFactory.Forefront/map_mojave_scenes_all.bundle") ==
          "/sdcard/Android/obb/com.gameport.g2981220/map_mojave_scenes_all.bundle");
    CHECK(Map("/storage/emulated/0/Android/obb/com.TriangleFactory.Forefront/a/b.bundle") == "/storage/emulated/0/Android/obb/com.gameport.g2981220/a/b.bundle");
    CHECK(Map("storage/emulated/10/Android/obb/com.TriangleFactory.Forefront/x") == "/storage/emulated/10/Android/obb/com.gameport.g2981220/x");
    CHECK(Map("/storage/self/primary/Android/obb/com.TriangleFactory.Forefront/x") == "/storage/self/primary/Android/obb/com.gameport.g2981220/x");
    CHECK(Map("/mnt/sdcard/Android/obb/com.TriangleFactory.Forefront/x") == "/mnt/sdcard/Android/obb/com.gameport.g2981220/x");
    // The folder itself (a listing of it).
    CHECK(Map("/sdcard/Android/obb/com.TriangleFactory.Forefront") == "/sdcard/Android/obb/com.gameport.g2981220");
    CHECK(Map("/sdcard/Android/obb/com.TriangleFactory.Forefront/") == "/sdcard/Android/obb/com.gameport.g2981220/");

    // Another package whose name starts the same way is not touched.
    CHECK(Map("/sdcard/Android/obb/com.TriangleFactory.ForefrontDemo/x").empty());
    // The installed package's own folder, other folders and other places are not touched.
    CHECK(Map("/sdcard/Android/obb/com.gameport.g2981220/map.bundle").empty());
    CHECK(Map("/sdcard/Android/data/com.TriangleFactory.Forefront/files/x").empty());
    CHECK(Map("/data/app/x/lib/arm64/libunity.so").empty());
    CHECK(Map("").empty());
    // Only the shared storage: a folder of the same name anywhere else is left alone.
    CHECK(Map("/data/user/0/com.gameport.g2981220/files/Android/obb/com.TriangleFactory.Forefront/x").empty());
    CHECK(Map("/storage/emulated/x/Android/obb/com.TriangleFactory.Forefront/x").empty());
    CHECK(Map("/storage/ABCD-1234/Android/obb/com.TriangleFactory.Forefront/x").empty());
    // Nothing to map when the names are missing or the same.
    CHECK(gp::MapObbPath("/sdcard/Android/obb/a.b/x", "", kInstalled).empty());
    CHECK(gp::MapObbPath("/sdcard/Android/obb/a.b/x", "a.b", "").empty());
    CHECK(gp::MapObbPath("/sdcard/Android/obb/a.b/x", "a.b", "a.b").empty());

    if (g_failures == 0) std::printf("obb_redirect_test: all passed\n");
    return g_failures == 0 ? 0 : 1;
}
