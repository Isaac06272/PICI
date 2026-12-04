# Game Shelf

A clean, all-in-one game library for Android, with emulators built in.

**[⬇ Download the latest APK](https://github.com/Isaac06272/PICI/releases/download/latest/GameShelf.apk)** · Android 8.0+

Point Game Shelf at your games folder. It sorts everything by system, shows box art where it can find it, and plays most systems right inside the app, with touch controls, controller support and automatic saves.

## What runs where

| Built in (no other app needed) | Needs a separate emulator app |
|---|---|
| NES · SNES · Game Boy / Color / Advance · Nintendo 64 · Nintendo DS · Nintendo 3DS · Mega Drive / Genesis · Master System · Game Gear · PlayStation · PSP · PC Engine · Neo Geo Pocket · WonderSwan · Atari Lynx / 2600 / 7800 · Arcade (FBNeo) · DOS PC games | GameCube / Wii (Dolphin) · Nintendo Switch (a Switch emulator) · PC / Windows (Winlator) |

**PC games:** classic DOS games (`.exe`/`.com`, or a zipped game in a `DOS/` folder) play right inside Game Shelf. Game Shelf reads each program's header to tell DOS programs from Windows ones. Windows games run in Winlator: running them needs a full Windows compatibility layer (Wine plus an x86 translator), which is far too big to build into a game library.

**Windows games with one tap:** install [Winlator Cmod](https://github.com/coffincolors/winlator). Then tapping a Windows game in Game Shelf starts it straight inside Winlator:
- Games in your **Download** folder (Winlator's D: drive) just work. Game Shelf writes a Winlator shortcut for them in `Download/Game Shelf/Winlator`.
- Games installed inside Winlator (on its C: drive): in Winlator, open **Shortcuts**, then use **Export to frontend**. Game Shelf lists everything in `Download/Winlator/Frontend` automatically.
- Settings → Windows games picks which Winlator container runs them (container 1 by default).

The original Winlator can't start games for other apps, so with it Game Shelf just opens Winlator.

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
Download/
  Hollow Knight/hollow_knight.exe   ← Windows games: listed by folder name, start in Winlator Cmod
```

Tip: name your files the No-Intro way, for example `Game Name (USA).gba`, and Game Shelf will find their box art automatically.

## Building

GitHub Actions builds the APK on every push to `main` and publishes it to the **latest** release. A second job installs it on an Android emulator and saves screenshots of every screen to the `screenshots` branch.

To build locally, open the project in Android Studio and choose Build → Build APK(s).

## Credits and licence

Emulation is powered by [LibretroDroid](https://github.com/Swordfish90/LibretroDroid) and [RadialGamePad](https://github.com/Swordfish90/RadialGamePad) by Filippo Scognamiglio. The cores are open-source libretro emulators, built by the [LemuroidCores](https://github.com/Swordfish90/LemuroidCores) project. Those libraries are GPL-3.0, so Game Shelf is distributed under the **GPL-3.0** too.

Use only games you own and have dumped yourself, or free homebrew.
