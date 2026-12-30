#!/usr/bin/env bash
# Builds and runs the host tests of the OpenXR layer's pure logic (xrlayer/controller_allocation.h). Needs a C++17 compiler; no Android NDK.
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
out="$(mktemp -d)"
trap 'rm -rf "$out"' EXIT
"${CXX:-c++}" -std=c++17 -Wall -Wextra -o "$out/controller_allocation_test" "$root/xrlayer/test/controller_allocation_test.cpp"
"$out/controller_allocation_test"

# What the guard over GamePort's own sharpening decides (xrlayer/sharpen_guard.h).
"${CXX:-c++}" -std=c++17 -Wall -Wextra -o "$out/sharpen_guard_test" "$root/xrlayer/test/sharpen_guard_test.cpp"
"$out/sharpen_guard_test"

# A game's structure chain, ended where a next leads to no structure (xrlayer/next_chain.h).
"${CXX:-c++}" -std=c++17 -Wall -Wextra -o "$out/next_chain_test" "$root/xrlayer/test/next_chain_test.cpp"
"$out/next_chain_test"

# Which workarounds a list of ids asks for (xrlayer/workarounds.h).
"${CXX:-c++}" -std=c++17 -Wall -Wextra -o "$out/workarounds_test" "$root/xrlayer/test/workarounds_test.cpp"
"$out/workarounds_test"

# When the layer tells a game again that the headset is worn (xrlayer/presence_replay.h).
"${CXX:-c++}" -std=c++17 -Wall -Wextra -o "$out/presence_replay_test" "$root/xrlayer/test/presence_replay_test.cpp"
"$out/presence_replay_test"

# How the layer scales a controller's vibration (xrlayer/haptic_scale.h).
"${CXX:-c++}" -std=c++17 -Wall -Wextra -o "$out/haptic_scale_test" "$root/xrlayer/test/haptic_scale_test.cpp"
"$out/haptic_scale_test"

# The size of image given to a game for the player's choice, the largest it may take, and how another size drawn is told (xrlayer/image_size.h).
"${CXX:-c++}" -std=c++17 -Wall -Wextra -o "$out/image_size_test" "$root/xrlayer/test/image_size_test.cpp"
"$out/image_size_test"

# Where a game's access to the expansion folder of its original package is sent (xrlayer/obb_redirect.h).
"${CXX:-c++}" -std=c++17 -Wall -Wextra -o "$out/obb_redirect_test" "$root/xrlayer/test/obb_redirect_test.cpp"
"$out/obb_redirect_test"

# What is taken off a swapchain for the Pico 4's Vulkan driver, and what is read of that driver for the report (xrlayer/density_offset.h).
"${CXX:-c++}" -std=c++17 -Wall -Wextra -o "$out/density_offset_test" "$root/xrlayer/test/density_offset_test.cpp"
"$out/density_offset_test"

# The launches of a game on such a device, one line each, told by the log of the last one (xrlayer/launch_list.h).
"${CXX:-c++}" -std=c++17 -Wall -Wextra -o "$out/launch_list_test" "$root/xrlayer/test/launch_list_test.cpp"
"$out/launch_list_test"

# Buttons moved to the other hand: which hand hears them, and when their answer counts (xrlayer/cross_hand.h).
"${CXX:-c++}" -std=c++17 -Wall -Wextra -o "$out/cross_hand_test" "$root/xrlayer/test/cross_hand_test.cpp"
"$out/cross_hand_test"

# The Steam Frame's controls a game's Quest table leaves out (X and Y of the right hand, the d-pad), added when the Quest's table is read (xrlayer/frame_extras.h).
"${CXX:-c++}" -std=c++17 -Wall -Wextra -o "$out/frame_extras_test" "$root/xrlayer/test/frame_extras_test.cpp"
"$out/frame_extras_test"

# What each action of the game answered, as the layer keeps it for the report (xrlayer/action_trace.h).
"${CXX:-c++}" -std=c++17 -Wall -Wextra -o "$out/action_trace_test" "$root/xrlayer/test/action_trace_test.cpp"
"$out/action_trace_test"

