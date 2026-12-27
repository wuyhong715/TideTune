#!/usr/bin/env bash
# SPDX-License-Identifier: AGPL-3.0-only
set -euo pipefail
dest=${1:?missing ABI output directory}
ndk="${ANDROID_HOME:?set ANDROID_HOME}/ndk/29.0.14206865"
case "$(uname -s)" in
  Linux) host=linux-x86_64 ;;
  Darwin) host=darwin-x86_64 ;;
  *) echo 'Use Linux or macOS for the Android NDK build' >&2; exit 1 ;;
esac
bin="$ndk/toolchains/llvm/prebuilt/$host/bin"
export CGO_ENABLED=1 GOOS=android
for abi in arm64-v8a x86_64; do
  case "$abi" in
    arm64-v8a) export GOARCH=arm64 CC="$bin/aarch64-linux-android29-clang" ;;
    x86_64) export GOARCH=amd64 CC="$bin/x86_64-linux-android29-clang" ;;
  esac
  mkdir -p "$dest/$abi"
  # Package the PIE in the installer-managed, read-only native directory.
  target="$dest/$abi/libmusiclib.so"
  go build -p=1 -mod=readonly -trimpath -buildvcs=false -buildmode=pie \
    -ldflags='-s -w -linkmode=external -extldflags=-Wl,-z,max-page-size=16384' -o "$target" .
  "$bin/llvm-readelf" -lW "$target" | awk '
    /Requesting program interpreter: .*linker64/ {pie=1}
    $1 == "LOAD" {load++; if ($NF != "0x4000" && $NF != "0x10000") bad=1}
    END {exit !(pie && load && !bad)}'
done
