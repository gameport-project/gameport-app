# Third-party notices

GamePort is open source. Everything below is used under its own licence; keep this file up to date whenever code is copied or a dependency is added.

## Forks (our own repositories, upstream history kept)

| Project | Used in | Licence | Notes |
|---|---|---|---|
| [ovrport](https://github.com/ovrport/app) | `core/patch` (two files adapted: `VrLauncherPatch.kt`, `JsonNav.kt`; one idea: `UnrealUnityPlayerStubPatch.kt`) | GPLv3 | Idea and code of the launcher patch, and the helpers walking the manifest; the idea of giving an Unreal game the current activity in Unity's player class (OVRPort's `patch_fix_unreal_crash`), done here with a stand-in class and the hook instead of editing the game's code. The same OpenXR permissions as OVRPort's VR metadata patch are added on a Pico. No fork is kept. |
| [Goldberg Steam Emulator](https://gitlab.com/Mr_Goldberg/goldberg_emulator) | repository `gameport-steamworks-shim` | LGPLv3 | Base of the Steamworks shim. Our changes are on branch `gameport`. |

## Code copied from other projects

| Project | Licence | What we copy |
|---|---|---|
| [GameNative](https://github.com/utkarshdalal/GameNative) (kept outside this repository) | GPLv3 | Nothing yet. Files copied later are listed here with their path and origin. |
| [JavaSteam](https://github.com/Longi94/JavaSteam) depot downloader 1.8.0 | MIT | `core/steam/src/main/kotlin/in/dragonbra/javasteam/depotdownloader/`: the module's sources, built in instead of the published jar, with the native chunk path added to `DepotDownloader.kt` (it fetches, decrypts, decompresses and writes a chunk in native code) and `NativeChunk.kt`. |
| [WinlatorXR](https://github.com/WinlatorXR/WinlatorXR) native chunk path | GPLv3 (its additions to the MIT upstream) | `steamchunk/` (Rust, built into `libsteamchunk.so`) and the idea of the native chunk path of the depot downloader. |

## AMD FidelityFX Super Resolution 1 (RCAS)
- The sharpening pass of GamePort's OpenXR layer (`scripts/fsr/rcas.frag`, compiled into `xrlayer/fsr_shaders.h`) follows the RCAS of [FidelityFX-FSR](https://github.com/GPUOpen-Effects/FidelityFX-FSR) — MIT.

  Copyright (c) 2021 Advanced Micro Devices, Inc. All rights reserved.

  Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated documentation files (the "Software"), to deal in the Software without
  restriction, including without limitation the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to permit persons to whom
  the Software is furnished to do so, subject to the following conditions: the above copyright notice and this permission notice shall be included in all copies or substantial portions
  of the Software.

  THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE
  AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE,
  ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.

## Build-time libraries

| Library | Licence | Used for |
|---|---|---|
| protobuf (v35.1) | BSD-3-Clause | Linked statically into the shim. |
| Abseil | Apache-2.0 | Linked statically into the shim (protobuf dependency). |
| utf8_range | MIT | Linked statically into the shim (protobuf dependency). |
| Opus (1.5.2) | BSD-3-Clause | Linked statically into the shim: the codec of Steam's voice packets. |
| ARSCLib | to be confirmed | Binary manifest/resource editing in the patcher (through ovrport). |

## Logos

- The Steam and Discord logos (`core/designsystem/src/main/res/drawable/ic_steam.xml`, `ic_discord.xml`) come from [Simple Icons](https://simpleicons.org), CC0. The marks belong to Valve and Discord and only say "this opens Steam" or "this opens Discord".

## Not redistributed

- **Valve Steamworks SDK headers.** `gameport-steamworks-shim/sdk_includes/isteamclient023.h` is generated locally from an SDK supplied by the developer (`tools/generate_isteamclient023.py`) and is git-ignored. Valve's SDK terms may not allow republishing its headers; decide how the open-source build obtains them before publishing.

## OpenXR headers (used to build GamePort's OpenXR layer)
- Khronos OpenXR-SDK, `include/openxr/*.h` — Apache-2.0 (and MIT). Fetched at build time by
  `scripts/build_xr_layer.sh` into a cache folder; not stored in this repository.

## OpenXR loader (injected into some games)
- Khronos OpenXR loader 1.1.63, `libopenxr_loader.so` from the official `openxr_loader_for_android` release on Maven Central — Apache-2.0 (and MIT).
  Stored in `core/patch/src/main/assets/xrloader/` by `scripts/fetch_xr_loader.sh`, which checks it against the checksum Maven publishes.
  The patcher puts it in a game only when the loader the game ships is too old to find the device's runtime.

## Graphics drivers and their loader (bundled in GamePort)

The licence texts travel in the app (`core/sync/src/main/assets/gpu/LICENSES.txt`).

| File | Origin, version, checksum | Licence |
|---|---|---|
| `gpu/turnip-26.3.0-r9.zip` (the published archive, unchanged) | Mesa Turnip 26.3.0 R9 (Mesa git d7a796e618), built by The412Banner, <https://github.com/The412Banner/Banners-Turnip/releases/tag/v26.3.0-20260821-r9>, archive sha256 `9a8d3c85834e02720ad59a6563f3cd54f9082947c0d4f57a776b79c91f0c2237`, `libvulkan_freedreno.so` sha256 `07d1f4bdd5985527fb03c751f3c589fd8e1a7c5e7cc5b00c8a92b163509009a1` | Mesa, MIT. The build scripts of that repository are GPLv3. |
| [libadrenotools](https://github.com/bylaws/libadrenotools) `8fae8ce254dfc1344527e05301e43f37dea2df80` (in the OpenXR layer, and `gpu/hooks/`) | built by `scripts/build_xr_layer.sh` | BSD-2-Clause, (c) 2021 Billy Laws |
| [liblinkernsbypass](https://github.com/bylaws/liblinkernsbypass) `aa3975893d83ef1bc84c321ec60c65fbf1287887` | same | BSD-2-Clause, (c) 2021 Billy Laws |

No proprietary Qualcomm driver is carried.
