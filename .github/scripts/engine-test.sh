#!/usr/bin/env bash
# Starts one free game per new engine on the emulator and records whether it runs.
set -x
PKG=com.gameshelf.app
G=/sdcard/Games
OUT=shots
mkdir -p "$OUT" lib/Doom lib/ScummVM "lib/PC/Cave Story"

curl -sSL -o fd.zip https://github.com/freedoom/freedoom/releases/download/v0.13.0/freedoom-0.13.0.zip && unzip -j -o -q fd.zip '*/freedoom1.wad' -d lib/Doom
git clone -q --depth 1 https://github.com/libretro/nxengine-libretro nx && cp -r nx/datafiles/. "lib/PC/Cave Story/"
curl -sSL -o fotaq.zip "https://downloads.scummvm.org/frs/extras/Flight%20of%20the%20Amazon%20Queen/FOTAQ_Floppy.zip" && mkdir -p "lib/ScummVM/Flight of the Amazon Queen" && unzip -o -q fotaq.zip -d "lib/ScummVM/Flight of the Amazon Queen"
find lib -maxdepth 3 | head -40

adb install -r Enji.apk
adb shell settings put system accelerometer_rotation 0
adb shell wm user-rotation lock 1 || true
adb shell rm -rf $G
adb push lib $G
adb shell appops set $PKG MANAGE_EXTERNAL_STORAGE allow
adb shell am start -n $PKG/.MainActivity --es folder $G
sleep 15
adb exec-out screencap -p > "$OUT/library.png"

run() { # name, path
  adb logcat -c
  adb shell am force-stop $PKG
  adb shell am start -n $PKG/.MainActivity --es play "$2"
  sleep 75
  adb shell input gamepad keyevent KEYCODE_BUTTON_START; sleep 3
  adb shell input gamepad keyevent KEYCODE_BUTTON_A; sleep 8
  adb exec-out screencap -p > "$OUT/$1.png"
  adb logcat -d | grep -E "libretro|LibretroDroid|FATAL|UnsatisfiedLink|AndroidRuntime" | tail -40 > "$OUT/$1-log.txt"
  echo "== $1"; cat "$OUT/$1-log.txt"
}
run doom "$G/Doom/freedoom1.wad"
run cavestory "$G/PC/Cave Story/Doukutsu.exe"
SC=$(adb shell ls "\"$G/ScummVM/Flight of the Amazon Queen\"" | tr -d '\r' | grep -iv txt | head -1)
run scummvm "$G/ScummVM/Flight of the Amazon Queen/$SC"
adb shell wm user-rotation lock 0 || true
