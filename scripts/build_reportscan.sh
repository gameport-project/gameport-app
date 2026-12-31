#!/usr/bin/env bash
# Builds libgameport_reportscan.so (the reading of a game's files for its problem report) for arm64 and puts it in core/sync's jniLibs.
# Needs: rustup with the aarch64-linux-android target, and NDK 27.3.13750724.
# The paths of this machine are remapped away: Rust writes source paths into its panic messages, and nothing personal may ship.
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
crate="$root/core/sync/native/reportscan"
export PATH="${CARGO_HOME:-$HOME/.cargo}/bin:$PATH"

sdk="${ANDROID_HOME:-}"
if [[ -z "$sdk" && -f "$root/local.properties" ]]; then
  sdk="$(sed -n 's/^sdk.dir=//p' "$root/local.properties")"
fi
ndk="${ANDROID_NDK_HOME:-$sdk/ndk/27.3.13750724}"
case "$(uname -s)" in
  Darwin) host=darwin-x86_64 ;;
  *) host=linux-x86_64 ;;
esac
bin="$ndk/toolchains/llvm/prebuilt/$host/bin"

export CC_aarch64_linux_android="$bin/aarch64-linux-android29-clang"
export AR_aarch64_linux_android="$bin/llvm-ar"
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$CC_aarch64_linux_android"
export CARGO_TARGET_AARCH64_LINUX_ANDROID_RUSTFLAGS="-C link-arg=-Wl,-z,max-page-size=16384 --remap-path-prefix=$HOME=/_ --remap-path-prefix=$root=/_"

cargo build --release --locked --target aarch64-linux-android --manifest-path "$crate/Cargo.toml"
out="$root/core/sync/src/main/jniLibs/arm64-v8a"
mkdir -p "$out"
cp "$crate/target/aarch64-linux-android/release/libgameport_reportscan.so" "$out/"

if strings -a "$out/libgameport_reportscan.so" | grep -E '/(Users|home)/[A-Za-z0-9._-]+/'; then
  echo "a home-folder path is left in the library" >&2
  exit 1
fi
echo "built ${out#$root/}/libgameport_reportscan.so"
