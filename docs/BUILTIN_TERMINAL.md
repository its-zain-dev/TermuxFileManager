# Built-in Linux terminal

The Terminal tab can run commands in two terminals. The user picks the primary
terminal and the terminal assigned to the AI agent in Settings > Workspace >
Terminals, and can switch quickly on the Terminal tab.

## Built-in Linux

- Runs a bundled static **bash 5.2.015** and the Android system tools
  (`/system/bin/toybox`, `ip`, `ping`, ...).
- bash is built from vendored source by Gradle and shipped as `libbash.so`
  for `arm64-v8a`, `armeabi-v7a`, `x86_64` and `x86`. Android extracts native
  libraries from the APK to a read-only, executable folder
  (`nativeLibraryDir`). This is the supported way to execute a binary on
  Android 10+ with `targetSdk` 32. The build sets
  `jniLibs.useLegacyPackaging = true` in `app/build.gradle`; AGP then writes
  `android:extractNativeLibs="true"` into the final manifest.
- On ABI or builds without the bundled bash, it falls back to `/system/bin/sh`
  (mksh) with toybox. No feature is lost except bash syntax.
- Commands run as the app user with the home folder
  `<app files dir>/home`. `~/`, `$HOME` and `/data/data/com.termux/files/home`
  map to that folder. `$HOME/bin/bash` is a small launcher for the bundled
  bash, so `bash script.sh` and `#!/usr/bin/env bash` work.
- Output is capped at 200,000 characters and `execute()` kills the process on
  timeout.
- bash run flags: `--noprofile --norc -c "<command>"` (no startup files).

### What is not bundled

`pkg`, `apt`, `dpkg`, `curl`, `git`, `python` and compilers are not part of
this terminal. The app has no root. Termux stays available for those.

A full Termux userland (bash + apt + dpkg) cannot run from the app data folder
on Android 10+ unless the app uses `targetSdk <= 28` (Android blocks execution
of files an app writes to its own data folder). The Termux bootstrap is also
about 35 MB per CPU architecture and is built with the fixed prefix
`/data/data/com.termux/files/usr`, so it would need a rebuild for this app
ID. It is therefore not included.

## Termux

Unchanged. Termux runs commands through `com.termux.RUN_COMMAND`. File tools,
OpenCode, memory and workspace sync always use Termux.

## Building bash from source

The APK contains no committed binary. GNU bash 5.2.37 source is vendored at
`third_party/bash/bash-5.2.37.tar.gz` (from https://ftp.gnu.org/gnu/bash/,
sha256 `9599b22ecd1d5787ad7d3b7bf0c59f312b3396d1e281175dd1f8a4014da621ff`,
GPLv3).

The Gradle task `buildBash` runs `scripts/build-bash.sh` before the jniLibs are
merged. The script:

1. Finds the Android NDK (`ANDROID_NDK_HOME`, `ANDROID_NDK_ROOT`, or
   `$ANDROID_HOME/ndk/*`). If none is found and `sdkmanager` is available, it
   installs NDK 27.3.13750724.
2. Cross-compiles static bash for `arm64-v8a`, `armeabi-v7a`, `x86_64` and
   `x86` with NDK clang (`--target=<triple>23`, `-static`,
   `--enable-static-link --without-bash-malloc --disable-nls`).
3. Writes the stripped binaries to
   `app/build/generated/bashJniLibs/<abi>/libbash.so`.

Builds are cached in `app/build/bash-build`; set `BASH_FORCE_REBUILD=1` to
force a rebuild. The source tarball is in the repository, so the build does not
download anything except an optional NDK install.

bash is GPLv3 (same license family as this app).