#!/usr/bin/env bash
# Compiles libsteamchunk.so (steamchunk/, Rust) for arm64 Android and stages it where the app packages it. The depot downloader loads it to
# fetch, decrypt, decompress and write Steam chunks without handing their data to the JVM.
# Needs: rustup target add aarch64-linux-android, and the Android NDK the other native parts use.
#
# Usage: ANDROID_NDK=<ndk> scripts/build_steam_chunk.sh
set -euo pipefail

root="$(cd "$(dirname "$0")/.." && pwd)"
ndk="${ANDROID_NDK:?set ANDROID_NDK to an Android NDK folder}"
bin="$(ls -d "$ndk"/toolchains/llvm/prebuilt/*/bin | head -1)"
api=26
out="$root/core/steam/src/main/jniLibs/arm64-v8a"

export CC_aarch64_linux_android="$bin/aarch64-linux-android$api-clang"
export AR_aarch64_linux_android="$bin/llvm-ar"
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$CC_aarch64_linux_android"
# 16 KB pages, as the other native parts
# and no home-folder path left in the binary (panic messages carry the source paths): scripts/check_no_personal_paths.sh checks it
export CARGO_TARGET_AARCH64_LINUX_ANDROID_RUSTFLAGS="-C link-arg=-Wl,-z,max-page-size=16384 --remap-path-prefix=$HOME=/home/_"

(cd "$root/steamchunk" && cargo build --release --locked --target aarch64-linux-android)
mkdir -p "$out"
cp "$root/steamchunk/target/aarch64-linux-android/release/libsteamchunk.so" "$out/libsteamchunk.so"
ls -la "$out/libsteamchunk.so"
