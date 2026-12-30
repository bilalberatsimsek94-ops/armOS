package com.armos0;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;

/**
 * VNC görüntüsünü çizen ve dokunmatik/klavye girişini VNC'ye ileten görünüm.
 * Tek dokunma = sol tık; sürükleme = sol tuşla sürükleme; uzun basma = sağ tık;
 * iki parmakla dokunma = sağ tık.
 */
public final class VncView extends View implements VncClient.Listener {

    public interface StatusListener {
        void onVncConnected(int w, int h);
        void onVncResized(int w, int h);
        void onVncClosed(String reason);
    }

    // X11 keysym sabitleri
    public static final int KS_BACKSPACE = 0xFF08, KS_TAB = 0xFF09, KS_RETURN = 0xFF0D, KS_ESCAPE = 0xFF1B;
    public static final int KS_HOME = 0xFF50, KS_LEFT = 0xFF51, KS_UP = 0xFF52, KS_RIGHT = 0xFF53, KS_DOWN = 0xFF54;
    public static final int KS_PRIOR = 0xFF55, KS_NEXT = 0xFF56, KS_END = 0xFF57, KS_INSERT = 0xFF63, KS_DELETE = 0xFFFF;
    public static final int KS_SHIFT_L = 0xFFE1, KS_CONTROL_L = 0xFFE3, KS_ALT_L = 0xFFE9, KS_SUPER_L = 0xFFEB;

    private VncClient vnc;
    private StatusListener status;

    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint bg = new Paint();
    private final Rect dst = new Rect();
    private final int[] loc = new int[2];

    private float scale = 1f;
    private float offX = 0, offY = 0;
    private boolean fitDirty = true;

    // dokunma durumu
    private static final int MODE_NONE = 0, MODE_LEFT = 1, MODE_MOVE = 2;
    private int mode = MODE_NONE;
    private float downX, downY;
    private long downTime;
    private boolean longPressFired;
    private boolean multiTouch;
    private boolean movedEnough;
    private final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable longPress = new Runnable() {
        public void run() {
            if (mode == MODE_LEFT && !movedEnough && !multiTouch && !longPressFired) {
                longPressFired = true;
                // sağ tık: sol tuşu bırak, sağ tuşa bas-bırak
                int[] p = toRemote(lastX, lastY);
                vnc.sendPointer(0, p[0], p[1]);
                vnc.sendPointer(4, p[0], p[1]);
                vnc.sendPointer(0, p[0], p[1]);
                mode = MODE_NONE;
            }
        }
    };
    private float lastX, lastY;

    // değiştirici (sticky) tuşlar
    private boolean ctrlDown, altDown, shiftDown, superDown;

    public VncView(Context c) {
        super(c);
        setFocusable(true);
        setFocusableInTouchMode(true);
        setBackgroundColor(Color.BLACK);
    }

    public void setStatusListener(StatusListener l) { status = l; }

    public void connect(String host, int port) {
        disconnect();
        vnc = new VncClient(host, port, this);
        vnc.start();
    }

    public void disconnect() {
        if (vnc != null) {
            vnc.stop();
            vnc = null;
        }
        invalidate();
    }

    public boolean isConnected() { return vnc != null && vnc.getBitmap() != null; }

    public int remoteWidth() { return vnc != null ? vnc.getWidth() : 0; }
    public int remoteHeight() { return vnc != null ? vnc.getHeight() : 0; }

    // ---------------------------------------------------------------- çizim

    @Override
    protected void onDraw(Canvas canvas) {
        canvas.drawColor(Color.BLACK);
        Bitmap bm = vnc != null ? vnc.getBitmap() : null;
        if (bm == null) {
            paint.setColor(0xFF0B2233);
            paint.setStyle(Paint.Style.FILL);
            return;
        }
        if (fitDirty || dst.width() != getWidth() || dst.height() != getHeight()) {
            fitDirty = false;
            // fit ölçeği
            float sx = (float) getWidth() / bm.getWidth();
            float sy = (float) getHeight() / bm.getHeight();
            scale = Math.min(sx, sy);
            // çok küçük ekranlarda (ör. 320px genişlik) en-boy farkını yok say: tam sığdır
            offX = (getWidth() - bm.getWidth() * scale) / 2f;
            offY = (getHeight() - bm.getHeight() * scale) / 2f;
        }
        dst.set(Math.round(offX), Math.round(offY), Math.round(offX + bm.getWidth() * scale), Math.round(offY + bm.getHeight() * scale));
        canvas.drawBitmap(bm, null, dst, paint);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        dst.setEmpty();
        fitDirty = true;
        invalidate();
    }

