package com.armos0;

import android.graphics.Bitmap;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;

/**
 * Minimal RFB (VNC) 3.8 istemcisi: QEMU'nun yerel VNC sunucusuna bağlanır.
 * Güvenlik: None. Kodlamalar: Raw, CopyRect, DesktopSize.
 */
public final class VncClient implements Runnable {

    public interface Listener {
        void onConnected(int width, int height);
        void onResized(int width, int height);
        void onFrame();
        void onClosed(String reason);
    }

    private final String host;
    private final int port;
    private final Listener listener;

    private Socket sock;
    private DataInputStream in;
    private OutputStream out;
    private Thread thread;
    private volatile boolean running;

    private final Object sendLock = new Object();

    // paylaşılan çerçeve tamponu (UI iş parçacığı çizer)
    private final Object frameLock = new Object();
    private volatile Bitmap bitmap;
    private int[] pixels;
    private int width, height;

    public VncClient(String host, int port, Listener l) {
        this.host = host;
        this.port = port;
        this.listener = l;
    }

    public void start() {
        running = true;
        thread = new Thread(this, "armos-vnc");
        thread.setDaemon(true);
        thread.start();
    }

    public void stop() {
        running = false;
        try { if (sock != null) sock.close(); } catch (Exception ignored) { }
    }

    public Bitmap getBitmap() {
        synchronized (frameLock) { return bitmap; }
    }

    public int getWidth() { return width; }
    public int getHeight() { return height; }

    // ---------------------------------------------------------------- çıkış mesajları

    private void sendFbur(boolean incremental, int x, int y, int w, int h) {
        try {
            synchronized (sendLock) {
                out.write(3);
                out.write(incremental ? 1 : 0);
                writeU16(x); writeU16(y); writeU16(w); writeU16(h);
                out.flush();
            }
        } catch (IOException ignored) { }
    }

    private void writeU16(int v) throws IOException {
        out.write((v >> 8) & 0xFF);
        out.write(v & 0xFF);
    }

    private void writeU32(int v) throws IOException {
        out.write((v >> 24) & 0xFF);
        out.write((v >> 16) & 0xFF);
        out.write((v >> 8) & 0xFF);
        out.write(v & 0xFF);
    }

    public void sendPointer(int mask, int x, int y) {
        if (!running || out == null) return;
        try {
            synchronized (sendLock) {
                out.write(5);
                out.write(mask & 0xFF);
                writeU16(x); writeU16(y);
                out.flush();
            }
        } catch (IOException ignored) { }
    }

    public void sendKey(int keysym, boolean down) {
        if (!running || out == null) return;
        try {
            synchronized (sendLock) {
                out.write(4);
                out.write(down ? 1 : 0);
                out.write(0);
                writeU32(keysym);
                out.flush();
            }
        } catch (IOException ignored) { }
    }

    // ---------------------------------------------------------------- ana döngü

