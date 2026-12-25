#!/usr/bin/env bash
# Builds a static GNU bash for Android ABIs from the vendored source archive.
#
# Android 10+ blocks executing files written to app data for targetSdk 29+, so
# each bash is packaged as jniLibs/<abi>/libbash.so. Android extracts it from
# the APK to nativeLibraryDir, which is executable.
#
# Usage: scripts/build-bash.sh <output-dir> [abi...]
# Env: BASH_ANDROID_API (default 23), BASH_NDK_VERSION, BASH_FORCE_REBUILD=1
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
VERSION="5.2.37"
ARCHIVE="${BASH_SOURCE_ARCHIVE:-$ROOT_DIR/third_party/bash/bash-$VERSION.tar.gz}"
PATCH_FILE="$ROOT_DIR/third_party/bash/android.patch"
OUT_DIR="${1:?usage: build-bash.sh <output-dir> [abi...]}"
shift || true
if [ "$#" -gt 0 ]; then
  ABIS=("$@")
else
  ABIS=(arm64-v8a armeabi-v7a x86_64 x86)
fi
API="${BASH_ANDROID_API:-23}"
NDK_VERSION="${BASH_NDK_VERSION:-27.3.13750724}"

find_ndk() {
  local sdk dir
  for dir in "${ANDROID_NDK_HOME:-}" "${ANDROID_NDK_ROOT:-}"; do
    if [ -n "$dir" ] && [ -x "$dir/toolchains/llvm/prebuilt/linux-x86_64/bin/clang" ]; then
      echo "$dir"
      return 0
    fi
  done
  for sdk in "${ANDROID_HOME:-}" "${ANDROID_SDK_ROOT:-}" "$HOME/Android/Sdk" "/opt/android-sdk"; do
    [ -n "$sdk" ] || continue
    for dir in "$sdk/ndk/$NDK_VERSION" "$sdk"/ndk/* "$sdk/ndk-bundle"; do
      if [ -x "$dir/toolchains/llvm/prebuilt/linux-x86_64/bin/clang" ]; then
        echo "$dir"
        return 0
      fi
    done
  done
  for sdk in "${ANDROID_HOME:-}" "${ANDROID_SDK_ROOT:-}" "$HOME/Android/Sdk" "/opt/android-sdk"; do
    [ -n "$sdk" ] || continue
    local manager="$sdk/cmdline-tools/latest/bin/sdkmanager"
    if [ -x "$manager" ]; then
      echo "Installing Android NDK $NDK_VERSION ..." >&2
      { yes | "$manager" --sdk_root="$sdk" "ndk;$NDK_VERSION" >/dev/null 2>&1; } || true
      if [ -x "$sdk/ndk/$NDK_VERSION/toolchains/llvm/prebuilt/linux-x86_64/bin/clang" ]; then
        echo "$sdk/ndk/$NDK_VERSION"
        return 0
      fi
    fi
  done
  return 1
}

[ -f "$ARCHIVE" ] || { echo "error: bash source archive not found: $ARCHIVE" >&2; exit 1; }
[ -f "$PATCH_FILE" ] || { echo "error: bash patch not found: $PATCH_FILE" >&2; exit 1; }
command -v patch >/dev/null || { echo "error: the 'patch' tool is required" >&2; exit 1; }
NDK="$(find_ndk)" || { echo "error: Android NDK not found. Install NDK $NDK_VERSION or set ANDROID_NDK_HOME." >&2; exit 1; }
TOOLCHAIN="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"
CLANG="$TOOLCHAIN/clang"
[ -x "$CLANG" ] || { echo "error: clang not found in $TOOLCHAIN" >&2; exit 1; }
STRIP="$TOOLCHAIN/llvm-strip"
READELF="$TOOLCHAIN/llvm-readelf"

WORK_DIR="$ROOT_DIR/app/build/bash-build"
mkdir -p "$OUT_DIR" "$WORK_DIR"
if [ ! -d "$WORK_DIR/bash-$VERSION" ]; then
  rm -rf "$WORK_DIR/src"
  mkdir -p "$WORK_DIR/src"
  tar -xzf "$ARCHIVE" -C "$WORK_DIR/src"
  mv "$WORK_DIR/src/bash-$VERSION" "$WORK_DIR/bash-$VERSION"
  rm -rf "$WORK_DIR/src"
fi

for abi in "${ABIS[@]}"; do
  case "$abi" in
    arm64-v8a) triple=aarch64-linux-android ;;
    armeabi-v7a) triple=armv7a-linux-androideabi ;;
    x86_64) triple=x86_64-linux-android ;;
    x86) triple=i686-linux-android ;;
    *) echo "error: unsupported ABI $abi" >&2; exit 1 ;;
  esac
  marker="$WORK_DIR/out/$abi/libbash.so"
  target="$OUT_DIR/$abi/libbash.so"
  mkdir -p "$OUT_DIR/$abi"
  if [ -z "${BASH_FORCE_REBUILD:-}" ] && [ -f "$marker" ] && [ "$marker" -nt "$ARCHIVE" ] && [ "$marker" -nt "$PATCH_FILE" ] && [ "$marker" -nt "${BASH_SOURCE[0]}" ]; then
    cp "$marker" "$target"
    chmod 644 "$target"
    echo "bash [$abi] up to date"
    continue
  fi

  build="$WORK_DIR/$abi"
  rm -rf "$build"
  cp -a "$WORK_DIR/bash-$VERSION" "$build"
  patch --batch --forward -p1 -d "$build" < "$PATCH_FILE"
  echo "Building bash $VERSION for $abi ($triple, API $API) ..."
  if ! (
    cd "$build"
    export CC="$CLANG --target=${triple}${API}"
    export AR="$TOOLCHAIN/llvm-ar"
    export RANLIB="$TOOLCHAIN/llvm-ranlib"
    export NM="$TOOLCHAIN/llvm-nm"
    export STRIP="$STRIP"
    export CFLAGS="-O2"
    export LDFLAGS="-static"
    export bash_cv_job_control_missing=present
    export bash_cv_sys_named_pipes=present
    export bash_cv_getcwd_malloc=yes
    # Android bionic (API 23) has no getpwent/getgrent/getservent iterators or
    # getrandom/getentropy (API 28). Bash has fallbacks. Leave strchrnul to
    # configure: NDK static libc already provides it, so forcing a fallback
    # causes a duplicate symbol at link time.
    export ac_cv_func_getpwent=no ac_cv_func_setpwent=no ac_cv_func_endpwent=no
    export ac_cv_func_getgrent=no ac_cv_func_setgrent=no ac_cv_func_endgrent=no
    export ac_cv_func_getservent=no ac_cv_func_setservent=no ac_cv_func_endservent=no
    export ac_cv_func_getrandom=no ac_cv_func_getentropy=no
    ./configure \
      --host="$triple" \
      --build="$(uname -m)-pc-linux-gnu" \
      --enable-static-link \
      --without-bash-malloc \
      --disable-nls \
      --disable-debugger \
      --prefix=/usr > configure.log 2>&1
    # Bionic rejects static executables whose TLS segment is underaligned
    # (needs p_align >= 64 and p_vaddr % p_align == 0 for 64-bit, >= 32 for
    # 32-bit). Bash has a tiny TLS segment left by the static libc, so add an
    # aligned TLS anchor object to the final link.
    printf '%s\n' '__thread char tfm_tls_align_anchor[64] __attribute__((aligned(64)));' > tls_align.c
    "$CLANG" --target="${triple}${API}" -fno-emulated-tls -O2 -c tls_align.c -o tls_align.o
    # CC_FOR_BUILD builds the small host tools (mkbuiltins, mksyntax). Old bash
    # code needs gnu89 on new host compilers.
    make -j"${JOBS:-$(command -v nproc >/dev/null && nproc || echo 2)}" \
      CC_FOR_BUILD="${HOST_CC:-gcc -std=gnu89}" \
      LDFLAGS="-static $build/tls_align.o" \
      bash > make.log 2>&1
  ); then
    echo "error: bash build failed for $abi" >&2
    tail -25 "$build/configure.log" 2>/dev/null >&2 || true
    tail -25 "$build/make.log" 2>/dev/null >&2 || true
    exit 1
  fi

  ( cd "$build" && "$STRIP" --strip-all bash )
  if "$READELF" -d "$build/bash" 2>/dev/null | grep -q "NEEDED"; then
    echo "error: bash for $abi is not static" >&2
    exit 1
  fi
  mkdir -p "$(dirname "$marker")"
  cp "$build/bash" "$marker"
  cp "$build/bash" "$target"
  chmod 644 "$target"
  echo "Built $target ($(wc -c < "$target") bytes)"
done
