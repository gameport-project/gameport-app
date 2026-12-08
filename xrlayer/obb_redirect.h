// Where a game's file access to the expansion folder of its original package is sent once the package is renamed (pure logic, tested on the host by
// scripts/test_xr_layer.sh; the interception itself is in gameport_xr_layer.cpp).
//
// A game can carry the expansion folder of its original package written in its data, not built from the running package's name: Forefront's Addressables catalog
// names its maps "sdcard/Android/obb/com.TriangleFactory.Forefront/map_*.bundle". Installed under GamePort's package name, the files are in the expansion folder of
// that package, and the original folder does not exist (nor could the game read it on a recent Android). The path is mapped to the same file in the installed
// package's folder; whether it is used (only when the original path does not exist and the mapped one does) is decided by the caller.
#pragma once

#include <string>

namespace gp {

// The same file in the installed package's expansion folder, or "" when [path] is not in the original package's expansion folder on the shared storage (absolute or
// relative, "/sdcard/...", "/storage/emulated/<n>/...", "/storage/self/primary/...", "/mnt/sdcard/..."), or when there is nothing to map.
inline std::string MapObbPath(const std::string& path, const std::string& original, const std::string& installed) {
    if (original.empty() || installed.empty() || original == installed) return "";
    const std::string folder = "Android/obb/" + original;
    size_t at = path.find(folder);
    if (at == std::string::npos) return "";
    const size_t end = at + folder.size();
    // The folder itself, or something in it: not another package whose name only starts the same way.
    if (end != path.size() && path[end] != '/') return "";
    std::string root = path.substr(0, at);
    if (root.empty() || root[0] != '/') root = "/" + root;
    static const char* kRoots[] = {"/sdcard/", "/mnt/sdcard/", "/storage/self/primary/"};
    bool shared = false;
    for (const char* known : kRoots) shared = shared || root == known;
    if (!shared && root.rfind("/storage/emulated/", 0) == 0) {
        const std::string user = root.substr(18);
        shared = user.size() >= 2 && user.back() == '/' && user.find_first_not_of("0123456789") == user.size() - 1;
    }
    if (!shared) return "";
    return root + "Android/obb/" + installed + path.substr(end);
}

}  // namespace gp
