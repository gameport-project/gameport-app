#!/usr/bin/env bash
# Compiles GamePort's OpenXR layer with the Android NDK and stages it as an asset of the app, from
# where the patcher injects it into games. The OpenXR headers (Apache-2.0) are fetched once from
# Khronos into a cache folder and are not stored in this repository.
#
# Usage: ANDROID_NDK=<ndk> scripts/build_xr_layer.sh [--syntax-only]
set -euo pipefail

root="$(cd "$(dirname "$0")/.." && pwd)"
ndk="${ANDROID_NDK:?set ANDROID_NDK to an Android NDK folder}"
version="release-1.1.63"
cache="${XDG_CACHE_HOME:-$HOME/.cache}/gameport/openxr-$version"
source_file="$root/xrlayer/gameport_xr_layer.cpp"
out="$root/core/patch/src/main/assets/xrlayer/arm64-v8a"
clang="$(ls -d "$ndk"/toolchains/llvm/prebuilt/*/bin | head -1)/aarch64-linux-android29-clang++"

if [[ ! -d "$cache/include" ]]; then
  mkdir -p "$cache"
  curl -sL "https://github.com/KhronosGroup/OpenXR-SDK/archive/refs/tags/$version.tar.gz" | tar xz -C "$cache" --strip-components=1
fi

# libadrenotools (BSD-2) opens the Vulkan driver a player chose in the game's process (xrlayer/gpu_driver.h); its two helper libraries travel with GamePort, not with the game.
at_commit="8fae8ce254dfc1344527e05301e43f37dea2df80"
ns_commit="aa3975893d83ef1bc84c321ec60c65fbf1287887"
at="${XDG_CACHE_HOME:-$HOME/.cache}/gameport/adrenotools-$at_commit"
if [[ ! -f "$at/lib/linkernsbypass/CMakeLists.txt" ]]; then
  mkdir -p "$at/lib/linkernsbypass"
  curl -sfL "https://github.com/bylaws/libadrenotools/archive/$at_commit.tar.gz" | tar xz -C "$at" --strip-components=1
  curl -sfL "https://github.com/bylaws/liblinkernsbypass/archive/$ns_commit.tar.gz" | tar xz -C "$at/lib/linkernsbypass" --strip-components=1
fi

flags=(-std=c++17 -fPIC -O2 -fvisibility=hidden -I"$cache/include" -I"$at/include" -Wall -Wno-unused-function)
if [[ "${1:-}" == "--syntax-only" ]]; then
  "$clang" "${flags[@]}" -fsyntax-only "$source_file"
  echo "syntax OK"
  exit 0
fi

mkdir -p "$out"
at_build="$(mktemp -d)"
trap 'rm -rf "$at_build"' EXIT
# The path of the build is left out of the binaries.
cmake -S "$at" -B "$at_build" -DCMAKE_TOOLCHAIN_FILE="$ndk/build/cmake/android.toolchain.cmake" -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-29 \
  -DCMAKE_BUILD_TYPE=Release -DBUILD_SHARED_LIBS=OFF -DANDROID_STL=c++_static -DCMAKE_SHARED_LINKER_FLAGS="-Wl,-z,max-page-size=16384" \
  -DCMAKE_C_FLAGS="-ffile-prefix-map=$at=adrenotools -ffile-prefix-map=$at_build=build" -DCMAKE_CXX_FLAGS="-ffile-prefix-map=$at=adrenotools -ffile-prefix-map=$at_build=build" >/dev/null
cmake --build "$at_build" --target adrenotools hook_impl main_hook >/dev/null
"$clang" "${flags[@]}" -shared -static-libstdc++ -Wl,--no-undefined -Wl,-z,nodelete -Wl,-z,max-page-size=16384 \
  -o "$out/libXrApiLayer_gameport.so" "$source_file" "$at_build/libadrenotools.a" "$at_build/lib/linkernsbypass/liblinkernsbypass.a" -landroid -ldl -llog
hooks="$root/core/sync/src/main/assets/gpu/hooks"
mkdir -p "$hooks"
for library in libhook_impl.so libmain_hook.so; do
  cp "$at_build/src/hook/$library" "$hooks/$library"
  "$(dirname "$clang")/llvm-strip" --strip-unneeded "$hooks/$library"
done
"$(dirname "$clang")/llvm-strip" --strip-unneeded "$out/libXrApiLayer_gameport.so"
ls -la "$out/libXrApiLayer_gameport.so"
