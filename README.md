# Enji

A clean, all-in-one game library for Android, with emulators built in.

**[⬇ Download the latest APK](https://github.com/Isaac06272/PICI/releases/download/latest/Enji.apk)** · Android 8.0+

Point Enji at your games folder. It sorts everything by system, shows box art where it can find it, and plays most systems right inside the app, with touch controls, controller support and automatic saves.

## What runs where

| Built in (no other app needed) | Needs a separate emulator app |
|---|---|
| NES · SNES · Game Boy / Color / Advance · Nintendo 64 · Nintendo DS · Nintendo 3DS · Mega Drive / Genesis · Master System · Game Gear · PlayStation · PSP · PC Engine · Neo Geo Pocket · WonderSwan · Atari Lynx / 2600 / 7800 · Arcade (FBNeo) · DOS PC games · ScummVM adventures · Doom · Quake · Cave Story | GameCube / Wii (Dolphin) · Nintendo Switch (a Switch emulator) · PC / Windows (Winlator) |

**PC games, three ways:**
1. **Built in:** DOS games, ScummVM adventures (Monkey Island, Broken Sword…), Doom / Heretic / Hexen, Quake and Cave Story run inside Enji.
2. **Android games and PC engine ports:** games installed on your phone (Stardew Valley, Terraria, GTA…) and fan-made engines that play your PC game files (Half-Life via Xash3D, Morrowind via OpenMW, Diablo via DevilutionX, RollerCoaster Tycoon 2 via OpenRCT2, Fallout CE…) appear on the shelf and open with one tap. Turn this off in Settings if you don't want them.
3. **Windows games** through Winlator (optional, below). On phones with Mali graphics, expect lighter and older games.

Windows games get their covers from the Steam store, looked up by name.

**DOS:** classic DOS games (`.exe`/`.com`, or a zipped game in a `DOS/` folder) play right inside Enji. Enji reads each program's header to tell DOS programs from Windows ones. Windows games run in Winlator: running them needs a full Windows compatibility layer (Wine plus an x86 translator), which is far too big to build into a game library.

**Windows games with one tap:** install [Winlator Cmod](https://github.com/coffincolors/winlator). Then tapping a Windows game in Enji starts it straight inside Winlator:
- Games in your **Download** folder (Winlator's D: drive) just work. Enji writes a Winlator shortcut for them in `Download/Enji/Winlator`.
- Games installed inside Winlator (on its C: drive): in Winlator, open **Shortcuts**, then use **Export to frontend**. Enji lists everything in `Download/Winlator/Frontend` automatically.
- Settings → Windows games picks which Winlator container runs them (container 1 by default).

The original Winlator can't start games for other apps, so with it Enji just opens Winlator.

Each built-in emulator downloads once, about 1–30 MB, the first time you play that system, so the app itself stays small.

## Using it

1. Install the APK and tap **Allow file access**.
2. Choose your games folder, or tap **Use Download folder**.
3. Tap a game to play it. Long-press a game for details or to change its emulator.

**In a game:** tap **MENU** (or press Back) to pause. The pause menu has save and load state, fast-forward, a switch for the touch controls, restart and exit. Your progress also saves automatically when you leave.

**Controllers:** Bluetooth and USB gamepads work automatically. Touch controls hide themselves when a controller is connected.

## Folder layout

Any layout works, because subfolders are scanned:

```
Games/
  GBA/      Pokemon Emerald.gba
  SNES/     Chrono Trigger.sfc
  PS1/      Crash.cue + Crash.bin   (only the .cue is listed)
  PSP/      Game.iso / Game.cso
  arcade/   sf2.zip                 (.zip files are recognised by folder name)
  bios/     scph5501.bin, lynxboot.img …   (BIOS files, if a game needs one)
  DOS/      Commander Keen/KEEN1.EXE   ← DOS games: one folder each, plays built in
  ScummVM/  Monkey Island/…         ← one folder per adventure game; ScummVM detects it
  Doom/     doom2.wad / freedoom1.wad
  Quake/    id1/pak0.pak
  Cave Story/ Doukutsu.exe          ← the freeware release
Download/
  Hollow Knight/hollow_knight.exe   ← Windows games: listed by folder name, start in Winlator Cmod
```

Tip: name your files the No-Intro way, for example `Game Name (USA).gba`, and Enji will find their box art automatically.

## Building

GitHub Actions builds the APK on every push to `main` and publishes it to the **latest** release. Run the workflow by hand with **screenshots** ticked to also install it on an Android emulator and save screenshots (or run `engine-test.sh` to check the PC engines).

To build locally, open the project in Android Studio and choose Build → Build APK(s).

## Credits and licence

Emulation is powered by [LibretroDroid](https://github.com/Swordfish90/LibretroDroid) by Filippo Scognamiglio. The cores are open-source libretro emulators, built by the [LemuroidCores](https://github.com/Swordfish90/LemuroidCores) project. LibretroDroid is GPL-3.0, so Enji is distributed under the **GPL-3.0** too.

Use only games you own and have dumped yourself, or free homebrew.
