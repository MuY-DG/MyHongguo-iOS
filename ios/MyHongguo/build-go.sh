#!/bin/sh
set -eu

export PATH="/opt/homebrew/bin:/usr/local/go/bin:/usr/local/bin:$PATH"
if ! command -v go >/dev/null 2>&1; then
    echo "error: MyHongguo 需要 Go 1.27.3 或更新版本。" >&2
    exit 1
fi

case "$PLATFORM_NAME" in
    iphoneos) apple_platform=ios ;;
    iphonesimulator) apple_platform=ios-simulator ;;
    *) echo "error: Unsupported Apple platform: $PLATFORM_NAME" >&2; exit 1 ;;
esac

cd "$SRCROOT/../.."
output="$DERIVED_FILE_DIR/HongguoBridge"
mkdir -p "$output"
clang_path="$(xcrun --sdk "$PLATFORM_NAME" --find clang)"
set -- # Build slices for the architectures selected by the Xcode target.
for arch in $ARCHS; do
    case "$arch" in
        arm64) go_arch=arm64 ;;
        x86_64) go_arch=amd64 ;;
        *) echo "error: Unsupported iOS architecture: $arch" >&2; exit 1 ;;
    esac
    archive="$output/$arch/libHongguoBridge.a"
    mkdir -p "$output/$arch"
    GOOS=ios GOARCH="$go_arch" CGO_ENABLED=1 \
        CC="\"$clang_path\" -arch $arch -isysroot \"$SDKROOT\" -m${apple_platform}-version-min=$IPHONEOS_DEPLOYMENT_TARGET" \
        go build -trimpath -buildmode=c-archive -o "$archive" ./ios/MyHongguo/Bridge
    set -- "$@" "$archive"
done

case "$#" in
    0) echo "error: Xcode supplied no iOS architectures." >&2; exit 1 ;;
    1) cp "$1" "$output/libHongguoBridge.a" ;;
    *) xcrun lipo -create "$@" -output "$output/libHongguoBridge.a" ;;
esac
