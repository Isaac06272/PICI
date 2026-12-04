package com.gameshelf.app

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import java.io.File

/**
 * One-tap Windows games through Winlator.
 *
 * Winlator Cmod (and forks built on it, which keep the com.winlator.cmod classes) has an exported
 * XServerDisplayActivity that starts a game from a ".desktop" shortcut file:
 *   extras: shortcut_path (a real file path), container_id (int, 0 = read it from the file)
 * Front-ends such as Pegasus and Beacon use the same entry point.
 *
 * Game Shelf uses it two ways:
 *  - Shortcuts you export from Winlator (Shortcuts > Export to frontend, saved in
 *    Download/Winlator/Frontend) are listed as PC games and started directly.
 *  - For an .exe found in your Download folder (Winlator's D: drive), Game Shelf writes a
 *    shortcut itself, so the game starts straight away without setting anything up in Winlator.
 */
object Winlator {
    private const val ACTIVITY = "com.winlator.cmod.XServerDisplayActivity"
    private const val CMOD = "com.winlator.cmod"

    /** Where Winlator Cmod puts shortcuts exported "to frontend". */
    val exportFolder: File get() = File(StorageAccess.downloadFolder, "Winlator/Frontend")

    /** Where Game Shelf writes the shortcuts it makes. */
    private val ownFolder: File get() = File(StorageAccess.downloadFolder, "Game Shelf/Winlator")

    /** True if [pkg] is a Winlator build that other apps can start games in. */
    fun canLaunchDirectly(ctx: Context, pkg: String): Boolean = try {
        ctx.packageManager.getActivityInfo(ComponentName(pkg, ACTIVITY), 0).exported
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    /** Winlator Cmod is the build that supports direct launching, so recommend it first. */
    val recommended = CMOD

    // ---------- Shortcut files ----------

    class Desktop(val name: String, val windowsPath: String, val containerId: Int)

    /** Reads a Winlator/Wine ".desktop" shortcut. Null if it isn't one. */
    fun readDesktop(file: File): Desktop? =
        runCatching { file.readLines() }.getOrNull()?.let { readDesktop(it, file.nameWithoutExtension) }

    fun readDesktop(lines: List<String>, fallbackName: String): Desktop? {
        if (lines.none { it.trim() == "[Desktop Entry]" }) return null
        var name = ""
        var exec = ""
        var container = 0
        for (raw in lines) {
            val line = raw.trim()
            when {
                line.startsWith("Name=") -> name = line.removePrefix("Name=")
                line.startsWith("Exec=") -> exec = line.removePrefix("Exec=")
                line.startsWith("container_id=") -> container = line.substringAfter('=').trim().toIntOrNull() ?: 0
                line.startsWith("container_id:") -> container = line.substringAfter(':').trim().toIntOrNull() ?: 0
            }
        }
        val i = exec.lastIndexOf("wine ")
        if (i < 0) return null
        val path = unescape(exec.substring(i + 5))
        return Desktop(name.ifBlank { fallbackName }, path, container)
    }

    /** Same un-escaping Winlator does on the Exec line ("D:\\\\Games\\\\x.exe" -> "D:\Games\x.exe"). */
    private fun unescape(s: String): String =
        s.replace(Regex("\\\\([^\\\\]+)"), "$1")
            .replace(Regex("\\\\([^\\\\]+)"), "$1")
            .replace("\\\\", "\\")
            .trim()

    /** The Android file a Windows path on Winlator's default D: drive (Download) points to. */
    fun androidPathFor(windowsPath: String): File? {
        if (windowsPath.length < 3 || !windowsPath.startsWith("D:", ignoreCase = true)) return null
        val rel = windowsPath.substring(2).trimStart('\\').replace('\\', '/')
        return File(StorageAccess.downloadFolder, rel)
    }

    /** Shortcuts exported from Winlator, as games. */
    fun exportedGames(): List<Game> {
        val files = exportFolder.listFiles { f -> f.isFile && f.extension.equals("desktop", true) } ?: return emptyList()
        return files.mapNotNull { f ->
            val d = readDesktop(f) ?: return@mapNotNull null
            Game(f, GameScanner.cleanName(d.name), GameSystem.PC, "Winlator shortcut")
        }
    }

    /** The D: drive path of a file in Download, e.g. "D:\Hollow Knight\hk.exe". Null if it's elsewhere. */
    private fun windowsPathFor(file: File): String? {
        val base = StorageAccess.downloadFolder.canonicalFile
        val f = file.canonicalFile
        if (!f.path.startsWith(base.path + File.separator)) return null
        return "D:\\" + f.path.substring(base.path.length + 1).replace('/', '\\')
    }

    /** Writes (or refreshes) a shortcut for an .exe in Download. Null if the game isn't on drive D:. */
    private fun makeShortcut(pkg: String, game: Game, containerId: Int): File? {
        val win = windowsPathFor(game.file) ?: return null
        val safeName = game.name.replace(Regex("[\\\\/:*?\"<>|]"), "_")
        val out = File(ownFolder, "$safeName.desktop")
        val content = desktopContent(pkg, game.name, win, game.file.name, containerId)
        return runCatching {
            out.parentFile?.mkdirs()
            if (!out.exists() || out.readText() != content) out.writeText(content)
            out
        }.getOrNull()
    }

    /** The text of a Winlator shortcut that runs [windowsPath] (e.g. "D:\Games\x.exe"). */
    fun desktopContent(pkg: String, name: String, windowsPath: String, exeName: String, containerId: Int): String {
        val home = "/data/data/$pkg/files/imagefs/home/xuser"
        // Winlator un-escapes the Exec line twice, so each backslash is written as four.
        val exec = "env WINEPREFIX=\"$home/.wine\" wine " + windowsPath.replace("\\", "\\\\\\\\")
        val dir = windowsPath.substring(3).substringBeforeLast('\\', "").replace('\\', '/')
        return buildString {
            append("[Desktop Entry]\n")
            append("Name=").append(name).append('\n')
            append("Exec=").append(exec).append('\n')
            append("Type=Application\n")
            append("StartupNotify=true\n")
            append("Path=").append("$home/.wine/dosdevices/d:/$dir").append('\n')
            append("Icon=\n")
            append("StartupWMClass=").append(exeName).append("\n\n")
            append("[Extra Data]\n")
            append("container_id=").append(containerId).append('\n')
        }
    }

    sealed interface Result {
        data object Started : Result
        /** Couldn't start it directly; show this and fall back to opening the app. */
        data class Fallback(val message: String) : Result
    }

    /** Starts [game] inside Winlator [pkg]. */
    fun launch(ctx: Context, pkg: String, game: Game, containerId: Int): Result {
        val desktop: File
        val container: Int
        if (game.file.extension.equals("desktop", true)) {
            desktop = game.file
            container = 0 // Winlator reads it from the shortcut
        } else {
            desktop = makeShortcut(pkg, game, containerId)
                ?: return Result.Fallback(
                    "Winlator can only see your Download folder (its D: drive). " +
                        "Move \"${game.name}\" into Download to start it with one tap."
                )
            container = containerId
        }
        val intent = Intent()
            .setComponent(ComponentName(pkg, ACTIVITY))
            .putExtra("shortcut_path", desktop.absolutePath)
            .putExtra("shortcut_name", game.name)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        if (container > 0) intent.putExtra("container_id", container)
        return try {
            ctx.startActivity(intent)
            Result.Started
        } catch (e: ActivityNotFoundException) {
            Result.Fallback(Launcher.PC_HINT)
        } catch (e: SecurityException) {
            Result.Fallback(Launcher.PC_HINT)
        }
    }
}
