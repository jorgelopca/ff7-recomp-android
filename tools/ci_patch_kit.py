#!/usr/bin/env python3
"""Cross-platform helper for CI & local fast builds of the Tactical Guide fork:
  1. prepare-deps: fetches minimal pinned header dependencies (parsing tools/setup.ps1
     and tools/fetch_deps.sh so upstream pin bumps work automatically) and runs FFNx
     Android header porting scripts.
  2. patch <official.apk>: extracts prebuilt assets/kit.zip from the official upstream
     FF7Recomp APK, compiles src/ffnx_port/companion.cpp with the Android NDK, replaces
     companion.cpp.o inside rt/libffnx.a in kit.zip, and bumps kit.version (keeping
     kit.liftversion intact so the device only re-links in seconds).
"""
import glob
import hashlib
import os
import platform
import re
import shutil
import subprocess
import sys
import tempfile
import urllib.request
import zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def run(cmd, cwd=None):
    print("+", " ".join(cmd), flush=True)
    subprocess.run(cmd, cwd=cwd, check=True)


def parse_setup_pins():
    text = open(os.path.join(ROOT, "tools", "setup.ps1"), encoding="utf-8").read()
    pins = {}
    pat = re.compile(
        r"name\s*=\s*'([^']+)';\s*url\s*=\s*'([^']+)';\s*rev\s*=\s*'([^']+)';\s*patches\s*=\s*(?:'([^']+)'|\$null)"
    )
    for m in pat.finditer(text):
        pins[m.group(1)] = (m.group(2), m.group(3), m.group(4))
    return pins


def parse_fetch_pins():
    text = open(os.path.join(ROOT, "tools", "fetch_deps.sh"), encoding="utf-8").read()
    pins = {}
    for m in re.finditer(r"^\s*pin\s+(\S+)\s+(https://\S+)\s+([0-9a-f]{40})", text, re.M):
        pins[m.group(1)] = (m.group(2), m.group(3))
    return pins


def pin_repo(dst, url, rev, patch_dir=None):
    if not os.path.exists(os.path.join(dst, ".git")):
        os.makedirs(dst, exist_ok=True)
        run(["git", "-C", dst, "init", "-q"])
        run(["git", "-C", dst, "remote", "add", "origin", url])
    cur = subprocess.run(["git", "-C", dst, "rev-parse", "HEAD"], capture_output=True, text=True)
    if cur.returncode != 0 or not cur.stdout.strip().startswith(rev):
        # Shallow fetch commit directly; fallback to full fetch for short SHA (like FFNx 8-char rev)
        r = subprocess.run(["git", "-C", dst, "fetch", "-q", "--depth", "1", "origin", rev])
        if r.returncode != 0:
            run(["git", "-C", dst, "fetch", "-q", "origin"])
            run(["git", "-C", dst, "checkout", "-q", "-f", rev])
        else:
            run(["git", "-C", dst, "-c", "advice.detachedHead=false", "checkout", "-q", "-f", "FETCH_HEAD"])
    else:
        run(["git", "-C", dst, "reset", "-q", "--hard", "HEAD"])
        run(["git", "-C", dst, "clean", "-qfd"])
    if patch_dir:
        full_pd = os.path.join(ROOT, patch_dir)
        for p in sorted(glob.glob(os.path.join(full_pd, "*.patch"))):
            run(["git", "-C", dst, "apply", "--ignore-whitespace", "--whitespace=nowarn", p])


