import subprocess, os, sys
HERE = os.path.dirname(os.path.abspath(__file__))
NDK = r"E:\armOS-build\ndk\android-ndk-r27c\toolchains\llvm\prebuilt\windows-x86_64\bin"
clang = os.path.join(NDK, "clang.exe")
cmd = [clang, "--target=aarch64-linux-android21", "-shared", "-fPIC", "-O2", "-Wall", "-Wno-unused-parameter",
       "-Wl,--no-undefined", "-Wl,-soname,libarmoscompat.so", "-o", "libarmoscompat.so", "compat.c", "compat_asm.S", "-llog", "-ldl"]
r = subprocess.run(cmd, cwd=HERE, capture_output=True, text=True)
print(r.returncode); print(r.stdout[-2000:]); print(r.stderr[-4000:])
if r.returncode == 0:
    print("size", os.path.getsize(os.path.join(HERE, "libarmoscompat.so")))
