# Expansion files (OBB): the games seen and what each one accepts

Read this before changing `ObbRule`, `ApkEngine`, `ExpansionFiles` or the repatch code. Every line below was seen on a real game or report; a change that breaks one
of them breaks a player. The rule itself is described in `notes/obb-naming.md` (project root) and in the head of `ObbRule.java`. Add a row here whenever a new
game teaches something, and a case in `src/test/resources/obb-cases.txt` with the real names and the real sizes.

Terms: C is the version code Android gives the installed package, V0 the original one, P the installed package.

## Games and what their engine reads

| Game | Engine | Names the engine opens | Notes |
|---|---|---|---|
| Red Matter | Unreal 4 | `main.<n>.<P>.obb`, `patch.0.<P>.obb`, `overflow1..3.<P>.obb` | Java builds main from V0 and patch with the constant 0. Its Java check always answers true. `nativeSetObbInfo(project, package, C, 0, "")`. |
| Red Matter 2 | Unreal 4 | same as Red Matter | Files seen: main 2779543830 bytes, patch 3220711191, overflow1 2922019579, vrpreferences.json (never touched). **The APK's dex holds 2779543833 for main (3 bytes more than the real file) and 3220711191 for patch**: the sizes an APK carries are not always the exact size of the file. A rule that demands the exact size fails here: nothing is renamed and the game stays on a black screen with a loading circle. |
| Moss II | Unreal 4 | `main.<C>.<P>.obb`, `patch.<C>.<P>.obb`, `overflow1/2.<C>.<P>.obb` | Native code reads C for main and patch. Files named with V0 while C differs: the game is inert. No file under either name: download screen. |
| Roboquest | Unreal 5 | `main.<C>`, `patch.<C>`, `overflow<k>.<C>` | Same family as Puzzling Places. |
| Puzzling Places | Unreal 5 | same as Roboquest | |
| Escape Simulator | Unity | `<folder>/main.<C>.<P>.obb`, `<folder>/patch.<C>.<P>.obb` | That the number is C is shown by history, not by the binary. Its assets folder is never touched. |
| Hard Bullet | Unity | `main.<C>.<P>.obb` and many others (26 files) | Files placed correctly in a report; nothing to rename. |
| Forefront | Unity 6 | `main.<C>.<P>.obb`, and 14 Addressables map bundles `map_*_scenes_all.bundle` next to it | `main.67` renamed and paired through the Unity GUID. The Addressables catalog (`assets/aa/catalog.json`, inside the main OBB) names the maps with the **original** package, written at build time and relative: `sdcard/Android/obb/com.TriangleFactory.Forefront/map_*.bundle`. The files are in the installed package's folder, so every map failed to load ("Invalid path in AssetBundleProvider", endless loading, kick from online matches). The OpenXR layer sends those reads to the installed package's folder (see below). |

Facts that hold for every Unreal APK:

- The engine library holds exactly one name format per role, as UTF-16 strings (`libUE4.so` for UE4, `libUnreal.so` for UE5).
- The dex carries the expected size of the main and patch files as 8-byte constants, but **the value can differ from the file by a few bytes** (Red Matter 2).
  A size match proves "same build"; a size that does not match proves nothing. Never turn a missing size into a refusal to rename. What tells two builds apart is the content of the files against the plan's pieces, the release file and the Unity GUID.
- The APK GamePort installs is the patched one (package renamed, hook and layer added, dex added). Reading the facts from it must give the same answer as from the
  original.

## Paths that name the original package

A game can name the expansion folder of its original package in its data rather than build it from the running package (Forefront). The files stay in the installed
package's folder; the OpenXR layer (`xrlayer/obb_redirect.h`, interception in `gameport_xr_layer.cpp`) points the file imports of the game's own libraries (open, fopen,
stat, access, opendir, realpath and their variants) at functions that send a path under `Android/obb/<original package>` on the shared storage (absolute or relative)
to the same path under `Android/obb/<installed package>`, only to read, and only when the original path does not exist and the mapped one does. The original name comes
from the manifest (`app.gameport.original_package`, given by the hook as `GAMEPORT_ORIGINAL_PACKAGE`). Nothing is renamed or copied. Limits: only VR games (the layer
is only in them), only libraries loaded before the game starts OpenXR.

## What must never be touched

Free names (`The Lost Relic.obb`), `<name>.main.<package>.obb` asset packs, `.manifest`, JSON files (`vrpreferences.json`), folders.

## What a re-patch must keep

A re-patch must not change C or the package name, because the engine builds its file names from them. When it does, the files have to follow in the same pass,
and a player already in the wrong state is repaired on the update that brings the fix, with no action from the player.

## Incidents that shaped the rule

- 2026-12-02: the rule is written once for every game, after the same class of bug came back more than ten times.
- 2026-12-03: Red Matter 2 stuck on a black screen on alpha.19 and alpha.20: pairing by exact size answered "mismatch" because of the 3 bytes above, so nothing was
  renamed. It worked on alpha.18 (older rule).
- 2026-12-29: Unity games stuck after an update, on the old main. The look at package changes ran while the install job was still placing the files, with the plan of the
  build before: the new main was set aside and the old one took its name. The GUID guard passed (any `main.*.obb` matched), and later did not read the file set aside.
  Now: a game being worked on is left alone; the GUID counts only at a size the plan lists for main; a main set aside at that size counts too, so the rule restores it.
  A main file with the right GUID but not the size of the plan is now treated as a different build, so nothing is renamed.
- The test fixtures use rounded sizes (2779, 3220): they never showed the 3-byte gap. New cases use the real sizes.
