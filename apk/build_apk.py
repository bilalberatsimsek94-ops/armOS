"""armOS APK derleyicisi (Gradle'siz): aapt2 + javac + d8 + zipalign + apksigner.
Kullanim: python -X utf8 apk/build_apk.py [--no-assets] [--debug]"""
import os, sys, subprocess, shutil, glob, time

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
SDK = r"E:\armOS-build\sdk\android-sdk"
BT = os.path.join(SDK, "build-tools", "34.0.0")
PLATFORM = os.path.join(SDK, "platforms", "android-34", "android.jar")
JDK = r"E:\armOS-build\sdk\jdk17"
JAVAC = os.path.join(JDK, "bin", "javac.exe")
KEYTOOL = os.path.join(JDK, "bin", "keytool.exe")
AAPT2 = os.path.join(BT, "aapt2.exe")
ZIPALIGN = os.path.join(BT, "zipalign.exe")
APKSIGNER = os.path.join(BT, "apksigner.bat")
D8 = os.path.join(BT, "d8.bat")
BUILD = os.path.join(HERE, "build")
DIST = os.path.join(ROOT, "dist")
KS = os.path.join(HERE, "armos.keystore")
KS_PASS = "armos123"
KS_ALIAS = "armos"

def run(cmd, env=None, cwd=None, check=True):
    e = os.environ.copy()
    e["JAVA_HOME"] = JDK
    if env: e.update(env)
    print(">", " ".join('"%s"' % c if " " in c else c for c in cmd)[:220], flush=True)
    r = subprocess.run(cmd, env=e, cwd=cwd, capture_output=True, text=True, errors="replace")
    if r.stdout.strip(): print(r.stdout[-3000:])
    if r.returncode != 0:
        print(r.stderr[-6000:])
        if check: raise SystemExit("HATA: komut basarisiz: %s" % cmd[0])
    return r

def main():
    with_assets = "--no-assets" not in sys.argv
    shutil.rmtree(BUILD, ignore_errors=True)
    os.makedirs(BUILD); os.makedirs(DIST, exist_ok=True)
    gen = os.path.join(BUILD, "gen"); classes = os.path.join(BUILD, "classes"); dex = os.path.join(BUILD, "dex")
    os.makedirs(gen); os.makedirs(classes); os.makedirs(dex)

    # 1) kaynaklar
    res_zip = os.path.join(BUILD, "res.zip")
    run([AAPT2, "compile", "--dir", os.path.join(HERE, "res"), "-o", res_zip])

    # 2) baglama + R.java + varliklar
    link_apk = os.path.join(BUILD, "linked.apk")
    cmd = [AAPT2, "link", "-I", PLATFORM, "--manifest", os.path.join(HERE, "AndroidManifest.xml"), "-o", link_apk,
           "--java", gen, "-R", res_zip, "--min-sdk-version", "21", "--target-sdk-version", "28",
           "--version-code", "1", "--version-name", "1.0", "--auto-add-overlay"]
    assets = os.path.join(HERE, "assets")
    if with_assets:
        if not os.path.exists(os.path.join(assets, "disk.img.gz")):
            raise SystemExit("assets eksik: once make_apk_assets.py calistirin")
        cmd += ["-A", assets]
    run(cmd)

    # 3) javac
    srcs = glob.glob(os.path.join(HERE, "src", "**", "*.java"), recursive=True) + glob.glob(os.path.join(gen, "**", "*.java"), recursive=True)
    run([JAVAC, "-source", "8", "-target", "8", "-encoding", "UTF-8", "-nowarn", "-bootclasspath", PLATFORM, "-cp", PLATFORM, "-d", classes] + srcs)

    # 4) d8
    class_files = glob.glob(os.path.join(classes, "**", "*.class"), recursive=True)
    run([D8, "--release", "--min-api", "21", "--lib", PLATFORM, "--output", dex] + class_files)

    # 5) dex'i APK'ya ekle
    import zipfile
    merged = os.path.join(BUILD, "merged.apk")
    with zipfile.ZipFile(link_apk, "r") as zin, zipfile.ZipFile(merged, "w") as zout:
        names = set()
        for item in zin.infolist():
            data = zin.read(item.filename)
            zout.writestr(item, data)
            names.add(item.filename)
        for f in sorted(os.listdir(dex)):
            if f.endswith(".dex"):
                zout.write(os.path.join(dex, f), f)

    # 6) zipalign
    aligned = os.path.join(BUILD, "aligned.apk")
    run([ZIPALIGN, "-f", "-p", "4", merged, aligned])

    # 7) imzalama
    if not os.path.exists(KS):
        run([KEYTOOL, "-genkeypair", "-keystore", KS, "-alias", KS_ALIAS, "-keyalg", "RSA", "-keysize", "2048",
             "-validity", "10000", "-storepass", KS_PASS, "-keypass", KS_PASS, "-dname", "CN=armOS, O=armOS, C=TR"])
    out = os.path.join(DIST, "armOS-1.0.apk")
    run([APKSIGNER, "sign", "--ks", KS, "--ks-key-alias", KS_ALIAS, "--ks-pass", "pass:" + KS_PASS, "--key-pass", "pass:" + KS_PASS,
         "--min-sdk-version", "21", "--v1-signing-enabled", "true", "--v2-signing-enabled", "true", "--v3-signing-enabled", "true",
         "--out", out, aligned])
    print("APK:", out, "%.1f MB" % (os.path.getsize(out) / 1e6), flush=True)
    run([APKSIGNER, "verify", "--verbose", "--min-sdk-version", "21", out])
    r = run([AAPT2, "dump", "badging", out], check=False)
    for line in r.stdout.splitlines():
        if any(k in line for k in ("package:", "sdkVersion", "targetSdkVersion", "application-label", "launchable-activity", "native-code")):
            print("  ", line)

if __name__ == "__main__":
    main()
