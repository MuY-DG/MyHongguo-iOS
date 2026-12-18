#!/usr/bin/env bash
# Build libhgbridge.so from android/MyHongguo/bridge (powered by mobile/hgbridge)
# for Android phone ABIs (default: arm64-v8a), verify exported JNI symbols and
# 16 KB ELF LOAD alignment (Android 15+), and copy into app/src/main/jniLibs/<abi>/.
#
# Usage:
#   ./android/MyHongguo/build-go.sh [--abi arm64-v8a|armeabi-v7a]... [--out DIR] [--no-copy]
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
APP_DIR="$ROOT/android/MyHongguo"
cd "$ROOT"

ABIS=()
OUT="$ROOT/build.noindex/android-myhongguo-bridge"
COPY=1
while [[ $# -gt 0 ]]; do
	case "$1" in
	--abi) ABIS+=("$2"); shift 2 ;;
	--out) OUT="$2"; shift 2 ;;
	--no-copy) COPY=0; shift ;;
	-h|--help) sed -n '2,8p' "$0"; exit 0 ;;
	*) echo "unknown option: $1" >&2; exit 2 ;;
	esac
done
[[ ${#ABIS[@]} -gt 0 ]] || ABIS=(arm64-v8a)

GO="${GO:-$(command -v go || true)}"
[[ -x "$GO" ]] || { echo "go not found (set GO=...)" >&2; exit 1; }

if [[ -z "${ANDROID_NDK_HOME:-}" ]]; then
	for candidate in \
		"${ANDROID_NDK_LATEST_HOME:-}" \
		"${ANDROID_NDK_ROOT:-}" \
		"${ANDROID_NDK:-}"; do
		if [[ -n "$candidate" && -d "$candidate/toolchains/llvm/prebuilt" ]]; then
			ANDROID_NDK_HOME="$candidate"
			break
		fi
	done
fi
if [[ -z "${ANDROID_NDK_HOME:-}" ]]; then
	for base in "${ANDROID_HOME:-}/ndk" "${ANDROID_SDK_ROOT:-}/ndk" /usr/local/lib/android/sdk/ndk /opt/homebrew/share/android-commandlinetools/ndk "$HOME/Library/Android/sdk/ndk"; do
		[[ -d "$base" ]] || continue
		ANDROID_NDK_HOME="$(ls -d "$base"/*/ 2>/dev/null | sort -V | tail -1)"
		ANDROID_NDK_HOME="${ANDROID_NDK_HOME%/}"
		[[ -n "$ANDROID_NDK_HOME" ]] && break
	done
fi
[[ -d "${ANDROID_NDK_HOME:-}" ]] || { echo "Android NDK not found (set ANDROID_NDK_HOME)" >&2; exit 1; }
API="${ANDROID_API:-24}"

case "$(uname -s)" in
Darwin) HOST=darwin-x86_64 ;;
Linux) HOST=linux-x86_64 ;;
*) echo "unsupported host $(uname -s)" >&2; exit 1 ;;
esac
TC="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/$HOST/bin"
READELF="$TC/llvm-readelf"

SYMBOLS=(
	Java_dev_margbug_myhongguo_bridge_NativeBridge_call
	Java_dev_margbug_myhongguo_bridge_NativeBridge_cancel
	Java_dev_margbug_myhongguo_bridge_NativeBridge_checkMediaAlive
	Java_dev_margbug_myhongguo_bridge_NativeBridge_deleteRequest
	Java_dev_margbug_myhongguo_bridge_NativeBridge_mediaGeneration
	Java_dev_margbug_myhongguo_bridge_NativeBridge_newRequest
	Java_dev_margbug_myhongguo_bridge_NativeBridge_releaseMedia
	Java_dev_margbug_myhongguo_bridge_NativeBridge_resetMedia
)

build_abi() {
	local abi="$1" goarch cc goarm=""
	local dir="$OUT/$abi" so="$OUT/$abi/libhgbridge.so"
	case "$abi" in
	arm64-v8a) goarch=arm64; cc="$TC/aarch64-linux-android${API}-clang" ;;
	armeabi-v7a) goarch=arm; goarm=7; cc="$TC/armv7a-linux-androideabi${API}-clang" ;;
	*) echo "unsupported ABI $abi" >&2; exit 2 ;;
	esac
	[[ -x "$cc" ]] || { echo "missing $cc" >&2; exit 1; }
	mkdir -p "$dir"
	echo "==> $abi ($goarch, API $API, NDK $ANDROID_NDK_HOME)"

	local extld="-Wl,-z,max-page-size=16384,--pack-dyn-relocs=android"
	CGO_ENABLED=1 GOOS=android GOARCH="$goarch" GOARM="$goarm" CC="$cc" \
		"$GO" build -trimpath -buildmode=c-shared \
		-ldflags "-s -w -extldflags=$extld" \
		-o "$so" ./android/MyHongguo/bridge
	rm -f "$dir/libhgbridge.h"

	local header
	header="$("$READELF" -h "$so")"
	grep -q 'Type:[[:space:]]*DYN' <<<"$header" || { echo "$so is not an ELF shared library" >&2; exit 1; }

	local syms want
	syms="$("$READELF" --dyn-syms -W "$so" | awk '$5=="GLOBAL" && $7!="UND" {print $8}' | grep '^Java_' | sort)"
	want="$(printf '%s\n' "${SYMBOLS[@]}" | sort)"
	if [[ "$syms" != "$want" ]]; then
		echo "$so exports:" >&2; echo "$syms" >&2
		echo "want:" >&2; echo "$want" >&2
		exit 1
	fi

	local align
	align="$("$READELF" -lW "$so" | awk '$1=="LOAD" {print $NF}' | sort -u)"
	[[ "$align" == "0x4000" ]] || { echo "$so LOAD alignment $align, want 0x4000" >&2; exit 1; }
	echo "    $(du -h "$so" | cut -f1)  $so  (8 JNI symbols, 16 KB aligned)"

	if [[ $COPY == 1 ]]; then
		local dst="$APP_DIR/app/src/main/jniLibs/$abi"
		mkdir -p "$dst"
		cp "$so" "$dst/libhgbridge.so"
		echo "    -> ${dst#$ROOT/}/libhgbridge.so"
	fi
}

for abi in "${ABIS[@]}"; do
	build_abi "$abi"
done
