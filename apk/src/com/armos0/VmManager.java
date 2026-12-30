package com.armos0;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * armOS VM yöneticisi: varlıkları (payload, disk imajı, çekirdek) çıkarır ve
 * Termux QEMU ikilisini (Android 5/6 uyumluluk shim'i ile) çalıştırır.
 */
public final class VmManager {

    public static final String ASSET_VERSION = "3";
    public static final int VNC_PORT = 5900;
    public static final int QMP_PORT = 4444;
    public static final int RAM_CHOICES[] = {1024, 768, 512};
    public static final int SMP = 2;

    public int ramMb() {
        return ctx.getSharedPreferences("armos", 0).getInt("ram", 1024);
    }

    public int nextRamMb() {
        int cur = ramMb();
        int nxt = RAM_CHOICES[0];
        for (int i = 0; i < RAM_CHOICES.length; i++) {
            if (RAM_CHOICES[i] == cur) nxt = RAM_CHOICES[(i + 1) % RAM_CHOICES.length];
        }
        ctx.getSharedPreferences("armos", 0).edit().putInt("ram", nxt).commit();
        return nxt;
    }

    public interface Progress {
        void onProgress(int percent, String message);
    }

    private static VmManager instance;

    private final Context ctx;
    private Process proc;
    private Thread logThread;
    private String lastError = "";

    private VmManager(Context c) {
        ctx = c.getApplicationContext();
    }

    public static synchronized VmManager get(Context c) {
        if (instance == null) instance = new VmManager(c);
        return instance;
    }

    public File filesDir() { return ctx.getFilesDir(); }
    public File prefix() { return new File(filesDir(), "usr"); }
    public File arosDir() { return new File(filesDir(), "aros"); }
    public File diskImage() { return new File(arosDir(), "disk.img"); }
    public File qemuBin() { return new File(prefix(), "usr/bin/qemu-system-aarch64"); }
    public File logFile() { return new File(arosDir(), "qemu.log"); }
    public String lastError() { return lastError; }

    public boolean isPrepared() {
        File aros = arosDir();
        File marker = new File(prefix(), ".payload-" + ASSET_VERSION);
        return marker.exists()
                && new File(aros, "vmlinuz-virt").exists()
                && new File(aros, "initramfs-armos.gz").exists()
                && diskImage().exists()
                && qemuBin().exists();
    }

    public synchronized boolean isRunning() {
        if (proc == null) return false;
        try {
            proc.exitValue();
            return false;
        } catch (IllegalThreadStateException e) {
            return true;
        }
    }

    // ------------------------------------------------------------------ hazırlık

    public synchronized void prepare(Progress p) throws IOException {
        File files = filesDir();
        File prefix = prefix();
        File aros = arosDir();
        if (!aros.exists()) aros.mkdirs();
        File marker = new File(prefix, ".payload-" + ASSET_VERSION);

        if (!marker.exists()) {
            p.onProgress(0, "armOS bileşenleri çıkarılıyor...");
            if (prefix.exists()) deleteTree(prefix);
            prefix.mkdirs();
            unzipPayload(p);
            copyAsset("libarmoscompat.so", new File(prefix, "usr/lib/libarmoscompat.so"));
            copyAsset("vmlinuz-virt", new File(aros, "vmlinuz-virt"));
            copyAsset("initramfs-armos.gz", new File(aros, "initramfs-armos.gz"));
            new FileOutputStream(marker).close();
        }

        if (!diskImage().exists()) {
            p.onProgress(0, "Disk imajı hazırlanıyor (ilk açılış, 1-2 dakika)...");
            File tmp = new File(aros, "disk.img.part");
            if (tmp.exists()) tmp.delete();
            extractDiskSparse(new File(aros, "disk.img.gz"), tmp, p);
            if (!tmp.renameTo(diskImage())) throw new IOException("disk imajı taşınamadı");
        }
        new File(aros, "disk.img.gz").delete();

        // kernel/initrd her sürümde tazelenir (küçük dosyalar)
        if (!new File(aros, "vmlinuz-virt").exists()) copyAsset("vmlinuz-virt", new File(aros, "vmlinuz-virt"));
        if (!new File(aros, "initramfs-armos.gz").exists()) copyAsset("initramfs-armos.gz", new File(aros, "initramfs-armos.gz"));
        new File(prefix, "usr/bin/qemu-system-aarch64").setExecutable(true, false);
        new File(prefix, "usr/lib/libarmoscompat.so").setExecutable(true, false);
        p.onProgress(100, "Hazır");
    }

    private void unzipPayload(Progress p) throws IOException {
        File files = filesDir();
        long total = 0, done = 0;
        try {
            total = ctx.getAssets().openFd("payload.zip").getLength();
        } catch (Exception e) {
            total = 0;
        }
        byte[] buf = new byte[64 * 1024];
        ZipInputStream zis = new ZipInputStream(new java.io.BufferedInputStream(ctx.getAssets().open("payload.zip"), 128 * 1024));
        int lastPct = -1;
        try {
            ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                File out = new File(files, e.getName());
                if (e.isDirectory()) {
                    out.mkdirs();
                    continue;
                }
                File parent = out.getParentFile();
                if (parent != null && !parent.exists()) parent.mkdirs();
                FileOutputStream fos = new FileOutputStream(out);
                int n;
                while ((n = zis.read(buf)) > 0) {
                    fos.write(buf, 0, n);
                    done += n;
                }
                fos.close();
                zis.closeEntry();
                boolean exec = e.getName().startsWith("usr/bin/") || e.getName().startsWith("usr/lib/")
                        || e.getName().startsWith("usr/libexec/");
                if (exec) out.setExecutable(true, false);
                if (total > 0) {
                    int pct = (int) Math.min(99, done * 100 / total);
                    if (pct != lastPct) {
                        lastPct = pct;
                        p.onProgress(pct, "armOS bileşenleri çıkarılıyor... %" + pct);
                    }
                }
            }
        } finally {
            try { zis.close(); } catch (Exception ignored) { }
        }
    }

    private void copyAsset(String name, File dst) throws IOException {
        File parent = dst.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        InputStream in = ctx.getAssets().open(name);
        FileOutputStream out = new FileOutputStream(dst);
        byte[] buf = new byte[128 * 1024];
        int n;
        try {
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        } finally {
            in.close();
            out.close();
        }
        dst.setReadable(true, false);
    }

    /** disk.img.gz -> seyrek (sparse) disk.img: sıfır blokları diske yazılmaz. */
    private void extractDiskSparse(File gz, File out, Progress p) throws IOException {
        long gzLen = 0;
        try {
            gzLen = ctx.getAssets().openFd("disk.img.gz").getLength();
        } catch (Exception e) {
            gzLen = 0;
        }
        if (gzLen == 0) {
            // asset sıkıştırılmış (APK içinde deflate) olabilir; ilerleme yüzdesi kaba tahminle
            gzLen = 260L * 1024 * 1024;
        }
        GZIPInputStream gzis = new GZIPInputStream(new java.io.BufferedInputStream(ctx.getAssets().open("disk.img.gz"), 256 * 1024), 256 * 1024);
        RandomAccessFile raf = new RandomAccessFile(out, "rw");
        raf.setLength(0);
        byte[] buf = new byte[256 * 1024];
        long pos = 0, pendingZeros = 0, gzRead = 0;
        int lastPct = -1;
        long nextReport = 0;
        try {
            int n;
            while ((n = gzis.read(buf)) > 0) {
                if (isAllZero(buf, n)) {
                    pendingZeros += n;
                } else {
                    if (pendingZeros > 0) {
                        pos += pendingZeros;
                        pendingZeros = 0;
                        raf.seek(pos);
                    }
                    raf.write(buf, 0, n);
                    pos += n;
                }
                if (gzLen > 0) {
                    // gz okuma ~ sıkıştırılmış boyutla orantılı değil; yine de kaba ilerleme için sıkıştırma oranı ~0.08 varsay
                    gzRead = (long) (pos * 0.08);
                    if (gzRead >= nextReport) {
                        nextReport = gzRead + 8L * 1024 * 1024;
                        int pct = (int) Math.min(99, gzRead * 100 / gzLen);
                        if (pct != lastPct) {
                            lastPct = pct;
                            p.onProgress(pct, "Disk imajı hazırlanıyor (ilk açılış) %" + pct);
                        }
                    }
                }
            }
            if (pendingZeros > 0) {
                pos += pendingZeros;
                raf.seek(pos - 1);
                raf.write(0);
            }
            raf.setLength(pos);
        } finally {
            try { gzis.close(); } catch (Exception ignored) { }
            try { raf.close(); } catch (Exception ignored) { }
        }
    }

    private static boolean isAllZero(byte[] b, int n) {
        for (int i = 0; i < n; i++) if (b[i] != 0) return false;
        return true;
    }

    private static void deleteTree(File f) {
        if (f.isDirectory()) {
            File[] kids = f.listFiles();
            if (kids != null) for (File k : kids) deleteTree(k);
        }
        f.delete();
    }

    // ------------------------------------------------------------------ VM kontrol

    public synchronized boolean startVm() {
        if (isRunning()) return true;
        lastError = "";
        try {
            File files = filesDir(), prefix = prefix(), aros = arosDir();
            File home = new File(files, "home");
            new File(home, ".config").mkdirs();
            new File(prefix, "tmp").mkdirs();
            File log = logFile();
            if (log.exists()) log.delete();

            List<String> cmd = new ArrayList<String>();
            cmd.add(qemuBin().getAbsolutePath());
            cmd.addAll(Arrays.asList(
                    "-name", "armOS",
                    "-M", "virt", "-cpu", "max",
                    "-m", String.valueOf(ramMb()), "-smp", String.valueOf(SMP),
                    "-display", "none", "-vnc", "127.0.0.1:" + (VNC_PORT - 5900),
                    "-device", "virtio-gpu-pci",
                    "-device", "qemu-xhci", "-device", "usb-kbd", "-device", "usb-tablet",
                    "-kernel", new File(aros, "vmlinuz-virt").getAbsolutePath(),
                    "-initrd", new File(aros, "initramfs-armos.gz").getAbsolutePath(),
                    "-append", "console=ttyAMA0 root=/dev/vda3 rw quiet loglevel=3",
                    "-drive", "file=" + diskImage().getAbsolutePath() + ",if=virtio,format=raw,cache=writeback",
                    "-netdev", "user,id=n0", "-device", "virtio-net-device,netdev=n0",
                    "-qmp", "tcp:127.0.0.1:" + QMP_PORT + ",server=on,wait=off",
                    "-serial", "file:" + new File(aros, "serial.log").getAbsolutePath(),
                    "-rtc", "base=utc"
            ));

            ProcessBuilder pb = new ProcessBuilder(cmd);
            pb.directory(aros);
            Map<String, String> env = pb.environment();
            env.put("HOME", home.getAbsolutePath());
            env.put("PREFIX", prefix.getAbsolutePath());
            env.put("LD_LIBRARY_PATH", new File(prefix, "usr/lib").getAbsolutePath());
            env.put("LD_PRELOAD", new File(prefix, "usr/lib/libarmoscompat.so").getAbsolutePath());
            env.put("PATH", new File(prefix, "usr/bin").getAbsolutePath() + ":/system/bin:/system/xbin");
            env.put("TMPDIR", new File(prefix, "tmp").getAbsolutePath());
            env.put("ANDROID_DATA", "/data");
            env.put("ANDROID_ROOT", "/system");
            env.put("LANG", "C.UTF-8");
            env.put("TERM", "xterm-256color");
            env.put("ARMOS", "1");
            pb.redirectErrorStream(true);

            final Process pr = pb.start();
            proc = pr;
            final FileOutputStream fos = new FileOutputStream(log, true);
            logThread = new Thread(new Runnable() {
                public void run() {
                    try {
                        InputStream in = pr.getInputStream();
                        byte[] b = new byte[4096];
                        int n;
                        while ((n = in.read(b)) > 0) {
                            fos.write(b, 0, n);
                        }
                    } catch (Exception ignored) {
                    } finally {
                        try { fos.close(); } catch (Exception ignored) { }
                    }
                }
            }, "armos-qemu-log");
            logThread.setDaemon(true);
            logThread.start();
            return true;
        } catch (Throwable t) {
            lastError = t.toString();
            proc = null;
            return false;
        }
    }

    public synchronized void stopVm() {
        if (proc == null) return;
        try {
            qmp("{\"execute\":\"quit\"}");
        } catch (Throwable ignored) { }
        try {
            Thread.sleep(500);
        } catch (InterruptedException ignored) { }
        try {
            proc.destroy();
        } catch (Throwable ignored) { }
        proc = null;
    }

    public void resetVm() {
        try {
            qmp("{\"execute\":\"system_reset\"}");
        } catch (Throwable ignored) { }
    }

    public String logTail(int maxBytes) {
        File log = logFile();
        if (!log.exists()) return "";
        RandomAccessFile raf = null;
        try {
            raf = new RandomAccessFile(log, "r");
            long len = raf.length();
            long start = Math.max(0, len - maxBytes);
            raf.seek(start);
            byte[] b = new byte[(int) (len - start)];
            raf.readFully(b);
            return new String(b, "UTF-8");
        } catch (Throwable t) {
            return "";
        } finally {
            if (raf != null) try { raf.close(); } catch (Exception ignored) { }
        }
    }

    /** QMP (QEMU Machine Protocol) üzerinden komut gönderir. */
    public synchronized String qmp(String... commands) throws IOException {
        Socket s = new Socket();
        try {
            s.connect(new InetSocketAddress("127.0.0.1", QMP_PORT), 3000);
            s.setSoTimeout(4000);
            BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream(), "UTF-8"));
            OutputStream o = s.getOutputStream();
            r.readLine(); // karşılama
            o.write("{\"execute\":\"qmp_capabilities\"}\n".getBytes("UTF-8"));
            o.flush();
            readReturn(r);
            String last = "";
            for (String c : commands) {
                o.write((c + "\n").getBytes("UTF-8"));
                o.flush();
                last = readReturn(r);
            }
            return last;
        } finally {
            try { s.close(); } catch (Exception ignored) { }
        }
    }

    private static String readReturn(BufferedReader r) throws IOException {
        String line;
        while ((line = r.readLine()) != null) {
            String t = line.trim();
            if (t.startsWith("{\"return\"") || t.startsWith("{\"error\"")) return t;
        }
        return "";
    }

    /** QMP üzerinden HMP (insan komutu) çalıştırır. */
    public String hmp(String command) {
        try {
            return qmp("{\"execute\":\"human-monitor-command\",\"arguments\":{\"command-line\":" + jsonString(command) + "}}");
        } catch (Throwable t) {
            return "QMP hatası: " + t;
        }
    }

    private static String jsonString(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"' || c == '\\') sb.append('\\').append(c);
            else if (c == '\n') sb.append("\\n");
            else sb.append(c);
        }
        return sb.append('"').toString();
    }
}
