#!/usr/bin/env bash
# Installs Enji on the emulator and captures every main screen.
set -x
PKG=com.gameshelf.app
G=/sdcard/Games
OUT=shots
mkdir -p "$OUT"

shot() { sleep "${2:-3}"; adb exec-out screencap -p > "$OUT/$1.png"; }
restart() { adb shell am force-stop $PKG; sleep 1; adb shell am start -n $PKG/.MainActivity "$@"; }

adb install -r Enji.apk
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 0
adb shell wm user-rotation lock 0 || true

# 1. First launch (no file access yet)
adb shell am start -n $PKG/.MainActivity
shot 00-intro 5
shot 01-welcome 8

# Sample library: one real free game (µCity) plus placeholder files with homebrew/freeware names.
mkdir -p lib/GBC lib/GBA lib/NES lib/GB lib/SNES lib/N64 lib/PSP lib/NDS lib/Switch "lib/PC/Cave Story" "lib/DOS/Commander Keen"
cp ucity.gbc "lib/GBC/uCity.gbc"
for f in "GBA/Anguna.gba" "GBA/Varooom 3D.gba" "GBA/Celeste Classic.gba" "NES/Blade Buster.nes" "NES/Alter Ego.nes" \
         "NES/Super Tilt Bro.nes" "GB/Tobu Tobu Girl.gb" "GB/Deadeus.gb" "SNES/Super Boss Gaiden.sfc" \
         "N64/Flappy Bird 64.z64" "NDS/Pong DS.nds" "PSP/Cavestory.iso" "Switch/Hello World.nsp" "PC/Cave Story/Doukutsu.exe" \
         "GBA/Advance Wars (USA).gba" "SNES/Aladdin.sfc" "NES/Adventure Island.nes"; do
  head -c 262144 /dev/urandom > "lib/$f"
done
# A DOS program: "MZ" header with no Windows (PE) header, so it's listed as a built-in DOS game.
{ printf 'MZ'; head -c 254 /dev/zero; head -c 4096 /dev/urandom; } > "lib/DOS/Commander Keen/KEEN1.EXE"
cp "lib/DOS/Commander Keen/KEEN1.EXE" "lib/DOS/Commander Keen/SETUP.EXE"
# A shortcut exported from Winlator ("Export to frontend") is listed as a PC game.
mkdir -p wl
printf '[Desktop Entry]\nName=Celeste\nExec=env WINEPREFIX="/data/data/com.winlator.cmod/files/imagefs/home/xuser/.wine" wine C:\\\\\\\\Celeste\\\\\\\\Celeste.exe\nType=Application\n\n[Extra Data]\ncontainer_id=1\n' > wl/Celeste.desktop
cat wl/Celeste.desktop
adb shell mkdir -p /sdcard/Download/Winlator/Frontend
adb push wl/Celeste.desktop /sdcard/Download/Winlator/Frontend/
adb shell rm -rf $G
adb push lib $G
adb shell appops set $PKG MANAGE_EXTERNAL_STORAGE allow

# Box-art server check (from the runner), for the logs.
curl -sS -A Enji -o /tmp/list.html -w "libretro listing: %{http_code}\n" "https://thumbnails.libretro.com/Nintendo%20-%20Game%20Boy%20Advance/Named_Boxarts/" || true
grep -o 'href="[^"]*Advance Wars[^"]*"' /tmp/list.html | head -3 || true
grep -o 'href="[^"]*Advance%20Wars[^"]*"' /tmp/list.html | head -3 || true
head -c 600 /tmp/list.html || true

# 2. Library
restart --es folder $G
shot 02-library 10
sleep 20
shot 02b-library-covers 1
adb logcat -d -s EnjiCovers > "$OUT/covers-log.txt" || true
cat "$OUT/covers-log.txt"

# 3-5. Sheets
restart --es demo game
shot 03-game-details 14
restart --es demo picker
shot 04-emulator-picker 14
restart --es demo settings
shot 05-settings 14
restart --es demo console
shot 05b-console-filter 14

# Controller navigation: move focus with the D-pad, then open a game's details with Y.
restart
sleep 16
adb shell input gamepad keyevent KEYCODE_DPAD_DOWN; sleep 1
adb shell input gamepad keyevent KEYCODE_DPAD_DOWN; sleep 1
adb shell input gamepad keyevent KEYCODE_DPAD_DOWN; sleep 1
adb shell input gamepad keyevent KEYCODE_DPAD_RIGHT
shot 05c-controller-focus 2
adb shell input gamepad keyevent KEYCODE_BUTTON_Y
shot 05d-controller-details 2

# 6-8. Built-in player (portrait)
restart --es play "$G/GBC/uCity.gbc"
shot 06-loading 7
sleep 25
for i in 1 2 3; do adb shell input gamepad keyevent KEYCODE_BUTTON_START; sleep 3; done
shot 07-in-game 4
adb shell input gamepad keyevent KEYCODE_BUTTON_MODE
shot 08-pause-menu 3

# 9. Library with "Continue playing"
restart
shot 09-library-continue 8

# 10. Built-in player (landscape)
adb shell settings put system user_rotation 1
adb shell wm user-rotation lock 1 || true
restart --es play "$G/GBC/uCity.gbc"
sleep 20
for i in 1 2; do adb shell input gamepad keyevent KEYCODE_BUTTON_A; sleep 2; done
shot 10-in-game-landscape 4
adb shell input gamepad keyevent KEYCODE_BUTTON_MODE
shot 11-pause-menu-landscape 3
adb shell input gamepad keyevent KEYCODE_BUTTON_B
sleep 2

# 12. Library in landscape
restart
sleep 3
adb shell settings put system user_rotation 1
adb shell wm user-rotation lock 1 || true
shot 12-library-landscape 10
adb shell settings put system user_rotation 0
adb shell wm user-rotation lock 0 || true

adb logcat -d > "$OUT/logcat.txt" 2>/dev/null || true
ls -la "$OUT"
