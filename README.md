# armOS 1.0

**Alpine Linux tabanlı, ARM64, tek tıkla açılan Linux masaüstü.**
Android telefonlarda bir APK olarak, PC'de ise QEMU ile çalışır.

![armOS masaüstü](docs/screenshots/01-masaustu.png)

---

## 1. Hızlı başlangıç

| Nerede? | Ne yapmalısınız? |
|---|---|
| **Android telefon / tablet** | **Releases** sayfasından `armOS-1.0.apk` dosyasını indirin, cihaza kopyalayın, "Bilinmeyen kaynaklara izin ver"i açıp kurun, **armOS** simgesine tek dokunun. |
| **PC (Windows)** | Releases sayfasından `armOS-1.0-disk.qcow2` dosyasını `dist\` klasörüne indirin ve `run-pc.bat` dosyasına çift tıklayın (QEMU kurulu olmalı) ya da aşağıdaki QEMU komutunu çalıştırın. |

> Büyük ikili dosyalar (APK ~298 MB, disk imajları) git deposunda değil, **GitHub Releases** altında yayınlanır:
> `gh release download v1.0 -R bilalberatsimsek94-ops/armOS`

> Uygulama ilk açılışta bileşenleri ve disk imajını çıkarır (telefona göre 1–3 dakika sürer).
> Sonraki açılışlar hızlıdır. Masaüstü yaklaşık 30–60 saniyede gelir.

---

## 2. Telefon (APK)

- Paket adı: `com.armos0` — **Android 5.0 (API 21) ve üzeri**, arm64 cihazlar (Android 5/6 dahil).
- Hiçbir ek uygulama (Termux, Termux:X11, VNC istemcisi vb.) **gerekmez**; her şey APK'nın içindedir.
- APK içinde: Termux QEMU 11 (aarch64), Alpine Linux 7.3.11 çekirdeği + initramfs, 3 GB'lık disk imajı, armOS masaüstü.
- Android 5/6'da çalışabilmesi için yeni NDK ile derlenmiş QEMU ikililerinin ihtiyaç duyduğu
  `strchrnul`, `__write_chk`, `getifaddrs`, `fopen64` gibi sembolleri sağlayan küçük bir
  **uyumluluk katmanı** (`libarmoscompat.so`) uygulamayla birlikte gelir.

### Kullanım
- **Tek dokunma** = sol tık, **sürükleme** = seçme/sürükleme, **uzun basma** = sağ tık, **iki parmakla dokunma** = sağ tık.
- Sağ alttaki **≡** düğmesi araç çubuğunu açar: `Klavye`, `Esc`, `Tab`, `Ctrl`, `Alt`, `Shift`, yön tuşları, `Enter`, `Backspace`, `Del`, `Sağ tık`, `Güç`.
- `Klavye` düğmesi Android'in yumuşak klavyesini açar; yazdığınız her karakter Linux'a iletilir.
- Fiziksel USB/Bluetooth klavye ve fare de desteklenir.
- `Güç` menüsü: Yeniden Başlat, Kapat ve Çık, Bellek (1024/768/512 MB), VM Günlüğü.
- Geri tuşu: uygulamayı arka plana alır (VM çalışmaya devam eder) veya durdurup çıkar.
- Giriş bilgileri (terminalden): kullanıcı `root`, şifre `armos`. Masaüstü otomatik açılır.

### Teknik akış
`MainActivity` → varlıkları çıkarır → `VmService` (ön plan servisi) → QEMU'yu başlatır
(`-M virt -cpu max -m 1024 -smp 2 -device virtio-gpu-pci -device qemu-xhci -device usb-kbd -device usb-tablet -vnc 127.0.0.1:0 -qmp tcp:127.0.0.1:4444 …`)
→ uygulamanın içindeki **RFB (VNC 3.8) istemcisi** (`VncClient.java`) ekranı alır → `VncView` çizer,
dokunmatik ve klavye olaylarını RFB üzerinden QEMU'ya gönderir.

---

## 3. PC'de çalıştırma

### QEMU ile (Windows)
```powershell
dist\run-pc.bat
```
veya elle:
```
qemu-system-aarch64 -M virt -cpu max -m 1024 -smp 2 ^
  -device virtio-gpu-pci -device qemu-xhci -device usb-kbd -device usb-tablet ^
  -kernel kernel\vmlinuz-virt -initrd kernel\initramfs-armos.gz ^
  -append "console=ttyAMA0 root=/dev/vda3 rw quiet loglevel=3" ^
  -drive file=dist\armOS-1.0-disk.qcow2,if=virtio,format=qcow2 ^
  -netdev user,id=n0 -device virtio-net-device,netdev=n0 ^
  -vnc 127.0.0.1:0
```
Ekranın tamamı (1280x800) açılır; masaüstü otomatik gelir. Seri konsol için `-nographic` yerine
`-serial stdio` ekleyebilirsiniz (kullanıcı `root`, şifre `armos`).

### Disk imajlarını başka yerde kullanma
- `dist/armOS-1.0-disk.qcow2` → QEMU için hazır disk (yukarıdaki komut).
- `dist/armOS-1.0-disk.raw.gz` → sıkıştırılmış 3 GB ham imaj (APK'nın içindeki dosyanın aynısı);
  `gunzip` ile açıp herhangi bir arm64 sanal makineye (UTM, QEMU, gerçek ARM cihazı) `-kernel`/`-initrd`
  çekirdek dosyalarıyla bağlayabilirsiniz.

### VNC modu (herhangi bir VNC istemcisiyle)
Konsolda `root` / `armos` ile giriş yapıp:
```sh
armos-vnc 1280x800 24
```
yazın. Masaüstü `vnc://<ip>:5901` adresinde açılır (parolasız, yerel ağ için).

---

