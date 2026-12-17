#!/usr/bin/env bash
set -euo pipefail

# Use Odin4 v7.3.1, libusb 1.0.29, and Crypto++ 8.9.0 source directories.
if [[ $# != 4 || -z "${ANDROID_NDK_HOME:-}" ]]; then
    printf 'Usage: ANDROID_NDK_HOME=/path/to/ndk %s ODIN_SOURCE LIBUSB_SOURCE CRYPTOPP_SOURCE OUTPUT_DIR\n' "$0" >&2
    exit 2
fi
odin=$(realpath "$1")
usb=$(realpath "$2")
crypto=$(realpath "$3")
mkdir -p "$4"
output=$(realpath "$4")
ndk=$(realpath "$ANDROID_NDK_HOME")
llvm="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin"
jobs=${TOOLKIT_BUILD_JOBS:-4}
abi=${TOOLKIT_ANDROID_ABI:-arm64-v8a}
case "$abi" in
    arm64-v8a) target=aarch64-linux-android ;;
    armeabi-v7a) target=armv7a-linux-androideabi ;;
    x86) target=i686-linux-android ;;
    x86_64) target=x86_64-linux-android ;;
    *) printf 'Unsupported Android ABI: %s\n' "$abi" >&2; exit 2 ;;
esac
build=$(mktemp -d)
trap 'rm -rf -- "$build"' EXIT

"$ndk/ndk-build" -C "$usb/android" -j"$jobs" APP_ABI="$abi" APP_PLATFORM=android-30 \
    USE_PC_NAME=1 APP_BUILD_SCRIPT="$usb/android/jni/libusb.mk" NDK_OUT="$build/usb-obj" NDK_LIBS_OUT="$build/usb-lib"
library="$build/usb-lib/$abi/libusb-1.0.so"

mkdir -p "$build/include" "$build/pkgconfig" "$build/crypto"
cp -R "$crypto/." "$build/crypto/"
ln -s "$build/crypto" "$build/include/cryptopp"
# Modern NDKs dropped the legacy cpu-features helper. Use the Linux auxv path.
sed -i 's/defined(__ANDROID__)/0/g' "$build/crypto/cpu.cpp"
make -C "$build/crypto" -j"$jobs" static \
    CXX="$llvm/${target}30-clang++" AR="$llvm/llvm-ar" RANLIB="$llvm/llvm-ranlib" \
    CXXFLAGS="-O2 -fPIC -DNDEBUG -DCRYPTOPP_DISABLE_ASM"

cat > "$build/pkgconfig/libusb-1.0.pc" <<PC
Name: libusb
Description: Android libusb
Version: 1.0.29
Libs: -L$(dirname "$library") -lusb-1.0
Cflags: -I$usb/libusb
PC

# The upstream CMake target hard-codes a GNU-only library option.
cp -R "$odin" "$build/odin"
sed -i 's/odin4_static -static-libgcc -static-libstdc++/odin4_static/' "$build/odin/CMakeLists.txt"
printf '\n%s\n' 'target_link_options(odin4 PRIVATE [=[LINKER:-rpath,$ORIGIN]=])' >> "$build/odin/CMakeLists.txt"
PKG_CONFIG_LIBDIR="$build/pkgconfig" cmake -G Ninja -S "$build/odin" -B "$build/odin-build" \
    -DCMAKE_TOOLCHAIN_FILE="$ndk/build/cmake/android.toolchain.cmake" \
    -DANDROID_ABI="$abi" -DANDROID_PLATFORM=android-30 -DANDROID_STL=c++_static \
    -DODIN4_BUILD_GUI=OFF -DODIN4_BUILD_TESTS=OFF -DCMAKE_BUILD_TYPE=Release \
    -DCMAKE_CXX_FLAGS="-I$build/include -DCRYPTOPP_DISABLE_ASM" \
    -DCMAKE_EXE_LINKER_FLAGS="-L$(dirname "$library")" \
    -DCRYPTOPP_INCLUDE_DIR="$build/crypto" -DCRYPTOPP_STATIC_LIB="$build/crypto/libcryptopp.a"
cmake --build "$build/odin-build" --target odin4 -j"$jobs"
"$llvm/llvm-readelf" -d "$build/odin-build/odin4" | grep -F '[$ORIGIN]'
"$llvm/llvm-strip" -o "$output/odin4" "$build/odin-build/odin4"
install -m 644 "$library" "$output/libusb-1.0.so"
