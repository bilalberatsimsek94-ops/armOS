#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""armOS masaüstü kabuğu — duvar kağıdı, masaüstü simgeleri ve açılır menüler (Tk)."""
import os, sys, glob, subprocess, time

import tkinter as tk

HOME = os.environ.get("HOME", "/root")
ICON_DIR = "/usr/share/armos/icons"
WALL_DIR = "/usr/share/armos/wallpapers"
LOG = "/tmp/armos-logs/desktop.log"

ACCENT = "#12897f"
ACCENT_HI = "#1aa89c"
BG = "#0e2a3d"
BORDER = "#1f5a71"
FG = "#e8f4fa"
DIM = "#8fb0c4"
FONT = "DejaVu Sans"

def log(msg):
    try:
        os.makedirs(os.path.dirname(LOG), exist_ok=True)
        with open(LOG, "a") as f:
            f.write("%s %s\n" % (time.strftime("%H:%M:%S"), msg))
    except Exception:
        pass

def launch(exec_line):
    try:
        log("baslatiliyor: %s" % exec_line)
        subprocess.Popen(["/bin/sh", "-c", exec_line], start_new_session=True,
                         stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    except Exception as e:
        log("baslatma hatasi: %s" % e)

def read_desktop_files():
    apps = []
    files = sorted(glob.glob(os.path.join(HOME, "Desktop", "*.desktop")))
    for path in files:
        d = {}
        try:
            with open(path, encoding="utf-8") as f:
                for line in f:
                    line = line.strip()
                    if not line or line.startswith("#") or "=" not in line:
                        continue
                    k, v = line.split("=", 1)
                    if k in ("Name", "Exec", "Icon", "Comment", "Type") and k not in d:
                        d[k] = v
        except Exception as e:
            log("desktop dosyasi okunamadi %s: %s" % (path, e))
        if d.get("Exec"):
            apps.append(d)
    return apps

SYSTEM_ITEMS = [
    ("Hakkında", "armos-info"),
    ("Ekran Görüntüsü Al", "armos-screenshot"),
    ("Sistem İzleyici", "armos-sysmon"),
    ("Süreç Listesi", "armos-ps"),
    None,
    ("Masaüstünü Yeniden Başlat", "armos-restart-desktop"),
    ("Güç Menüsü...", "armos-kapat"),
    None,
    ("Yeniden Başlat", "reboot"),
    ("Kapat", "poweroff"),
]

class Popup(tk.Toplevel):
    """Basit, kendi denetimimizdeki acilir menu (Tk Menu grab sorunlari olmadan)."""
    def __init__(self, master, items, x, y, on_close=None, min_w=210):
        tk.Toplevel.__init__(self, master)
        self.overrideredirect(True)
        self.configure(bg=BORDER)
        self.items = items
        self.on_close = on_close
        self.sub = None
        self._close_job = None
        inner = tk.Frame(self, bg=BG, bd=0)
        inner.pack(padx=1, pady=1, fill="both", expand=True)
        self.inner = inner
        self.rows = []
        for it in items:
            if it is None:
                tk.Frame(inner, bg=BORDER, height=1).pack(fill="x", padx=6, pady=4)
                self.rows.append(None)
                continue
            label, cmd, has_sub = it
            row = tk.Label(inner, text=("   " + label + ("   ▸" if has_sub else "")), anchor="w", bg=BG, fg=FG,
                           font=(FONT, 10), padx=10, pady=8)
            row.pack(fill="x")
            row.bind("<Enter>", lambda e, r=row, c=cmd, hs=has_sub, l=label: self.hover(r, c, hs, l))
            row.bind("<Leave>", lambda e, r=row: self.leave(r))
            row.bind("<ButtonPress-1>", self._arm)
            row.bind("<ButtonRelease-1>", lambda e, c=cmd, hs=has_sub, r=row, lb=label: self.click(e, c, hs, r, lb))
            self.rows.append(row)
        self.update_idletasks()
        w = max(min_w, self.winfo_reqwidth())
        h = self.winfo_reqheight()
        self.w, self.h = w, h
        sw = self.winfo_screenwidth(); sh = self.winfo_screenheight()
        x = max(0, min(x, sw - w - 2)); y = max(0, min(y, sh - h - 2))
        self.geometry("%dx%d+%d+%d" % (w, h, x, y))
        self.bind("<Escape>", lambda e: self.close())
        # Tk, odakli olmayan bir pencereye yapilan ilk tiklamayi odak vermek icin yutar;
        # fare uzerine gelince odagi al (focus-follows-mouse) ki ilk tik da islensin.
        try:
            self.tk.call("tk_focusFollowsMouse")
        except Exception:
            pass
        self.bind("<Enter>", lambda e: self._grab_focus())
        self.bind("<Motion>", lambda e: self._grab_focus())
        self.entered = False
        self.outside_since = None
        self.opened_at = time.time()
        self.after(150, self._poll)

    def _grab_focus(self):
        try:
            if self.focus_get() is None:
                self.focus_force()
        except Exception:
            pass

    def rect(self):
        """Bu menu ve acik alt menulerinin kapladigi alan."""
        x0, y0 = self.winfo_rootx(), self.winfo_rooty()
        x1, y1 = x0 + self.winfo_width(), y0 + self.winfo_height()
        if self.sub is not None:
            try:
                sx0, sy0, sx1, sy1 = self.sub.rect()
                x0 = min(x0, sx0); y0 = min(y0, sy0); x1 = max(x1, sx1); y1 = max(y1, sy1)
            except Exception:
                pass
        return x0, y0, x1, y1

    def _poll(self):
        try:
            if not self.winfo_exists():
                return
            px, py = self.winfo_pointerxy()
            x0, y0, x1, y1 = self.rect()
            inside = (x0 <= px < x1) and (y0 <= py < y1)
            now = time.time()
            if inside:
                self.entered = True
                self.outside_since = None
            else:
                if self.entered:
                    if self.outside_since is None:
                        self.outside_since = now
                    elif now - self.outside_since > 0.45:
                        self.close()
                        return
                elif now - self.opened_at > 25:
                    # panel menusu: hic girilmediyse zaman asimiyla kapat
                    self.close()
                    return
            self.after(120, self._poll)
        except Exception:
            pass

    def hover(self, row, cmd, has_sub, label):
        for r in self.rows:
            if r is not None:
                r.configure(bg=BG, fg=FG)
        row.configure(bg=ACCENT, fg="#ffffff")
        if has_sub:
            self.open_sub(row, cmd)
        else:
            self.close_sub()
            if self._close_job:
                try: self.after_cancel(self._close_job)
                except Exception: pass
                self._close_job = None

    def leave(self, row):
        # fare sutunlar arasinda gecerken hafif gecikmeli kapat
        if self._close_job:
            try: self.after_cancel(self._close_job)
            except Exception: pass
        self._close_job = self.after(350, self._delayed_leave)

    def _delayed_leave(self):
        self._close_job = None

    def open_sub(self, row, items):
        self.close_sub()
        rx = self.winfo_rootx(); ry = self.winfo_rooty()
        x = rx + self.winfo_width() - 2
        y = ry + row.winfo_y() - 2
        self.sub = Popup(self, items, x, y, on_close=None, min_w=190)

    def close_sub(self):
        if self.sub is not None:
            try: self.sub.destroy()
            except Exception: pass
            self.sub = None

    def _arm(self, event):
        # Basinin hangi satirda basladigini kaydet: birakma baska satirda olursa tiklanmaz
        self._arm_y = event.y_root
        self._arm_label = None
        try:
            w = self.winfo_containing(event.x_root, event.y_root)
            while w is not None and w not in self.rows:
                w = w.master
            self._arm_label = w.cget("text") if w is not None else None
        except Exception:
            self._arm_label = None

    def click(self, event, cmd, has_sub, row, label):
        # Fare bu satir uzerinde baslamadiysa (ornek: menuye girerken basili gelen tik) yok say
        if getattr(self, "_arm_label", None) is None or self._arm_label != row.cget("text"):
            return
        self._arm_label = None
        if has_sub:
            self.open_sub(row, cmd)
            return
        self.close()
        if cmd:
            launch(cmd)

    def close(self):
        self.close_sub()
        cb = self.on_close
        try: self.destroy()
        except Exception: pass
        if cb:
            try: cb()
            except Exception: pass


def find_wallpaper(w, h):
    cands = sorted(glob.glob(os.path.join(WALL_DIR, "*.png")))
    best = None
    for c in cands:
        try:
            img = tk.PhotoImage(file=c)
        except Exception:
            continue
        ar = (img.width(), img.height())
        score = abs(ar[0] - w) + abs(ar[1] - h) + (0 if (ar[0] >= ar[1]) == (w >= h) else 50)
        if best is None or score < best[0]:
            best = (score, c, ar)
    return best

def build_menu_items(apps, compact=False):
    items = []
    for a in apps:
        items.append((a.get("Name", "Uygulama"), a["Exec"], False))
    items.append(None)
    items.append(("Sistem", SYSTEM_ITEMS, True))
    return items

class Desktop:
    def __init__(self):
        self.root = tk.Tk(className="armos-desktop")
        self.root.title("armOS Masaüstü")
        self.W = self.root.winfo_screenwidth()
        self.H = self.root.winfo_screenheight()
        self.panel_h = 44
        self.root.overrideredirect(True)
        self.root.geometry("%dx%d+0+0" % (self.W, self.H))
        self.root.configure(bg="#0a2233")
        self.canvas = tk.Canvas(self.root, width=self.W, height=self.H, highlightthickness=0, bd=0, bg="#0a2233")
        self.canvas.pack(fill="both", expand=True)
        self.wall = None
        self.popup_menu = None
        self.draw_wallpaper()
        self.apps = read_desktop_files()
        self.icons = {}
        self.draw_icons()
        self.canvas.bind("<Button-3>", self.popup_menu_cb)
        self.canvas.bind("<Button-2>", self.popup_menu_cb)
        self.root.bind("<Escape>", lambda e: self.close_menu())
        # Fare masaustunun uzerine gelince odagi masaustu alir: boylece Tk ilk tiklamayi yutmaz
        try:
            self.root.tk.call("tk_focusFollowsMouse")
        except Exception:
            pass
        for w in (self.root, self.canvas):
            w.bind("<Enter>", lambda e: self.grab_focus(), add="+")
            w.bind("<Motion>", lambda e: self.grab_focus(), add="+")
            w.bind("<ButtonPress>", lambda e: self.grab_focus(), add="+")
        self.root.update_idletasks()
        self.root.lower()
        self.grab_focus()
        self.keep_low()
        self.root.after(1000, self.tick)
        log("masaustu hazir %dx%d, %d simge" % (self.W, self.H, len(self.apps)))

    def draw_wallpaper(self):
        best = find_wallpaper(self.W, self.H)
        if not best:
            self.canvas.configure(bg="#0d3346")
            return
        _, path, (iw, ih) = best
        try:
            img = tk.PhotoImage(file=path)
        except Exception as e:
            log("duvar kagidi yuklenemedi: %s" % e)
            return
        while iw < self.W and ih < self.H:
            img = img.zoom(2); iw *= 2; ih *= 2
        while iw // 2 >= self.W and ih // 2 >= self.H:
            img = img.subsample(2); iw //= 2; ih //= 2
        self.wall = img
        self.canvas.create_image(self.W // 2, self.H // 2, image=img, anchor="center", tags=("wall",))
        self.canvas.configure(bg="#0a2233")
        self.canvas.tag_lower("wall")
        log("duvar kagidi: %s (%dx%d -> %dx%d)" % (os.path.basename(path), iw, ih, self.W, self.H))

    def draw_icons(self):
        x = 70
        y = 58
        step = int(os.environ.get("ARMOS_ICON_STEP", "100"))
        size = 56
        n = 0
        usable_h = self.H - self.panel_h - 24
        for a in self.apps:
            if y > usable_h - 30:
                break
            icon_path = a.get("Icon", "")
            img = None
            try:
                if icon_path and os.path.exists(icon_path):
                    img = tk.PhotoImage(file=icon_path)
                    f = max(1, round(img.width() / size))
                    if f > 1:
                        img = img.subsample(f)
            except Exception as e:
                log("simge yuklenemedi %s: %s" % (icon_path, e))
            name = a.get("Name", "")
            tag = "icon%d" % n
            if img is not None:
                self.canvas.create_image(x, y, image=img, anchor="center", tags=(tag, "icon"))
                self.icons[tag] = (img, a["Exec"])
            else:
                self.canvas.create_rectangle(x - 26, y - 26, x + 26, y + 26, fill="#123246", outline=ACCENT, width=2, tags=(tag, "icon"))
                self.canvas.create_text(x, y, text=name[:1], fill=FG, font=(FONT, 16, "bold"), tags=(tag, "icon"))
            self.canvas.create_text(x + 1, y + 42, text=name, fill="#04121c", font=(FONT, 9), tags=(tag, "label"))
            self.canvas.create_text(x, y + 41, text=name, fill="#f2fbff", font=(FONT, 9), tags=(tag, "label"))
            self.canvas.tag_bind(tag, "<ButtonPress-1>", lambda e, tg=tag, nm=name: self.icon_press(e, tg, nm))
            self.canvas.tag_bind(tag, "<ButtonRelease-1>", lambda e, ex=a["Exec"], tg=tag: self.icon_release(e, ex, tg))
            self.canvas.tag_bind(tag, "<Button-3>", lambda e, tg=tag: self.icon_menu(e, tg))
            self.canvas.tag_bind(tag, "<ButtonPress-3>", lambda e, tg=tag: log("simge sag bas: %s" % tg))
            y += step
            n += 1
        self.canvas.create_text(self.W - 20, self.H - self.panel_h - 18, text="Sağ tık: menü  •  Tek tık: uygulama aç",
                                fill="#7fa9bf", font=(FONT, 9), anchor="e", tags=("hint",))

    def icon_press(self, event, tag, name):
        # Farenin/parmagin bu simgenin uzerinde basip basmadigini kaydet; birakma baska yere olursa tetiklenmez
        self._press = (tag, event.x, event.y, event.x_root, event.y_root)
        log("simge bas: %s %s (%d,%d)" % (name, tag, event.x, event.y))

    def icon_release(self, event, exec_line, tag):
        pr = getattr(self, "_press", None)
        self._press = None
        if pr is None or pr[0] != tag:
            log("simge birak (eslesmedi): %s press=%s" % (tag, pr[:1] if pr else None))
            return
        # birakma basmayla ayni simgenin uzerinde mi? (kucuk tolerans)
        if abs(event.x - pr[1]) > 34 or abs(event.y - pr[2]) > 34:
            log("simge birak (uzak): %s (%d,%d)->(%d,%d)" % (tag, pr[1], pr[2], event.x, event.y))
            return
        self.icon_click(exec_line, tag)

    def icon_click(self, exec_line, tag):
        self.close_menu()
        self.flash(tag)
        launch(exec_line)
        self.toast("Başlatıldı: %s" % exec_line.split()[0])

    def flash(self, tag):
        try:
            self.canvas.itemconfigure(tag, outline="#4fe0c8", width=4)
            self.root.after(180, lambda: self.canvas.itemconfigure(tag, outline=ACCENT, width=2))
        except Exception:
            pass

    def toast(self, text):
        try:
            if getattr(self, "_toast", None):
                self.canvas.delete(self._toast)
            x, y = self.W - 20, self.H - self.panel_h - 46
            self._toast = self.canvas.create_text(x, y, text=text, fill="#bff3ea",
                                                  font=(FONT, 9, "bold"), anchor="e", tags=("toast",))
            self.canvas.tag_raise("toast")
            self.root.after(2500, self.clear_toast)
        except Exception:
            pass

    def clear_toast(self):
        try:
            if getattr(self, "_toast", None):
                self.canvas.delete(self._toast); self._toast = None
        except Exception:
            pass

    def popup_menu_cb(self, event):
        if self.popup_menu is not None:
            return
        try:
            items = build_menu_items(self.apps)
            self._menu_x, self._menu_y = event.x_root, event.y_root
            # fare birakildiktan sonra ac (yanlislikla oge secilmesin)
            self.root.after(30, self.show_menu_at)
        except Exception as e:
            log("menu hatasi: %s" % e)

    def show_menu_at(self):
        if self.popup_menu is not None:
            return
        try:
            self.popup_menu = Popup(self.root, build_menu_items(self.apps), self._menu_x, self._menu_y, on_close=self.menu_closed)
        except Exception as e:
            log("menu acilamadi: %s" % e)

    def icon_menu(self, event, tag):
        if self.popup_menu is not None:
            return
        item = self.icons.get(tag)
        if not item:
            return
        ex = item[1]
        items = [("Aç", ex, False), None, ("Sistem", SYSTEM_ITEMS, True)]
        self._menu_x, self._menu_y = event.x_root, event.y_root
        self.root.after(30, lambda: self._open_icon_menu(items))

    def _open_icon_menu(self, items):
        try:
            self.popup_menu = Popup(self.root, items, self._menu_x, self._menu_y, on_close=self.menu_closed)
        except Exception as e:
            log("simge menusu acilamadi: %s" % e)

    def close_menu(self):
        if self.popup_menu is not None:
            try:
                self.popup_menu.close()
            except Exception:
                pass
            self.popup_menu = None

    def menu_closed(self):
        self.popup_menu = None

    def grab_focus(self):
        # Yalnizca odak baska bir uygulamadayken (veya hicbir yerdeyken) odagi al;
        # boylece baska bir pencerede yazarken odak calinmaz.
        try:
            if self.root.focus_get() is None:
                self.root.focus_force()
        except Exception:
            pass

    def keep_low(self):
        try:
            self.root.lower()
        except Exception:
            pass

    def tick(self):
        self.keep_low()
        self.root.after(1500, self.tick)

    def run(self):
        self.root.mainloop()

def show_menu():
    """Panel düğmesinden açılan uygulama menüsü (panel düğmesinin üstünde açılır)."""
    root = tk.Tk(className="armos-menu")
    root.withdraw()
    root.overrideredirect(True)
    apps = read_desktop_files()
    sw = root.winfo_screenwidth(); sh = root.winfo_screenheight()
    items = build_menu_items(apps)
    closed = {"v": False}
    def on_close():
        closed["v"] = True
        try: root.destroy()
        except Exception: pass
    def open_popup():
        if closed["v"]:
            return
        try:
            p = Popup(root, items, 8, 0, on_close=on_close)
            y = max(4, sh - 48 - p.h - 2)
            p.geometry("%dx%d+%d+%d" % (p.w, p.h, 8, y))
        except Exception as e:
            log("panel menusu acilamadi: %s" % e)
            on_close()
    def watchdog():
        if not closed["v"]:
            on_close()
    root.after(120, open_popup)
    root.after(60000, watchdog)
    root.mainloop()

if __name__ == "__main__":
    if "--menu" in sys.argv[1:]:
        try:
            show_menu()
        except Exception as e:
            log("menu OLUMCUL HATA: %r" % (e,))
    else:
        try:
            Desktop().run()
        except Exception as e:
            log("OLUMCUL HATA: %r" % (e,))
            import traceback
            log(traceback.format_exc())
            raise
