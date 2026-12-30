package com.armos0;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public final class MainActivity extends Activity implements VncView.StatusListener {

    private static final int STATE_IDLE = 0, STATE_STARTING = 1, STATE_BOOTING = 2, STATE_RUNNING = 3, STATE_LOST = 4, STATE_FAILED = 5;
    private int state = STATE_IDLE;

    private FrameLayout root;
    private VncView vnc;
    private LinearLayout overlay;
    private TextView statusView, hintView;
    private ProgressBar progress;
    private LinearLayout toolbar;
    private Button handleBtn;
    private Button btnCtrl, btnAlt, btnShift, btnKey;

    private VmManager vm;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private long bootStart;
    private boolean toolbarVisible = false;
    private boolean keyboardOn = false;

    private float dp(float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_FULLSCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
        vm = VmManager.get(this);
        buildUi();
        immersive();

        if (vm.isRunning()) {
            state = STATE_BOOTING;
            bootStart = System.currentTimeMillis();
            showOverlay("Masaüstüne bağlanılıyor...", 100, false);
            connectNow();
        } else if (vm.isPrepared()) {
            startVmAndConnect();
        } else {
            showOverlay("armOS ilk kez açılıyor...", 0, true);
            new Thread(new Runnable() {
                public void run() {
                    try {
                        vm.prepare(new VmManager.Progress() {
                            public void onProgress(final int percent, final String message) {
                                ui.post(new Runnable() {
                                    public void run() {
                                        if (progress.getVisibility() == View.VISIBLE) {
                                            progress.setIndeterminate(false);
                                            if (Build.VERSION.SDK_INT >= 24) progress.setProgress(percent, true);
                                            else progress.setProgress(percent);
                                        }
                                        statusView.setText(message);
                                    }
                                });
                            }
                        });
                        ui.post(new Runnable() {
                            public void run() { startVmAndConnect(); }
                        });
                    } catch (final Throwable t) {
                        ui.post(new Runnable() {
                            public void run() { fail("Hazırlık hatası: " + t + "\nYeterli depolama alanı olduğundan emin olun."); }
                        });
                    }
                }
            }, "armos-prepare").start();
        }
    }

    // ------------------------------------------------------------------ arayüz

    private void buildUi() {
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        vnc = new VncView(this);
        vnc.setStatusListener(this);
        root.addView(vnc, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // açılış / durum katmanı
        overlay = new LinearLayout(this);
        overlay.setOrientation(LinearLayout.VERTICAL);
        overlay.setGravity(Gravity.CENTER);
        overlay.setBackgroundColor(0xFF0A2233);
        overlay.setPadding((int) dp(24), (int) dp(24), (int) dp(24), (int) dp(24));

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.mipmap.ic_launcher);
        int ls = (int) dp(96);
        overlay.addView(logo, new LinearLayout.LayoutParams(ls, ls));

        TextView title = new TextView(this);
        title.setText("armOS");
        title.setTextColor(0xFFF2FBFF);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 34);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = (int) dp(8);
        overlay.addView(title, tlp);

        TextView sub = new TextView(this);
        sub.setText("Linux  •  ARM64  •  Tek tıkla masaüstü");
        sub.setTextColor(0xFF4FE0C8);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        sub.setGravity(Gravity.CENTER);
        overlay.addView(sub, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setIndeterminate(true);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams((int) dp(260), (int) dp(10));
        plp.topMargin = (int) dp(26);
        overlay.addView(progress, plp);

        statusView = new TextView(this);
        statusView.setTextColor(0xFFD7E6EE);
        statusView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        statusView.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        slp.topMargin = (int) dp(14);
        overlay.addView(statusView, slp);

        hintView = new TextView(this);
        hintView.setTextColor(0xFF7FA9BF);
        hintView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        hintView.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = (int) dp(18);
        overlay.addView(hintView, hlp);

        root.addView(overlay, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // alt araç çubuğu (yumuşak klavye tuşları vs.)
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.setBackgroundColor(0xCC0B2233);
        toolbar = new LinearLayout(this);
        toolbar.setOrientation(LinearLayout.HORIZONTAL);
        toolbar.setPadding((int) dp(4), (int) dp(4), (int) dp(4), (int) dp(4));
        hsv.addView(toolbar, new HorizontalScrollView.LayoutParams(HorizontalScrollView.LayoutParams.WRAP_CONTENT, HorizontalScrollView.LayoutParams.WRAP_CONTENT));

        btnKey = addBtn("⌨ Klavye", new View.OnClickListener() { public void onClick(View v) { toggleKeyboard(); } });
        addBtn("Esc", new View.OnClickListener() { public void onClick(View v) { vnc.sendKeysymTap(VncView.KS_ESCAPE); } });
        addBtn("Tab", new View.OnClickListener() { public void onClick(View v) { vnc.sendKeysymTap(VncView.KS_TAB); } });
        btnCtrl = addBtn("Ctrl", new View.OnClickListener() { public void onClick(View v) { boolean on = vnc.toggleCtrl(); mark(btnCtrl, on); } });
        btnAlt = addBtn("Alt", new View.OnClickListener() { public void onClick(View v) { boolean on = vnc.toggleAlt(); mark(btnAlt, on); } });
        btnShift = addBtn("Shift", new View.OnClickListener() { public void onClick(View v) { boolean on = vnc.toggleShift(); mark(btnShift, on); } });
        addBtn("←", new View.OnClickListener() { public void onClick(View v) { vnc.sendKeysymTap(VncView.KS_LEFT); } });
        addBtn("↑", new View.OnClickListener() { public void onClick(View v) { vnc.sendKeysymTap(VncView.KS_UP); } });
        addBtn("↓", new View.OnClickListener() { public void onClick(View v) { vnc.sendKeysymTap(VncView.KS_DOWN); } });
        addBtn("→", new View.OnClickListener() { public void onClick(View v) { vnc.sendKeysymTap(VncView.KS_RIGHT); } });
        addBtn("⏎ Enter", new View.OnClickListener() { public void onClick(View v) { vnc.sendKeysymTap(VncView.KS_RETURN); } });
        addBtn("⌫", new View.OnClickListener() { public void onClick(View v) { vnc.sendKeysymTap(VncView.KS_BACKSPACE); } });
        addBtn("Del", new View.OnClickListener() { public void onClick(View v) { vnc.sendKeysymTap(VncView.KS_DELETE); } });
        addBtn("Sağ tık", new View.OnClickListener() { public void onClick(View v) { vnc.rightClickCenter(); } });
        addBtn("Güç", new View.OnClickListener() { public void onClick(View v) { showPowerDialog(); } });

        FrameLayout.LayoutParams hlp2 = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        hlp2.gravity = Gravity.BOTTOM;
        root.addView(hsv, hlp2);
        toolbar.setVisibility(View.GONE);

        // araç çubuğu açma düğmesi
        handleBtn = new Button(this);
        handleBtn.setText("≡");
        handleBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        handleBtn.setPadding(0, 0, 0, 0);
        handleBtn.setBackgroundColor(0x99123246);
        handleBtn.setTextColor(0xFFE8F4FA);
        handleBtn.setAlpha(0.75f);
        handleBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { setToolbar(!toolbarVisible); }
        });
        FrameLayout.LayoutParams glp = new FrameLayout.LayoutParams((int) dp(40), (int) dp(44));
        glp.gravity = Gravity.END | Gravity.BOTTOM;
        glp.bottomMargin = (int) dp(6);
        glp.rightMargin = (int) dp(2);
        // hsv'yi sarmalayan FrameLayout katmanı: düğme en üstte
        root.addView(handleBtn, glp);
        handleBtn.setVisibility(View.GONE);

        setContentView(root);
    }

    private Button addBtn(String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        b.setTextColor(0xFFE8F4FA);
        b.setBackgroundColor(0xFF123246);
        b.setPadding((int) dp(10), 0, (int) dp(10), 0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, (int) dp(42));
        lp.rightMargin = (int) dp(3);
        toolbar.addView(b, lp);
        return b;
    }

    private void mark(Button b, boolean on) {
        b.setBackgroundColor(on ? 0xFF12897F : 0xFF123246);
        b.setTextColor(on ? 0xFFFFFFFF : 0xFFE8F4FA);
    }

    private void setToolbar(boolean show) {
        toolbarVisible = show;
        toolbar.setVisibility(show ? View.VISIBLE : View.GONE);
        handleBtn.setText(show ? "×" : "≡");
        if (!show) hideKeyboard();
    }

    private void showOverlay(String text, int percent, boolean showProgress) {
        overlay.setVisibility(View.VISIBLE);
        statusView.setText(text);
        progress.setVisibility(showProgress ? View.VISIBLE : View.GONE);
        if (showProgress) {
            progress.setIndeterminate(false);
            progress.setProgress(percent);
        }
        handleBtn.setVisibility(View.GONE);
        toolbar.setVisibility(View.GONE);
        toolbarVisible = false;
    }

    private void hideOverlay() {
        overlay.setVisibility(View.GONE);
        handleBtn.setVisibility(View.VISIBLE);
    }

    private void immersive() {
        try {
            View d = getWindow().getDecorView();
            d.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        } catch (Throwable ignored) { }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) immersive();
    }

    // ------------------------------------------------------------------ VM / VNC akışı

    private void startVmAndConnect() {
        state = STATE_STARTING;
        bootStart = System.currentTimeMillis();
        showOverlay("Linux başlatılıyor...", 0, false);
        try {
            startService(new Intent(this, VmService.class));
        } catch (Throwable ignored) { }
        new Thread(new Runnable() {
            public void run() {
                final boolean ok = vm.startVm();
                ui.post(new Runnable() {
                    public void run() {
                        if (!ok) {
                            fail("QEMU başlatılamadı: " + vm.lastError() + "\n" + vm.logTail(1200));
                            return;
                        }
                        state = STATE_BOOTING;
                        showOverlay("Linux çekirdeği yükleniyor...", 0, false);
                        connectNow();
                    }
                });
            }
        }, "armos-start").start();
        ui.postDelayed(bootTicker, 1500);
    }

    private final Runnable bootTicker = new Runnable() {
        public void run() {
            if (state == STATE_BOOTING || state == STATE_STARTING) {
                long sec = (System.currentTimeMillis() - bootStart) / 1000;
                statusView.setText("Masaüstü açılıyor... (" + sec + " sn)\nİlk açılışta biraz sürebilir, lütfen bekleyin.");
                ui.postDelayed(this, 1000);
            }
        }
    };

    private void connectNow() {
        vnc.connect("127.0.0.1", VmManager.VNC_PORT);
    }

    private void fail(String message) {
        state = STATE_FAILED;
        showOverlay(message, 0, false);
        handleBtn.setVisibility(View.GONE);
    }

    @Override
    public void onVncConnected(int w, int h) {
        state = STATE_RUNNING;
        hideOverlay();
        handleBtn.setVisibility(View.VISIBLE);
    }

    @Override
    public void onVncResized(int w, int h) {
    }

    @Override
    public void onVncClosed(final String reason) {
        if (state == STATE_RUNNING) {
            state = STATE_LOST;
            handleBtn.setVisibility(View.GONE);
            if (vm.isRunning()) {
                showOverlay("Bağlantı koptu, yeniden bağlanılıyor...", 0, false);
                ui.postDelayed(new Runnable() { public void run() { if (state == STATE_LOST) { state = STATE_BOOTING; bootStart = System.currentTimeMillis(); connectNow(); } } }, 1500);
            } else {
                fail("VM durdu. " + vm.logTail(900));
            }
        } else if (state == STATE_BOOTING || state == STATE_LOST) {
            // QEMU VNC portu henüz açılmadı olabilir; yeniden dene
            if (!vm.isRunning()) {
                fail("QEMU beklenmedik şekilde kapandı.\n" + vm.logTail(1400));
                return;
            }
            ui.postDelayed(new Runnable() {
                public void run() {
                    if (state == STATE_BOOTING || state == STATE_LOST) connectNow();
                }
            }, 1500);
        }
    }

    // ------------------------------------------------------------------ klavye

    private void toggleKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (keyboardOn) {
            hideKeyboard();
        } else {
            vnc.requestFocus();
            imm.showSoftInput(vnc, InputMethodManager.SHOW_IMPLICIT);
            keyboardOn = true;
            mark(btnKey, true);
        }
    }

    private void hideKeyboard() {
        if (!keyboardOn) return;
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        imm.hideSoftInputFromWindow(vnc.getWindowToken(), 0);
        keyboardOn = false;
        mark(btnKey, false);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (state == STATE_RUNNING && vnc != null && VncViewKeyMapper.isMappable(keyCode)) {
            vnc.handleAndroidKey(keyCode, event.getMetaState());
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    // ------------------------------------------------------------------ güç / menü

    private void showPowerDialog() {
        final String[] items = {"Yeniden Başlat", "Kapat ve Çık",
                "Bellek: " + vm.ramMb() + " MB (sonraki açılış için değiştir)", "VM Günlüğü (log)", "İptal"};
        new AlertDialog.Builder(this)
                .setTitle("armOS")
                .setItems(items, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        if (which == 0) {
                            vm.resetVm();
                            state = STATE_BOOTING;
                            bootStart = System.currentTimeMillis();
                            showOverlay("Yeniden başlatılıyor...", 0, false);
                            connectNow();
                        } else if (which == 1) {
                            exitApp();
                        } else if (which == 2) {
                            int n = vm.nextRamMb();
                            Toast.makeText(MainActivity.this, "Bellek " + n + " MB olarak ayarlandı (VM yeniden başlatılınca geçerli)", Toast.LENGTH_LONG).show();
                        } else if (which == 3) {
                            showLogDialog();
                        }
                    }
                }).show();
    }

    private void showLogDialog() {
        ScrollView sv = new ScrollView(this);
        TextView tv = new TextView(this);
        tv.setTypeface(Typeface.MONOSPACE);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        tv.setText(vm.logTail(6000));
        sv.addView(tv);
        new AlertDialog.Builder(this).setTitle("QEMU günlüğü").setView(sv).setPositiveButton("Kapat", null).show();
    }

    private void exitApp() {
        try { hideKeyboard(); } catch (Throwable ignored) { }
        vnc.disconnect();
        final Thread t = new Thread(new Runnable() {
            public void run() { vm.stopVm(); }
        });
        t.start();
        try { t.join(1500); } catch (InterruptedException ignored) { }
        try { stopService(new Intent(this, VmService.class)); } catch (Throwable ignored) { }
        finish();
    }

    @Override
    public void onBackPressed() {
        if (toolbarVisible) {
            setToolbar(false);
            return;
        }
        if (state != STATE_RUNNING) {
            new AlertDialog.Builder(this)
                    .setTitle("armOS")
                    .setMessage("armOS açılmaya devam ediyor. Ne yapmak istersiniz?")
                    .setPositiveButton("Bekle", null)
                    .setNeutralButton("Arka Plana Al", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int i) { moveTaskToBack(true); } })
                    .setNegativeButton("Kapat ve Çık", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int i) { exitApp(); } })
                    .show();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("armOS")
                .setMessage("armOS arka planda çalışmaya devam etsin mi?")
                .setPositiveButton("Arka Plana Al", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int i) { moveTaskToBack(true); } })
                .setNeutralButton("VM'yi Durdur ve Çık", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int i) { exitApp(); } })
                .setNegativeButton("Vazgeç", null)
                .show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        immersive();
        if (state == STATE_RUNNING && vnc != null && !vnc.isConnected()) {
            state = STATE_BOOTING;
            bootStart = System.currentTimeMillis();
            connectNow();
        }
    }

    @Override
    protected void onDestroy() {
        ui.removeCallbacksAndMessages(null);
        if (isFinishing()) {
            try { vnc.disconnect(); } catch (Throwable ignored) { }
            new Thread(new Runnable() { public void run() { vm.stopVm(); } }).start();
            try { stopService(new Intent(this, VmService.class)); } catch (Throwable ignored) { }
        }
        super.onDestroy();
    }

    /** Donanım klavyesi için tuş kodunun eşlenip eşlenmeyeceğini bildirir. */
    static final class VncViewKeyMapper {
        static boolean isMappable(int keyCode) {
            if (keyCode >= KeyEvent.KEYCODE_A && keyCode <= KeyEvent.KEYCODE_Z) return true;
            if (keyCode >= KeyEvent.KEYCODE_0 && keyCode <= KeyEvent.KEYCODE_9) return true;
            switch (keyCode) {
                case KeyEvent.KEYCODE_SPACE: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_DEL:
                case KeyEvent.KEYCODE_FORWARD_DEL: case KeyEvent.KEYCODE_TAB: case KeyEvent.KEYCODE_ESCAPE:
                case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_DOWN: case KeyEvent.KEYCODE_DPAD_LEFT:
                case KeyEvent.KEYCODE_DPAD_RIGHT: case KeyEvent.KEYCODE_MOVE_HOME: case KeyEvent.KEYCODE_MOVE_END:
                case KeyEvent.KEYCODE_PAGE_UP: case KeyEvent.KEYCODE_PAGE_DOWN: case KeyEvent.KEYCODE_INSERT:
                case KeyEvent.KEYCODE_MINUS: case KeyEvent.KEYCODE_EQUALS: case KeyEvent.KEYCODE_LEFT_BRACKET:
                case KeyEvent.KEYCODE_RIGHT_BRACKET: case KeyEvent.KEYCODE_BACKSLASH: case KeyEvent.KEYCODE_SEMICOLON:
                case KeyEvent.KEYCODE_APOSTROPHE: case KeyEvent.KEYCODE_COMMA: case KeyEvent.KEYCODE_PERIOD:
                case KeyEvent.KEYCODE_SLASH: case KeyEvent.KEYCODE_GRAVE:
                    return true;
                default:
                    return keyCode >= KeyEvent.KEYCODE_F1 && keyCode <= KeyEvent.KEYCODE_F12;
            }
        }
    }
}