## 4. Masaüstü

| Bileşen | Görev |
|---|---|
| **JWM** | Hafif pencere yöneticisi; sağ tık kök menüsü |
| **tint2** | Alt panel: başlatıcılar, görev çubuğu, saat |
| **armOS masaüstü kabuğu** (Tk) | Duvar kağıdı, masaüstü simgeleri, sağ tık menüsü |
| **xterm** | Terminal (`armos-terminal`) |
| **PCManFM** | Dosyalar (`armos-files`) |
| **NetSurf** | Web tarayıcısı (`armos-web`) |
| **Mousepad** | Notlar / metin düzenleyici (`armos-edit`) |
| **Galculator** | Hesap makinesi (`armos-calc`) |
| **htop** | Sistem izleyici (`armos-sysmon`) |
| **GPicView, scrot, Xvnc** | Resim görüntüleyici, ekran görüntüsü, VNC sunucusu |

Masaüstü simgeleri: Terminal, Dosyalar, Web, Notlar, Hesap, Sistem, Hakkında.
Boş alana **sağ tık** → uygulama menüsü. Paneldeki ilk düğme de aynı menüyü açar.
`Hakkında` simgesi yerel tanıtım sayfasını NetSurf ile açar.

![Sağ tık menüsü](docs/screenshots/03-sag-tik-menusu.png)

### Kurulu yazılım
Alpine depoları (`/etc/apk/repositories` → edge/main + edge/community) hazır gelir:
```sh
apk update
apk add firefox mpv python3 git ...
```
Xorg (modesetting + fbdev), mesa, GTK3, fontlar (DejaVu, Noto), dbus, udev, ağ (dhcpcd) kuruludur.

---

## 5. Proje yapısı

```
armOS/
├─ dist/                     ← Releases'ten indirilen ikililer buraya konur
│  ├─ run-pc.bat             ← Windows'ta QEMU ile aç
│  ├─ armOS-1.0.apk          ← (Release) telefona kurulacak dosya (~298 MB)
│  ├─ armOS-1.0-disk.qcow2   ← (Release) PC QEMU için disk imajı
│  └─ armOS-1.0-disk.raw.gz  ← (Release) sıkıştırılmış ham disk (3 GB açılır)
├─ apk/                      ← Android uygulaması (kaynak + derleme betiği)
│  ├─ AndroidManifest.xml
│  ├─ src/com/armos0/        ← MainActivity, VncClient, VncView, VmManager, VmService
│  ├─ res/                   ← simgeler, tema
│  ├─ assets/                ← APK'ya gömülen ikili dosyalar (build çıktısı)
│  ├─ build_apk.py           ← Gradle'sız derleyici (aapt2 + javac + d8 + apksigner)
│  └─ armos.keystore         ← imzalama anahtarı (güvenlik nedeniyle depoya eklenmez; yoksa build_apk.py otomatik üretir)
├─ kernel/                   ← vmlinuz-virt, initramfs-armos.gz
├─ source/                   ← masaüstü kabuğu (desktop.py) ve tema dosyaları
├─ docs/screenshots/         ← ekran görüntüleri
└─ README.md
```

---

## 6. Yeniden derleme (geliştiriciler için)

Gereksinimler: JDK 17, Android SDK (build-tools 34), Python 3 (Pillow), QEMU (yalnızca test için).
Bu makinedeki hazır araçlar `E:\armOS-build\` altındadır.

```powershell
# 1) Yeni disk imajı ve APK varlıklarını hazırla (E:\armOS-build\tools\make_apk_assets.py)
python -X utf8 E:\armOS-build\tools\make_apk_assets.py
# 2) APK'yı derle ve imzala
python -X utf8 apk\build_apk.py
```
Masaüstü katmanını (simge, duvar kağıdı, uygulama betikleri) değiştirmek için:
`E:\armOS-build\armos\overlay\` → `E:\armOS-build\tools\deploy_overlay.py` → `make_apk_assets.py` → `build_apk.py`.

### Doğrulama
- `E:\armOS-build\tools\test_phone_cmd.py`: telefonun kullandığı komutun aynısıyla (raw disk, `-display none`,
  `-vnc 127.0.0.1:0`, `-qmp`) açılışı ve RFB 3.8 istemci akışını test eder: açılış, tıklama, klavye, sağ tık menüsü, uygulama başlatma.
- `E:\armOS-build\tools\test_java_vnc.py`: telefondaki `VncClient.java`nın aynısını PC JVM'inde QEMU VNC sunucusuna karşı çalıştırır.
- `E:\armOS-build\tools\test_desktop.py` / `test_vnc.py`: ekran görüntüsü ve VNC modu testleri.

---

## 7. Bilinen sınırlar
- APK yalnızca **arm64 (aarch64)** cihazlar içindir; 32-bit cihazlarda/emülatörlerde çalışmaz.
- x86 PC emülatörlerinde QEMU TCG ile yavaş çalışır (kullanılabilir ama akıcı değildir).
- Masaüstü ilk açılışta 1280x800 çözünürlükte başlar; telefonda ekrana sığdırılır, dikey cihazlarda yazılar küçük görünür.
- Ses aygıtı sanal makinede tanımlı değildir (QEMU ses sürücüsü olmadan derlenmiştir).
- VNC modu parolasızdır; güvenilmeyen ağlarda kullanmayın.

## 8. Lisans / kaynaklar
Alpine Linux (MIT/GPL), QEMU (GPLv2, Termux paketleri), JWM (MIT), tint2 (GPLv2), PCManFM (GPLv2),
NetSurf (GPLv2), Mousepad, Galculator, xterm, Xorg, Tk. armOS katmanı ve Android uygulaması bu proje için yazılmıştır.

**armOS 1.0** — Alpine Linux tabanlı, QEMU destekli.