def prepare_deps():
    sp = parse_setup_pins()
    fp = parse_fetch_pins()

    # 1. Core toolkits needed to compile companion.cpp
    for name in ("pcrecomp", "FFNx", "bx", "bimg", "bgfx"):
        if name not in sp:
            sys.exit(f"Missing pin for {name} in tools/setup.ps1")
        url, rev, pdir = sp[name]
        # Skip bgfx patches (only headers needed)
        pin_repo(os.path.join(ROOT, "external", name), url, rev, pdir if name in ("pcrecomp", "FFNx") else None)

    # 2. Port FFNx headers to Android 32-bit guest layout
    for arg in ("gptr", "casts", "calls", "overrides"):
        run([sys.executable, "-I", os.path.join(ROOT, "tools", "ffnx_port.py"), arg])
    run([sys.executable, "-I", os.path.join(ROOT, "tools", "ffnx_edit_android.py")])

    # 3. LZMA sources (needed for libff7launcher.so)
    lzma_dir = os.path.join(ROOT, "external", "deps", "lzma")
    os.makedirs(lzma_dir, exist_ok=True)
    lzma_files = (
        "LzmaDec.c LzmaDec.h 7zTypes.h Precomp.h Compiler.h 7zWindows.h 7z.h 7zArcIn.c "
        "7zBuf.c 7zBuf.h 7zCrc.c 7zCrc.h 7zCrcOpt.c 7zDec.c 7zStream.c 7zAlloc.c 7zAlloc.h "
        "7zFile.c 7zFile.h Bcj2.c Bcj2.h Bra.c Bra.h Bra86.c BraIA64.c CpuArch.c CpuArch.h "
        "Delta.c Delta.h Lzma2Dec.c Lzma2Dec.h RotateDefs.h Alloc.h"
    ).split()
    for f in lzma_files:
        dst = os.path.join(lzma_dir, f)
        if not os.path.exists(dst):
            urllib.request.urlretrieve("https://raw.githubusercontent.com/ip7z/7zip/24.09/C/" + f, dst)

    # 4. Header deps for launcher + companion.cpp
    for name in ("pugixml", "tomlplusplus", "xxhash"):
        url, rev = fp[name]
        pin_repo(os.path.join(ROOT, "external", "deps", name), url, rev)

    print("prepare-deps OK")


def find_ndk_bin():
    # Read ndkVersion from android/app/build.gradle
    bg = open(os.path.join(ROOT, "android", "app", "build.gradle"), encoding="utf-8").read()
    m = re.search(r"ndkVersion\s+'([^']+)'", bg)
    ndk_ver = m.group(1) if m else "28.2.13676358"
    ndk = os.environ.get("ANDROID_NDK_HOME") or os.environ.get("NDK")
    if not ndk:
        sdk = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
        if sdk:
            ndk = os.path.join(sdk, "ndk", ndk_ver)
    if not ndk or not os.path.isdir(ndk):
        sys.exit(f"Android NDK not found (expected {ndk})")
    host = "windows-x86_64" if platform.system() == "Windows" else "linux-x86_64"
    return os.path.join(ndk, "toolchains", "llvm", "prebuilt", host, "bin")


def extract_official_apk(apk_path):
    apk_assets = os.path.join(ROOT, "build", "apk-assets")
    dev_assets = os.path.join(ROOT, "build", "device-kit", "assets")
    dev_jni = os.path.join(ROOT, "build", "device-kit", "jni", "arm64-v8a")
    for d in (apk_assets, dev_assets, dev_jni):
        if os.path.isdir(d):
            shutil.rmtree(d)
        os.makedirs(d, exist_ok=True)
    keep_jni = {"libllvm.so", "libpyrun.so", "libpython3.14.so", "libcapstone.so", "librashader.so"}
    with zipfile.ZipFile(apk_path) as z:
        for n in z.namelist():
            if n.startswith("assets/ffnx/") or n.startswith("assets/modsdata/"):
                dst = os.path.join(apk_assets, n[len("assets/"):])
                os.makedirs(os.path.dirname(dst), exist_ok=True)
                with open(dst, "wb") as f:
                    f.write(z.read(n))
            elif n in ("assets/kit.zip", "assets/kit.version", "assets/kit.liftversion", "assets/kit.compileversion"):
                dst = os.path.join(dev_assets, os.path.basename(n))
                with open(dst, "wb") as f:
                    f.write(z.read(n))
            elif n.startswith("lib/arm64-v8a/") and os.path.basename(n) in keep_jni:
                dst = os.path.join(dev_jni, os.path.basename(n))
                with open(dst, "wb") as f:
                    f.write(z.read(n))
    print(f"Extracted prebuilt assets & kit.zip from {apk_path}")


