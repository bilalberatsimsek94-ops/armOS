@echo off
rem armOS 1.0 - PC'de QEMU ile tek tikla baslatma (Windows, QEMU kurulu olmali)
setlocal
set "ARMOS=%~dp0"
set "QEMU=qemu-system-aarch64"
if exist "E:\armOS-build\qemu\qemu-system-aarch64.exe" set "QEMU=E:\armOS-build\qemu\qemu-system-aarch64.exe"
if not exist "%ARMOS%armOS-1.0-disk.qcow2" (
  echo armOS-1.0-disk.qcow2 bulunamadi.
  pause
  exit /b 1
)
echo armOS 1.0 baslatiliyor...
start "" "%QEMU%" -M virt -cpu max -m 1024 -smp 2 ^
  -device virtio-gpu-pci -device qemu-xhci -device usb-kbd -device usb-tablet ^
  -kernel "%ARMOS%..\kernel\vmlinuz-virt" -initrd "%ARMOS%..\kernel\initramfs-armos.gz" ^
  -append "console=ttyAMA0 root=/dev/vda3 rw quiet loglevel=3" ^
  -drive "file=%ARMOS%armOS-1.0-disk.qcow2,if=virtio,format=qcow2" ^
  -netdev user,id=n0 -device virtio-net-device,netdev=n0 ^
  -display gtk
endlocal
