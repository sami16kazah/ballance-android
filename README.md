# Ballance for Android

An Android port of **Ballance** (Cyparade / Atari, 2004) for arm64 phones, built on
[Ballanced](https://github.com/doyaGu/Ballanced): a source-level reimplementation of the Ballance player and of
the Virtools engine it runs on (NeMo2: behaviour engine, SDL_GPU renderer, IVP physics, building blocks).
The game runs on Vulkan through SDL3; the touch controls are drawn by the Android app.

**No game data is included.** On the first start the app imports your own copy of Ballance:

- the archive it came in — the `Setup.exe` self-extractor (a RAR archive; it is unpacked, never run), or a
  `.rar` / `.zip` of the Ballance folder — or
- an installed or unpacked Ballance folder (the one with `base.cmo`, `3D Entities`, `Sounds`, `Textures`).

About 100 MB are copied to `Android/data/io.github.sami16kazah.ballance/files/game`. Windows programs
(`.exe`, `.dll`) are skipped.

## Controls

Ballance is a keyboard game; the touch controls send its keys and sit in the bars beside the 4:3 picture.

| Control | Key | Use |
|---------|-----|-----|
| Stick (left; follows the finger) | arrow keys, 8 directions | roll the ball, move through menus |
| OK | Enter | choose in menus, continue the tutorial |
| Curved arrows | Shift + Left / Right | turn the camera 90° |
| VIEW (hold) | Space | lift the camera |
| II, Android back | Esc | pause menu, back |
| Q | Q | skip the tutorial |
| ABC | Android keyboard | type a highscore name |

They assume the game's default key settings. They can be turned off in the launcher (gamepad or keyboard
play).

## Bug reports

The app writes its log to `Android/data/io.github.sami16kazah.ballance/files/ballance.log` (the run before:
`ballance.prev.log`). A crash adds a backtrace (library + offset); `out/android/symbols` of the same build
resolves it, e.g. `llvm-addr2line -e out/android/symbols/libmain.so 0x...`.

## Building

Needs podman (or docker) and git; everything else is built in containers.

```bash
git clone --recurse-submodules https://github.com/sami16kazah/ballance-android.git
cd ballance-android
tools/build_apk.sh          # -> out/android/Ballance.apk
```

`tools/fetch_deps.sh` downloads the pinned SDL3 and libarchive tarballs (SHA-256 checked) and applies
`patches/` to the engine (see [patches/README.md](patches/README.md)).

PC test build (x86-64 Linux, same engine and patches):

```bash
tools/build_linux.sh        # -> out/linux/engine/stage/Bin/Player
```

Put the stage's `Bin/` and `Fonts/` next to a copy of the game data (`base.cmo`, `Database.tdb`,
`3D Entities`, `Sounds`, `Sounds_low`, `Textures`, `Text`) and run `Bin/Player`.
`BALLANCE_INPUT_SCRIPT=<file>` drives it with timed keys and dumps frames (see
`engine/Source/Player/src/PortHooks.h` after the patches are applied). `tools/test_import.sh <archive>`
checks the app's archive import on the PC.

| Path | What |
|------|------|
| `engine/` | Ballanced (submodule, pinned) |
| `patches/` | the port's engine changes |
| `android/` | the app: launcher and import (`SetupActivity`, `GameData`), game (`GameActivity`), touch controls (`TouchPad`), archive import helper (`jni/ArchiveImport.c`, libarchive) |
| `tools/` | build scripts and container files |

## Licenses

This repository: MIT (see LICENSE). Ballanced: MIT; NeMo2: Apache-2.0; SDL3: zlib; libarchive:
BSD-2-Clause; Noto fonts: OFL-1.1. Ballance and its data belong to their rights holders.