def patch_kit(apk_path):
    extract_official_apk(apk_path)
    ndk_bin = find_ndk_bin()
    is_win = platform.system() == "Windows"
    clangxx = os.path.join(ndk_bin, "aarch64-linux-android29-clang++" + (".cmd" if is_win else ""))
    llvm_ar = os.path.join(ndk_bin, "llvm-ar" + (".exe" if is_win else ""))
    llvm_strip = os.path.join(ndk_bin, "llvm-strip" + (".exe" if is_win else ""))

    os.makedirs(os.path.join(ROOT, "build"), exist_ok=True)
    out_o = os.path.join(ROOT, "build", "companion.cpp.o")
    cmd = [
        clangxx, "-c", os.path.join(ROOT, "src", "ffnx_port", "companion.cpp"),
        "-o", out_o,
        "-std=c++20", "-O2", "-fPIC",
        '-DVERSION="1.25.2-ff7recomp"', "-DDIRECTINPUT_VERSION=0x0800", "-DNOMINMAX", "-DFFNX_ANDROID=1",
        "-DRECOMP_FLAT_MEMORY", "-DRECOMP_STRICT_ICALL",
        "-include", os.path.join(ROOT, "src", "ffnx_port", "include", "ffnx_prelude.h"),
        "-fno-delete-null-pointer-checks", "-fno-strict-aliasing", "-fsigned-char",
        "-ferror-limit=10", "-fms-extensions", "-Wno-microsoft", "-Wno-invalid-offsetof",
        "-Wno-writable-strings", "-Wno-unused-value", "-Wno-format", "-Wno-c++11-narrowing-const-reference",
        "-I" + os.path.join(ROOT, "src", "ffnx_port", "include"),
        "-I" + os.path.join(ROOT, "src", "ffnx_port", "include_stub_ffmpeg"),
        "-I" + os.path.join(ROOT, "src", "ffnx_bridge"),
        "-I" + os.path.join(ROOT, "external", "FFNx", "src"),
        "-I" + os.path.join(ROOT, "external", "deps", "tomlplusplus", "include"),
        "-I" + os.path.join(ROOT, "external", "deps", "xxhash"),
        "-I" + os.path.join(ROOT, "external", "deps", "pugixml", "src"),
        "-I" + os.path.join(ROOT, "external", "bgfx", "include"),
        "-I" + os.path.join(ROOT, "external", "bx", "include"),
        "-I" + os.path.join(ROOT, "external", "bimg", "include"),
        "-I" + os.path.join(ROOT, "src", "host"),
        "-I" + os.path.join(ROOT, "src", "interp"),
        "-I" + os.path.join(ROOT, "src", "mods"),
        "-I" + os.path.join(ROOT, "external", "pcrecomp", "runtime", "recomp32"),
        "-I" + os.path.join(ROOT, "external", "pcrecomp", "runtime", "win32hle"),
    ]
    run(cmd)
    run([llvm_strip, "--strip-debug", out_o])

    kit_zip = os.path.join(ROOT, "build", "device-kit", "assets", "kit.zip")
    kit_version = os.path.join(ROOT, "build", "device-kit", "assets", "kit.version")
    with tempfile.TemporaryDirectory() as td:
        with zipfile.ZipFile(kit_zip, "r") as zin:
            ffnx_a = zin.extract("rt/libffnx.a", td)
            members = subprocess.check_output([llvm_ar, "t", ffnx_a], text=True).splitlines()
            if not any(os.path.basename(m) == "companion.cpp.o" for m in members):
                sys.exit("companion.cpp.o not found in rt/libffnx.a")
            obj_copy = os.path.join(td, "companion.cpp.o")
            shutil.copy2(out_o, obj_copy)
            run([llvm_ar, "r", ffnx_a, obj_copy])
            run([llvm_ar, "s", ffnx_a])

            new_ffnx_bytes = open(ffnx_a, "rb").read()
            new_ver = hashlib.sha256(new_ffnx_bytes).hexdigest()[:16]

            tmp_zip = kit_zip + ".tmp"
            with zipfile.ZipFile(tmp_zip, "w", zipfile.ZIP_DEFLATED, compresslevel=6) as zout:
                for info in zin.infolist():
                    if info.filename == "rt/libffnx.a":
                        zout.writestr(info, new_ffnx_bytes)
                    elif info.filename == "VERSION":
                        zout.writestr(info, new_ver + "\n")
                    else:
                        zout.writestr(info, zin.read(info.filename))
        os.replace(tmp_zip, kit_zip)
        with open(kit_version, "w", encoding="utf-8") as f:
            f.write(new_ver + "\n")
    print(f"Patched kit.zip cleanly! New kit.version = {new_ver}")


if __name__ == "__main__":
    if len(sys.argv) < 2:
        sys.exit("Usage: ci_patch_kit.py prepare-deps | patch <official.apk>")
    if sys.argv[1] == "prepare-deps":
        prepare_deps()
    elif sys.argv[1] == "patch" and len(sys.argv) >= 3:
        patch_kit(sys.argv[2])
    else:
        sys.exit("Unknown arguments")
