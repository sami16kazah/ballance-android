# Engine patches

`engine/` is [doyaGu/Ballanced](https://github.com/doyaGu/Ballanced) (branch `sdl`) at the pinned commit,
with its nested submodules. The port's changes to it live here, one patch per sub-repository, listed with the
folder they apply to in `series`. `tools/fetch_deps.sh` (through `tools/apply_patches.sh`) applies them;
after editing engine sources, `tools/make_patches.sh` writes them again.

| Patch | Applies to | What it changes |
|-------|-----------|-----------------|
| `Player.patch` | `Source/Player` | Android build as `libmain.so` with `SDL_main`; game folder from `BALLANCE_BASE`; `AndroidPort.cpp` (log file, crash backtraces, JNI calls of the Java app); render size = window size on Android; `PortHooks.cpp` (scripted input and frame dumps for PC tests, `BALLANCE_INPUT_SCRIPT`); `clock_gettime` instead of `timespec_get` (Android API 28); cross-compiling `find_path` fix |
| `RenderEngine.patch` | `Source/NeMo2/Source/RenderEngine` | GPU device without `shaderClipDistance` when the driver lacks it (Mali on Vulkan 1.1), user clip planes then stay off; wireframe draws stay filled on Android (no `fillModeNonSolid`) |
| `VxMath.patch` | `Source/NeMo2/Source/VxMath` | no `-lpthread` on Android; font search in the game folder and `/system/fonts` |