    public void run() {
        String reason = "bağlantı kapandı";
        try {
            sock = new Socket();
            sock.connect(new InetSocketAddress(host, port), 5000);
            sock.setTcpNoDelay(true);
            in = new DataInputStream(new BufferedInputStream(sock.getInputStream(), 256 * 1024));
            out = new BufferedOutputStream(sock.getOutputStream(), 64 * 1024);

            // 1) sürüm
            String ver = readVersion();
            synchronized (sendLock) {
                out.write("RFB 003.008\n".getBytes("US-ASCII"));
                out.flush();
            }
            // 2) güvenlik türleri
            int n = in.readUnsignedByte();
            byte[] types = new byte[n];
            in.readFully(types);
            int chosen = 0;
            for (byte t : types) if (t == 1) chosen = 1;
            if (chosen == 0) throw new IOException("VNC sunucusu parolasız girişe izin vermiyor (türler: " + types.length + ")");
            synchronized (sendLock) {
                out.write(1);
                out.flush();
            }
            int sec = in.readInt();
            if (sec != 0) throw new IOException("VNC güvenlik sonucu: " + sec);

            // 3) ClientInit (shared=1)
            synchronized (sendLock) {
                out.write(1);
                out.flush();
            }
            // 4) ServerInit
            int w = in.readUnsignedShort();
            int h = in.readUnsignedShort();
            byte[] pf = new byte[16];
            in.readFully(pf);
            int nameLen = in.readInt();
            byte[] name = new byte[nameLen];
            in.readFully(name);

            // 5) SetPixelFormat: 32bpp, little-endian, truecolor, RGB888
            synchronized (sendLock) {
                out.write(0);
                out.write(0); out.write(0); out.write(0);
                out.write(32);       // bits-per-pixel
                out.write(24);       // depth
                out.write(0);        // big-endian
                out.write(1);        // true-colour
                writeU16(255); writeU16(255); writeU16(255);
                out.write(16); out.write(8); out.write(0);
                out.write(0); out.write(0); out.write(0);
                // SetEncodings: Raw(0), CopyRect(1), DesktopSize(-223)
                out.write(2); out.write(0);
                writeU16(3);
                writeU32(0);
                writeU32(1);
                writeU32(0xFFFFFF21);
                out.flush();
            }

            resize(w, h);
            if (listener != null) listener.onConnected(w, h);
            sendFbur(false, 0, 0, w, h);

            byte[] rectBuf = new byte[16 * 1024 * 1024];

            while (running) {
                int type = in.readUnsignedByte();
                switch (type) {
                    case 0: { // FramebufferUpdate
                        in.readUnsignedByte();
                        int nrects = in.readUnsignedShort();
                        boolean resized = false;
                        for (int i = 0; i < nrects && running; i++) {
                            int rx = in.readUnsignedShort();
                            int ry = in.readUnsignedShort();
                            int rw = in.readUnsignedShort();
                            int rh = in.readUnsignedShort();
                            int enc = in.readInt();
                            if (enc == 0) { // Raw
                                int need = rw * rh * 4;
                                if (rectBuf.length < need) rectBuf = new byte[need];
                                in.readFully(rectBuf, 0, need);
                                synchronized (frameLock) {
                                    if (pixels != null && rx + rw <= width && ry + rh <= height) {
                                        int k = 0;
                                        for (int yy = ry; yy < ry + rh; yy++) {
                                            int row = yy * width + rx;
                                            for (int xx = 0; xx < rw; xx++, k += 4) {
                                                int r = rectBuf[k] & 0xFF;
                                                int g = rectBuf[k + 1] & 0xFF;
                                                int b = rectBuf[k + 2] & 0xFF;
                                                pixels[row + xx] = 0xFF000000 | (r << 16) | (g << 8) | b;
                                            }
                                        }
                                    }
                                }
                            } else if (enc == 1) { // CopyRect
                                int sx = in.readUnsignedShort();
                                int sy = in.readUnsignedShort();
                                synchronized (frameLock) {
                                    if (pixels != null && sx + rw <= width && sy + rh <= height && rx + rw <= width && ry + rh <= height) {
                                        int[] tmp = new int[rw * rh];
                                        for (int yy = 0; yy < rh; yy++)
                                            System.arraycopy(pixels, (sy + yy) * width + sx, tmp, yy * rw, rw);
                                        for (int yy = 0; yy < rh; yy++)
                                            System.arraycopy(tmp, yy * rw, pixels, (ry + yy) * width + rx, rw);
                                    }
                                }
                            } else if (enc == 0xFFFFFF21 || enc == -223) { // DesktopSize (pseudo)
                                // QEMU yeni boyutu w/h alanlarinda gonderir; bazi sunucular x/y alaninda gonderir
                                int nw, nh;
                                if (rx >= 16 && ry >= 16) { nw = rx; nh = ry; } else { nw = rw; nh = rh; }
                                resize(nw, nh);
                                resized = true;
                            } else {
                                throw new IOException("desteklenmeyen VNC kodlaması: " + enc);
                            }
                        }
                        if (!resized) {
                            commit();
                            if (listener != null) listener.onFrame();
                            sendFbur(true, 0, 0, width, height);
                        } else {
                            if (listener != null) listener.onResized(width, height);
                            sendFbur(false, 0, 0, width, height);
                        }
                        break;
                    }
                    case 1: { // SetColourMapEntries
                        in.readUnsignedByte();
                        int pad = in.readUnsignedShort();
                        int count = in.readUnsignedShort();
                        in.skipBytes(count * 6);
                        break;
                    }
                    case 2: { // Bell
                        break;
                    }
                    case 3: { // ServerCutText
                        in.readUnsignedByte(); in.readUnsignedByte(); in.readUnsignedByte();
                        int len = in.readInt();
                        skipFully(len);
                        break;
                    }
                    default:
                        throw new IOException("bilinmeyen VNC mesajı: " + type);
                }
            }
        } catch (Throwable t) {
            if (running) reason = (t.getMessage() != null ? t.getMessage() : t.toString());
        } finally {
            running = false;
            try { if (sock != null) sock.close(); } catch (Exception ignored) { }
            if (listener != null) listener.onClosed(reason);
        }
    }

    private void skipFully(int len) throws IOException {
        int left = len;
        while (left > 0) {
            int s = in.skipBytes(left);
            if (s <= 0) { in.readByte(); s = 1; }
            left -= s;
        }
    }

    private String readVersion() throws IOException {
        byte[] b = new byte[12];
        in.readFully(b);
        return new String(b, "US-ASCII");
    }

    private void resize(int w, int h) {
        synchronized (frameLock) {
            if (w == width && h == height && bitmap != null) return;
            width = w;
            height = h;
            pixels = new int[w * h];
            for (int i = 0; i < pixels.length; i++) pixels[i] = 0xFF0B2233;
            bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            bitmap.setPixels(pixels, 0, w, 0, 0, w, h);
        }
    }

    private void commit() {
        synchronized (frameLock) {
            if (bitmap != null && pixels != null) bitmap.setPixels(pixels, 0, width, 0, 0, width, height);
        }
    }
}
