# Game Shelf

An Android launcher for your own game files. It scans a folder, sorts the games by system and opens each one in the right emulator: RetroArch for retro consoles, standalone emulators for PSP, GameCube and Switch, and Winlator for PC games.

Game Shelf doesn't emulate anything itself. It's the library screen that sits in front of the emulators you install.

## 1. Build the APK

1. Install **Android Studio** (free) on a PC or Mac.
2. Unzip this project, then choose **File → Open** and pick the `GameShelf` folder. Wait for the Gradle sync to finish. The first sync downloads a lot.
3. Choose **Build → Build App Bundle(s) / APK(s) → Build APK(s)**.
4. Copy `app/build/outputs/apk/debug/app-debug.apk` to your phone and install it. Allow "install unknown apps" when asked.
   Or plug in your phone with USB debugging on and press ▶ Run.

Needs Android 8.0 or newer.

## 2. Install the emulators

| Games | Install |
|---|---|
| GBA, GB/GBC, NES, SNES, N64, DS, Genesis, PS1 | **RetroArch**. Then open it and use *Load Core → Download a Core* for: mGBA, Gambatte, FCEUmm, Snes9x, Mupen64Plus-Next, melonDS, Genesis Plus GX, PCSX ReARMed |
| PS1 (alternative) | DuckStation |
| PSP | PPSSPP |
| GameCube / Wii | Dolphin |
| Switch | A Switch emulator of your choice. It needs keys and firmware dumped from your own console |
| PC (Windows) | Winlator |

Also give RetroArch its own file-access permission. It reads the game file directly.

## 3. Put your games in a folder

Any layout works, because subfolders are scanned too. For example:

```
Games/
  GBA/      Pokemon Emerald.gba
  SNES/     Chrono Trigger.sfc
  PS1/      Crash.cue + Crash.bin   (only the .cue is listed)
  Switch/   MyGame.nsp
Download/
  Hollow Knight/hollow_knight.exe   ← PC games: listed by folder name
```

A `.zip` or `.7z` file is recognised when it sits in a folder named after its system (`gba`, `snes`, `psx` and so on).

**PC games:** keep them in your **Download** folder, because Winlator's D: drive points there. Winlator can't be told to start an .exe from another app. When you tap a PC game, Game Shelf opens Winlator, and you add the game there once as a shortcut.

## 4. Use it

- On first launch, allow file access, then pick your games folder or tap **Use Download folder**.
- **Tap** a game to play it.
- **Long-press** a game to choose which emulator handles that whole system. Use this if your emulator isn't detected automatically, which is common for Switch emulators because their package names change often.
- Tap **Rescan** after adding games.

## How launching works

- **RetroArch** is started directly with the game and the matching core (`Launcher.kt`). If a game won't start, open RetroArch and check that the core is downloaded.
- **Other emulators** are first asked to open the file the way an "Open with…" menu does. If an emulator doesn't support that, Game Shelf opens the emulator itself and tells you to load the game from inside it.

## Customising

- **Add a system or file type:** edit `Systems.kt`.
- **Change which RetroArch core is used:** edit the `retroArchCore` value for that system in `Systems.kt`. It must match the core's file name, for example `mgba` for `mgba_libretro_android.so`.
- **Change the UI:** edit `MainActivity.kt`, which uses Jetpack Compose.

## Notes

- Use only games you own and have dumped yourself, plus free homebrew. Downloading commercial games you don't own is piracy in most countries.
- The "All files access" permission means this app is meant for sideloading. The Play Store limits that permission.
