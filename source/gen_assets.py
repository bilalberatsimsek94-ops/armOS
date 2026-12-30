"""armOS gorsel varliklari: duvar kagidi, panel ikonlari, uygulama ikonu."""
import os, math, random
from PIL import Image, ImageDraw, ImageFont, ImageFilter

OUT = os.path.dirname(os.path.abspath(__file__))
ICONS = os.path.join(OUT, "icons")
os.makedirs(ICONS, exist_ok=True)
F = r"C:\Windows\Fonts\segoeuib.ttf"
FR = r"C:\Windows\Fonts\segoeui.ttf"
FM = r"C:\Windows\Fonts\consolab.ttf"

def font(path, size):
    try: return ImageFont.truetype(path, size)
    except Exception: return ImageFont.load_default()

def vgrad(w, h, top, bottom):
    im = Image.new("RGB", (w, h))
    d = ImageDraw.Draw(im)
    for y in range(h):
        t = y / (h - 1)
        c = tuple(int(top[i] + (bottom[i] - top[i]) * t) for i in range(3))
        d.line([(0, y), (w, y)], fill=c)
    return im

def wallpaper_size(W, H, path):
    """Degisik cozunurlukler icin parametrik duvar kagidi."""
    im = vgrad(W, H, (5, 16, 30), (10, 52, 74)).convert("RGBA")
    portrait = H > W * 1.15
    k = min(W / 1280.0, H / 800.0) if not portrait else min(W / 800.0, H / 1280.0)
    if portrait:
        k = W / 760.0
    glow = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    g = ImageDraw.Draw(glow)
    cx, cy = (W // 2, int(H * 0.36)) if portrait else (W - 140, H + 60)
    for r, a in [(520, 26), (400, 30), (280, 34), (170, 40)]:
        rr = int(r * k)
        g.ellipse([cx - rr, cy - rr, cx + rr, cy + rr], fill=(32, 178, 170, a))
    glow = glow.filter(ImageFilter.GaussianBlur(int(18 * max(0.6, k))))
    im = Image.alpha_composite(im, glow)
    grid = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    gd = ImageDraw.Draw(grid)
    step = max(32, int(64 * k))
    for x in range(0, W, step):
        gd.line([(x, 0), (x, H)], fill=(160, 220, 235, 14))
    for y in range(0, H, step):
        gd.line([(0, y), (W, y)], fill=(160, 220, 235, 14))
    im = Image.alpha_composite(im, grid)
    d = ImageDraw.Draw(im)
    if portrait:
        # dikey: logo ortada ustte
        bw = int(150 * k)
        bx, by = (W - bw) // 2, int(H * 0.22)
        d.rounded_rectangle([bx, by, bx + bw, by + bw], radius=int(34 * k), fill=(20, 160, 150, 255))
        d.rounded_rectangle([bx + int(12 * k), by + int(12 * k), bx + bw - int(12 * k), by + bw - int(12 * k)], radius=int(26 * k), fill=(8, 34, 46, 255))
        d.text((W // 2, by + bw // 2), ">_", font=font(FM, int(58 * k)), fill=(120, 235, 220, 255), anchor="mm")
        f1 = font(F, int(118 * k))
        d.text((W // 2, by + bw + int(70 * k)), "armOS", font=f1, fill=(240, 250, 255, 255), anchor="mm")
        d.rounded_rectangle([W // 2 - int(125 * k), by + bw + int(150 * k), W // 2 + int(125 * k), by + bw + int(158 * k)], radius=4, fill=(32, 200, 185, 255))
        f2 = font(FR, int(34 * k))
        d.text((W // 2, by + bw + int(205 * k)), "Linux  •  ARM64", font=f2, fill=(170, 205, 220, 255), anchor="mm")
        d.text((W // 2, by + bw + int(255 * k)), "Her yerde", font=f2, fill=(170, 205, 220, 255), anchor="mm")
        f3 = font(FR, int(24 * k))
        d.text((W // 2, by + bw + int(310 * k)), "Tek tıkla açılan masaüstü", font=f3, fill=(120, 160, 180, 255), anchor="mm")
        f4 = font(FR, int(20 * k))
        d.text((W // 2, H - int(30 * k)), "armOS 1.0", font=f4, fill=(110, 150, 170, 255), anchor="mm")
        im.convert("RGB").save(path)
        return
    # yatay: olcekli yerlesim (1280x800 referans) — sol seritte masaustu simgeleri icin ~230px bos alan birak
    sx, sy = W / 1280.0, H / 800.0
    s = min(sx, sy)
    P = lambda x, y: (int(x * sx), int(y * sy))
    bx, by = P(310, 150); bs = int(152 * s)
    d.rounded_rectangle([bx, by, bx + bs, by + bs], radius=int(34 * s), fill=(20, 160, 150, 255))
    d.rounded_rectangle([bx + int(12 * s), by + int(12 * s), bx + bs - int(12 * s), by + bs - int(12 * s)], radius=int(26 * s), fill=(8, 34, 46, 255))
    d.text((bx + bs // 2, by + bs // 2), ">_", font=font(FM, int(58 * s)), fill=(120, 235, 220, 255), anchor="mm")
    tx, ty = P(490, 150)
    d.text((tx, ty), "armOS", font=font(F, int(118 * s)), fill=(240, 250, 255, 255))
    lx, ly = P(496, 306)
    d.rounded_rectangle([lx, ly, lx + int(250 * s), ly + int(8 * s)], radius=4, fill=(32, 200, 185, 255))
    d.text(P(498, 340), "Linux  •  ARM64  •  Her yerde", font=font(FR, int(34 * s)), fill=(170, 205, 220, 255))
    d.text(P(498, 394), "Tek tıkla açılan masaüstü", font=font(FR, int(24 * s)), fill=(120, 160, 180, 255))
    # alt bilgi satiri: panelin ustunde kalsin (ust sag kose)
    f4 = font(FR, int(20 * s))
    d.text((W - int(40 * sx), H - int(30 * sy)), "armOS 1.0", font=f4, fill=(110, 150, 170, 255), anchor="ra")
    im.convert("RGB").save(path)

WALLPAPERS = [(1024, 768), (1280, 800), (1280, 720), (1366, 768), (1600, 900), (1920, 1080), (1920, 1200), (2560, 1600),
              (800, 480), (1024, 600), (854, 480), (960, 540),
              (720, 1280), (800, 1280), (1080, 1920), (1080, 2340), (1080, 2400), (1200, 1920), (1440, 2560), (1600, 2560), (1440, 3200)]

def wallpapers_all():
    wd = os.path.join(OUT, "wallpapers")
    os.makedirs(wd, exist_ok=True)
    for (w, h) in WALLPAPERS:
        wallpaper_size(w, h, os.path.join(wd, "wallpaper-%dx%d.png" % (w, h)))
    # genel yedek
    wallpaper_size(1280, 800, os.path.join(OUT, "wallpaper.png"))

def wallpaper():
    W, H = 1024, 768
    im = vgrad(W, H, (5, 16, 30), (10, 52, 74)).convert("RGBA")
    # isik halkalari
    glow = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    g = ImageDraw.Draw(glow)
    for r, a in [(520, 26), (400, 30), (280, 34), (170, 40)]:
        g.ellipse([W - 140 - r, H + 60 - r, W - 140 + r, H + 60 + r], fill=(32, 178, 170, a))
    glow = glow.filter(ImageFilter.GaussianBlur(18))
    im = Image.alpha_composite(im, glow)
    grid = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    gd = ImageDraw.Draw(grid)
    for x in range(0, W, 64):
        gd.line([(x, 0), (x, H)], fill=(160, 220, 235, 14))
    for y in range(0, H, 64):
        gd.line([(0, y), (W, y)], fill=(160, 220, 235, 14))
    im = Image.alpha_composite(im, grid)
    d = ImageDraw.Draw(im)
    # armOS logosu (sol ust blok)
    d.rounded_rectangle([84, 150, 236, 302], radius=34, fill=(20, 160, 150, 255))
    d.rounded_rectangle([96, 162, 224, 290], radius=26, fill=(8, 34, 46, 255))
    f = font(FM, 58)
    d.text((160, 224), ">_", font=f, fill=(120, 235, 220, 255), anchor="mm")
    f1 = font(F, 118)
    d.text((264, 150), "armOS", font=f1, fill=(240, 250, 255, 255))
    # alt cizgi
    d.rounded_rectangle([270, 306, 520, 314], radius=4, fill=(32, 200, 185, 255))
    f2 = font(FR, 34)
    d.text((272, 340), "Linux  •  ARM64  •  Her yerde", font=f2, fill=(170, 205, 220, 255))
    f3 = font(FR, 24)
    d.text((272, 394), "Tek tıkla açılan masaüstü", font=f3, fill=(120, 160, 180, 255))
    # alt bilgi cubugu
    f4 = font(FR, 20)
    d.text((84, H - 46), "armOS 1.0  —  Alpine Linux tabanlı, QEMU destekli", font=f4, fill=(110, 150, 170, 255))
    im.convert("RGB").save(os.path.join(OUT, "wallpaper.png"))

def icon_base():
    im = Image.new("RGBA", (128, 128), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    d.rounded_rectangle([4, 4, 123, 123], radius=28, fill=(14, 48, 66, 255), outline=(38, 190, 176, 255), width=4)
    return im, d

def make_icon(name, draw_fn):
    im, d = icon_base()
    draw_fn(im, d)
    im.save(os.path.join(ICONS, name + ".png"))

def ic_terminal(im, d):
    d.rounded_rectangle([24, 32, 104, 96], radius=10, fill=(6, 22, 32, 255), outline=(90, 220, 205, 255), width=3)
    f = font(FM, 34)
    d.text((64, 62), ">_", font=f, fill=(130, 240, 220, 255), anchor="mm")

def ic_files(im, d):
    d.rounded_rectangle([22, 42, 68, 60], radius=5, fill=(240, 180, 60, 255))
    d.rounded_rectangle([22, 50, 106, 98], radius=9, fill=(250, 200, 80, 255))
    d.rounded_rectangle([22, 62, 106, 98], radius=9, fill=(255, 214, 102, 255))

def ic_web(im, d):
    d.ellipse([26, 28, 102, 104], outline=(90, 210, 235, 255), width=4)
    d.ellipse([48, 28, 80, 104], outline=(90, 210, 235, 255), width=3)
    d.line([(26, 66), (102, 66)], fill=(90, 210, 235, 255), width=3)
    d.line([(32, 48), (96, 48)], fill=(90, 210, 235, 255), width=2)
    d.line([(32, 84), (96, 84)], fill=(90, 210, 235, 255), width=2)

def ic_edit(im, d):
    d.rounded_rectangle([30, 28, 86, 102], radius=7, fill=(235, 242, 248, 255))
    for y in (46, 60, 74):
        d.line([(40, y), (76, y)], fill=(110, 140, 160, 255), width=4)
    d.polygon([(74, 86), (100, 48), (110, 55), (84, 94)], fill=(250, 190, 60, 255))
    d.polygon([(74, 86), (84, 94), (70, 100)], fill=(40, 40, 40, 255))

def ic_sysmon(im, d):
    pts = [(26, 80), (42, 80), (50, 56), (60, 94), (70, 44), (80, 80), (102, 80)]
    d.line(pts, fill=(120, 235, 150, 255), width=6, joint="curve")
    d.rounded_rectangle([22, 24, 106, 104], radius=10, outline=(120, 235, 150, 255), width=3)

def ic_calc(im, d):
    d.rounded_rectangle([34, 22, 94, 106], radius=10, fill=(30, 40, 52, 255), outline=(160, 190, 210, 255), width=3)
    d.rounded_rectangle([42, 30, 86, 50], radius=4, fill=(150, 220, 200, 255))
    for r in range(3):
        for c in range(3):
            x = 44 + c * 15; y = 60 + r * 14
            d.rounded_rectangle([x, y, x + 10, y + 9], radius=2, fill=(200, 215, 225, 255))

def ic_power(im, d):
    d.arc([36, 38, 92, 94], start=-50, end=230, fill=(250, 110, 110, 255), width=8)
    d.line([(64, 28), (64, 64)], fill=(250, 110, 110, 255), width=8)

def ic_info(im, d):
    d.ellipse([26, 26, 102, 102], outline=(130, 200, 250, 255), width=5)
    f = font(F, 56)
    d.text((64, 62), "i", font=f, fill=(130, 200, 250, 255), anchor="mm")

def app_icon():
    S = 512
    im = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    # arka plan yuvarlak kare
    bg = vgrad(S, S, (8, 34, 52), (12, 92, 106)).convert("RGBA")
    mask = Image.new("L", (S, S), 0)
    ImageDraw.Draw(mask).rounded_rectangle([16, 16, S - 16, S - 16], radius=96, fill=255)
    im.paste(bg, (0, 0), mask)
    d = ImageDraw.Draw(im)
    # ekran cerevesi
    d.rounded_rectangle([86, 120, 426, 350], radius=28, fill=(5, 20, 30, 255), outline=(90, 230, 215, 255), width=10)
    f = font(FM, 120)
    d.text((256, 232), ">_", font=f, fill=(130, 245, 225, 255), anchor="mm")
    # ayak
    d.rounded_rectangle([206, 350, 306, 392], radius=10, fill=(90, 230, 215, 255))
    d.rounded_rectangle([140, 392, 372, 420], radius=14, fill=(90, 230, 215, 255))
    im.save(os.path.join(OUT, "armos-icon.png"))
    # android mipmap boyutlari
    for dens, sz in [("mdpi", 48), ("hdpi", 72), ("xhdpi", 96), ("xxhdpi", 144), ("xxxhdpi", 192)]:
        dd = os.path.join(OUT, "mipmap-" + dens); os.makedirs(dd, exist_ok=True)
        im.resize((sz, sz), Image.LANCZOS).save(os.path.join(dd, "ic_launcher.png"))

if __name__ == "__main__":
    wallpaper()          # eski usul 1024x768 yedek (sonra yeni tasarimla ezilir)
    wallpapers_all()     # asil duvar kagitlari + wallpaper.png (1280x800 yeni tasarim)
    make_icon("armos-terminal", ic_terminal)
    make_icon("armos-files", ic_files)
    make_icon("armos-web", ic_web)
    make_icon("armos-edit", ic_edit)
    make_icon("armos-sysmon", ic_sysmon)
    make_icon("armos-calc", ic_calc)
    make_icon("armos-power", ic_power)
    make_icon("armos-info", ic_info)
    app_icon()
    print("assets ok")
