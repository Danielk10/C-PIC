#!/usr/bin/env bash
# Variables de compilación compartidas por las cinco ABI Android de C-PIC.
select_android_abi() {
    abi="$1"
    api=24
    case "$abi" in
        armeabi-v7a)
            bits=32; triple=armv7a-linux-androideabi; sysroot_lib=arm-linux-androideabi
            cpu=arm; machine=ARM
            ;;
        arm64-v8a)
            bits=64; triple=aarch64-linux-android; sysroot_lib=aarch64-linux-android
            cpu=aarch64; machine=AArch64
            ;;
        x86)
            bits=32; triple=i686-linux-android; sysroot_lib=i686-linux-android
            cpu=x86; machine='Intel 80386'
            ;;
        x86_64)
            bits=64; triple=x86_64-linux-android; sysroot_lib=x86_64-linux-android
            cpu=x86_64; machine='Advanced Micro Devices X86-64'
            ;;
        riscv64)
            bits=64; triple=riscv64-linux-android; sysroot_lib=riscv64-linux-android
            cpu=riscv64; machine=RISC-V; api=36
            ;;
        *)
            echo "ABI desconocida: $abi" >&2
            return 1
            ;;
    esac
    target="${triple}${api}"
    cc="$NDK_TOOLS/${target}-clang"
    cxx="$NDK_TOOLS/${target}-clang++"
    ar="$NDK_TOOLS/llvm-ar"
    ranlib="$NDK_TOOLS/llvm-ranlib"
    strip="$NDK_TOOLS/llvm-strip"
    readelf="$NDK_TOOLS/llvm-readelf"
    if [[ ! -x "$cc" ]]; then
        echo "ERROR: no existe el compilador NDK: $cc" >&2
        return 1
    fi
    destdir="${NATIVE_BUILD_DIR:?Define NATIVE_BUILD_DIR}/$abi/stage"
    stage_usr="$destdir$APP_PREFIX"
    build_dir="${NATIVE_BUILD_DIR}/$abi/build"
    jni="${JNI_OUTPUT:-$root/app/src/main/jniLibs}/$abi"
}