# How long a boolean action stays pressed in one go, for each hand (xrlayer/controller_usage.h).
"${CXX:-c++}" -std=c++17 -Wall -Wextra -o "$out/controller_usage_hold_test" "$root/xrlayer/test/controller_usage_hold_test.cpp"
"$out/controller_usage_hold_test"

# The palm pose and the player's tilt of it: rotation maths, the setting's parsing, the choice of the pose, and that an absent setting changes nothing (xrlayer/palm_tilt.h).
"${CXX:-c++}" -std=c++17 -Wall -Wextra -o "$out/palm_tilt_test" "$root/xrlayer/test/palm_tilt_test.cpp"
"$out/palm_tilt_test"

# Which controllers a table is for when the runtime does not name it (xrlayer/profile_signature.h, with the catalog of xrlayer/profile_catalog.inc).
"${CXX:-c++}" -std=c++17 -Wall -Wextra -o "$out/profile_signature_test" "$root/xrlayer/test/profile_signature_test.cpp"
"$out/profile_signature_test"

# Every table of the game and what its controls did, as the layer writes them for the report (xrlayer/controller_tables.h, xrlayer/controller_usage.h).
"${CXX:-c++}" -std=c++17 -Wall -Wextra -o "$out/controller_tables_test" "$root/xrlayer/test/controller_tables_test.cpp"
"$out/controller_tables_test"

# The way the layer gives a game's bindings to the runtime, tried against a fake runtime. Needs the OpenXR headers (build_xr_layer.sh fetches them once); skipped without.
headers="${XDG_CACHE_HOME:-$HOME/.cache}/gameport/openxr-release-1.1.63/include"
if [[ -d "$headers" ]]; then
  "${CXX:-c++}" -std=c++17 -Wall -Wno-unused-function -Wno-unused-variable -I "$root/xrlayer/test/stubs" -I "$headers" -o "$out/suggest_tolerant_test" "$root/xrlayer/test/suggest_tolerant_test.cpp"
  "$out/suggest_tolerant_test"

  # What the layer does with the game's tables when it attaches its actions, in the automatic mode (calls to the runtime and log lines, recorded before the player could choose
  # the controllers presented to the game), the buttons moved to the other hand and the hand that hears them, and the choices of the player, and the size of image given to the
  # game for the player's choice, and the performance counters answered where the runtime has none; each case runs in its own process.
  for name in emulate_golden_test moved_buttons_test frame_identity_test present_test unnamed_profile_test image_size_layer_test performance_metrics_test density_offset_layer_test; do
    [[ -f "$root/xrlayer/test/$name.cpp" ]] || continue
    "${CXX:-c++}" -std=c++17 -Wall -Wno-unused-function -Wno-unused-variable -I "$root/xrlayer/test/stubs" -I "$headers" -o "$out/$name" "$root/xrlayer/test/$name.cpp"
    "$out/$name"
  done
else
  echo "suggest_tolerant_test skipped: the OpenXR headers are not in $headers (run scripts/build_xr_layer.sh --syntax-only once)"
fi

# The counts of the frame calls a game makes, for the report (xrlayer/frame_counters.h).
"${CXX:-c++}" -std=c++17 -Wall -Wextra -o "$out/frame_counters_test" "$root/xrlayer/test/frame_counters_test.cpp"
"$out/frame_counters_test"

# Which libraries of a game are sent to a chosen Vulkan driver, and how a driver version reads (xrlayer/gpu_driver_rules.h).
"${CXX:-c++}" -std=c++17 -Wall -Wextra -o "$out/gpu_driver_rules_test" "$root/xrlayer/test/gpu_driver_rules_test.cpp"
"$out/gpu_driver_rules_test"

# "Is the GPU done?" answered without waiting for a game on another driver, against a fake driver (xrlayer/gpu_fence.h). Needs the Vulkan headers; skipped without.
if echo '#include <vulkan/vulkan.h>' | "${CXX:-c++}" -std=c++17 -fsyntax-only -x c++ - 2>/dev/null; then
  "${CXX:-c++}" -std=c++17 -Wall -Wextra -pthread -o "$out/gpu_fence_test" "$root/xrlayer/test/gpu_fence_test.cpp"
  "$out/gpu_fence_test"
else
  echo "gpu_fence_test skipped: the Vulkan headers are not on the include path"
fi