    private int[] toRemote(float x, float y) {
        int rw = remoteWidth(), rh = remoteHeight();
        int rx = (int) ((x - offX) / scale);
        int ry = (int) ((y - offY) / scale);
        if (rx < 0) rx = 0; if (rx > rw - 1) rx = rw - 1;
        if (ry < 0) ry = 0; if (ry > rh - 1) ry = rh - 1;
        return new int[]{rx, ry};
    }

    // ---------------------------------------------------------------- dokunma

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (vnc == null) return true;
        int action = e.getActionMasked();
        switch (action) {
            case MotionEvent.ACTION_DOWN: {
                mode = MODE_LEFT;
                downX = lastX = e.getX();
                downY = lastY = e.getY();
                downTime = System.currentTimeMillis();
                longPressFired = false;
                movedEnough = false;
                multiTouch = false;
                int[] p = toRemote(downX, downY);
                vnc.sendPointer(0, p[0], p[1]);
                vnc.sendPointer(1, p[0], p[1]);
                handler.postDelayed(longPress, 600);
                break;
            }
            case MotionEvent.ACTION_POINTER_DOWN: {
                // ikinci parmak: sol tıkı iptal et
                multiTouch = true;
                handler.removeCallbacks(longPress);
                if (mode == MODE_LEFT) {
                    int[] p = toRemote(lastX, lastY);
                    vnc.sendPointer(0, p[0], p[1]);
                    mode = MODE_NONE;
                }
                break;
            }
            case MotionEvent.ACTION_MOVE: {
                if (multiTouch) {
                    // iki parmak sürükleme: fareyi taşı (basılı değil)
                    float mx = (e.getX(0) + e.getX(1)) / 2f, my = (e.getY(0) + e.getY(1)) / 2f;
                    int[] p = toRemote(mx, my);
                    lastX = mx; lastY = my;
                    vnc.sendPointer(0, p[0], p[1]);
                } else if (mode == MODE_LEFT) {
                    lastX = e.getX(); lastY = e.getY();
                    if (Math.abs(lastX - downX) > 12 || Math.abs(lastY - downY) > 12) movedEnough = true;
                    int[] p = toRemote(lastX, lastY);
                    vnc.sendPointer(1, p[0], p[1]);
                }
                break;
            }
            case MotionEvent.ACTION_UP: {
                handler.removeCallbacks(longPress);
                if (multiTouch) {
                    // iki parmakla dokunma = sağ tık
                    float mx = (e.getX(0) + e.getX(1)) / 2f, my = (e.getY(0) + e.getY(1)) / 2f;
                    int[] p = toRemote(mx, my);
                    vnc.sendPointer(0, p[0], p[1]);
                    vnc.sendPointer(4, p[0], p[1]);
                    vnc.sendPointer(0, p[0], p[1]);
                } else if (mode == MODE_LEFT) {
                    int[] p = toRemote(e.getX(), e.getY());
                    vnc.sendPointer(0, p[0], p[1]);
                }
                mode = MODE_NONE;
                multiTouch = false;
                break;
            }
            case MotionEvent.ACTION_CANCEL: {
                handler.removeCallbacks(longPress);
                if (mode == MODE_LEFT && vnc != null) {
                    int[] p = toRemote(lastX, lastY);
                    vnc.sendPointer(0, p[0], p[1]);
                }
                mode = MODE_NONE;
                multiTouch = false;
                break;
            }
        }
        return true;
    }

    public void rightClickCenter() {
        if (vnc == null) return;
        int x = remoteWidth() / 2, y = remoteHeight() / 2;
        vnc.sendPointer(0, x, y);
        vnc.sendPointer(4, x, y);
        vnc.sendPointer(0, x, y);
    }

    // ---------------------------------------------------------------- klavye

    private void applyMods() {
        if (vnc == null) return;
        vnc.sendKey(KS_CONTROL_L, ctrlDown);
        vnc.sendKey(KS_ALT_L, altDown);
        vnc.sendKey(KS_SHIFT_L, shiftDown);
        vnc.sendKey(KS_SUPER_L, superDown);
    }

    public boolean isCtrl() { return ctrlDown; }
    public boolean isAlt() { return altDown; }
    public boolean isShift() { return shiftDown; }
    public boolean toggleCtrl() { ctrlDown = !ctrlDown; applyMods(); return ctrlDown; }
    public boolean toggleAlt() { altDown = !altDown; applyMods(); return altDown; }
    public boolean toggleShift() { shiftDown = !shiftDown; applyMods(); return shiftDown; }

    public void sendKeysymTap(int keysym) {
        if (vnc == null) return;
        vnc.sendKey(keysym, true);
        vnc.sendKey(keysym, false);
    }

    public void sendKeysym(int keysym, boolean down) {
        if (vnc != null) vnc.sendKey(keysym, down);
    }

    /** Metindeki her karakter için keysym gönderir (ASCII / Latin-1; diğerleri Unicode keysym). */
    public void sendText(String text) {
        if (vnc == null || text == null) return;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            int ks;
            if (cp == '\n' || cp == '\r') ks = KS_RETURN;
            else if (cp == '\b' || cp == 127) ks = KS_BACKSPACE;
            else if (cp == '\t') ks = KS_TAB;
            else if (cp < 0x100) ks = cp;
            else ks = 0x01000000 | cp;
            sendKeysymTap(ks);
            // Ctrl/Alt tek seferlikse basılı tutmayı bırak
            if (ctrlDown && cp >= 0x20 && cp != '(') { ctrlDown = false; applyMods(); }
            if (altDown && cp >= 0x20 && cp != '(') { altDown = false; applyMods(); }
        }
    }

    /** Donanım klavyesi tuş kodlarını X11 keysym'e çevirir. */
    public void handleAndroidKey(int keyCode, int metaState) {
        int ks = keyCodeToKeysym(keyCode);
        if (ks == 0) return;
        boolean shift = (metaState & KeyEvent.META_SHIFT_ON) != 0;
        boolean ctrl = (metaState & KeyEvent.META_CTRL_ON) != 0;
        boolean alt = (metaState & KeyEvent.META_ALT_ON) != 0;
        if (shift) vnc.sendKey(KS_SHIFT_L, true);
        if (ctrl) vnc.sendKey(KS_CONTROL_L, true);
        if (alt) vnc.sendKey(KS_ALT_L, true);
        boolean upper = shift ^ (metaState & KeyEvent.META_CAPS_LOCK_ON) != 0;
        if (ks >= 'A' && ks <= 'Z' && !upper) ks = ks + 32;
        sendKeysymTap(ks);
        if (shift) vnc.sendKey(KS_SHIFT_L, false);
        if (ctrl) vnc.sendKey(KS_CONTROL_L, false);
        if (alt) vnc.sendKey(KS_ALT_L, false);
    }

    private static int keyCodeToKeysym(int kc) {
        if (kc >= KeyEvent.KEYCODE_A && kc <= KeyEvent.KEYCODE_Z) return 'A' + (kc - KeyEvent.KEYCODE_A);
        if (kc >= KeyEvent.KEYCODE_0 && kc <= KeyEvent.KEYCODE_9) return '0' + (kc - KeyEvent.KEYCODE_0);
        switch (kc) {
            case KeyEvent.KEYCODE_SPACE: return ' ';
            case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_NUMPAD_ENTER: return KS_RETURN;
            case KeyEvent.KEYCODE_DEL: return KS_BACKSPACE;
            case KeyEvent.KEYCODE_FORWARD_DEL: return KS_DELETE;
            case KeyEvent.KEYCODE_TAB: return KS_TAB;
            case KeyEvent.KEYCODE_ESCAPE: return KS_ESCAPE;
            case KeyEvent.KEYCODE_DPAD_UP: return KS_UP;
            case KeyEvent.KEYCODE_DPAD_DOWN: return KS_DOWN;
            case KeyEvent.KEYCODE_DPAD_LEFT: return KS_LEFT;
            case KeyEvent.KEYCODE_DPAD_RIGHT: return KS_RIGHT;
            case KeyEvent.KEYCODE_MOVE_HOME: return KS_HOME;
            case KeyEvent.KEYCODE_MOVE_END: return KS_END;
            case KeyEvent.KEYCODE_PAGE_UP: return KS_PRIOR;
            case KeyEvent.KEYCODE_PAGE_DOWN: return KS_NEXT;
            case KeyEvent.KEYCODE_INSERT: return KS_INSERT;
            case KeyEvent.KEYCODE_MINUS: return '-';
            case KeyEvent.KEYCODE_EQUALS: return '=';
            case KeyEvent.KEYCODE_LEFT_BRACKET: return '[';
            case KeyEvent.KEYCODE_RIGHT_BRACKET: return ']';
            case KeyEvent.KEYCODE_BACKSLASH: return '\\';
            case KeyEvent.KEYCODE_SEMICOLON: return ';';
            case KeyEvent.KEYCODE_APOSTROPHE: return '\'';
            case KeyEvent.KEYCODE_COMMA: return ',';
            case KeyEvent.KEYCODE_PERIOD: return '.';
            case KeyEvent.KEYCODE_SLASH: return '/';
            case KeyEvent.KEYCODE_GRAVE: return '`';
            case KeyEvent.KEYCODE_F1: return 0xFFBE;
            case KeyEvent.KEYCODE_F2: return 0xFFBF;
            case KeyEvent.KEYCODE_F3: return 0xFFC0;
            case KeyEvent.KEYCODE_F4: return 0xFFC1;
            case KeyEvent.KEYCODE_F5: return 0xFFC2;
            case KeyEvent.KEYCODE_F6: return 0xFFC3;
            case KeyEvent.KEYCODE_F7: return 0xFFC4;
            case KeyEvent.KEYCODE_F8: return 0xFFC5;
            case KeyEvent.KEYCODE_F9: return 0xFFC6;
            case KeyEvent.KEYCODE_F10: return 0xFFC7;
            case KeyEvent.KEYCODE_F11: return 0xFFC8;
            case KeyEvent.KEYCODE_F12: return 0xFFC9;
            default: return 0;
        }
    }

    // ---------------------------------------------------------------- yumuşak klavye (IME)

    @Override
    public boolean onCheckIsTextEditor() {
        return true;
    }

    @Override
    public InputConnection onCreateInputConnection(EditorInfo outAttrs) {
        outAttrs.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
        outAttrs.imeOptions = EditorInfo.IME_ACTION_NONE | EditorInfo.IME_FLAG_NO_FULLSCREEN | EditorInfo.IME_FLAG_NO_EXTRACT_UI;
        return new BaseInputConnection(this, false) {
            @Override
            public boolean commitText(CharSequence text, int newCursorPosition) {
                sendText(text.toString());
                return true;
            }

            @Override
            public boolean sendKeyEvent(KeyEvent event) {
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    if (event.getKeyCode() == KeyEvent.KEYCODE_ENTER || event.getKeyCode() == KeyEvent.KEYCODE_NUMPAD_ENTER) {
                        sendKeysymTap(KS_RETURN);
                    } else if (event.getKeyCode() == KeyEvent.KEYCODE_DEL) {
                        sendKeysymTap(KS_BACKSPACE);
                    } else {
                        int ch = event.getUnicodeChar();
                        if (ch > 0) sendText(new String(Character.toChars(ch)));
                    }
                }
                return true;
            }

            @Override
            public boolean deleteSurroundingText(int beforeLength, int afterLength) {
                for (int i = 0; i < beforeLength + afterLength; i++) sendKeysymTap(KS_BACKSPACE);
                return true;
            }
        };
    }

    // ---------------------------------------------------------------- VncClient.Listener

    public void onConnected(final int w, final int h) {
        handler.post(new Runnable() { public void run() {
            dst.setEmpty();
            fitDirty = true;
            invalidate();
            if (status != null) status.onVncConnected(w, h);
        }});
    }

    public void onResized(final int w, final int h) {
        handler.post(new Runnable() { public void run() {
            dst.setEmpty();
            fitDirty = true;
            invalidate();
            if (status != null) status.onVncResized(w, h);
        }});
    }

    public void onFrame() {
        postInvalidate();
    }

    public void onClosed(final String reason) {
        handler.post(new Runnable() { public void run() {
            if (status != null) status.onVncClosed(reason);
        }});
    }
}
