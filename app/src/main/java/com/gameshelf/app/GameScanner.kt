package com.gameshelf.app

import java.io.File
import java.net.URLEncoder

data class Game(
    val file: File,
    val name: String,
    val system: GameSystem,
    val detail: String,
) {
    val id: String get() = file.path

    /** Box art from the libretro thumbnail server, matched by No-Intro file name. */
    val boxArtUrl: String?
        get() {
            val folder = system.thumbnails ?: return null
            val base = file.nameWithoutExtension.replace(Regex("[&*/:`<>?\\\\|\"]"), "_")
            fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
            return "https://thumbnails.libretro.com/${enc(folder)}/Named_Boxarts/${enc(base)}.png"
        }
}

/** Walks the games folder and recognises game files by extension (and folder name for .zip files). */
object GameScanner {

    // Windows helper programs that ship next to the real game .exe.
    private val ignoredExe = Regex(
        "(?i)^(unins\\d*|uninstall.*|setup|install(er)?|vc_?redist.*|dxsetup|dxwebsetup|" +
            "dotnet.*|ue4prereq.*|crash(report|handler|pad).*|notification_helper|.*_?updater)$"
    )
    private val skipFolders = setOf("android", "bios", "saves", "states")

    fun scan(root: File, maxDepth: Int = 8): List<Game> {
        val found = mutableListOf<Game>()
        walk(root, root, 0, maxDepth, null, found)
        return found.distinctBy { it.id }.sortedBy { it.name.lowercase() }
    }

    private fun walk(root: File, dir: File, depth: Int, maxDepth: Int, inheritedHint: GameSystem?, out: MutableList<Game>) {
        val children = dir.listFiles() ?: return
        val hint = GameSystem.folderHints[dir.name.lowercase()] ?: inheritedHint

        for (f in children) {
            if (f.name.startsWith(".")) continue
            if (f.isDirectory) {
                if (depth < maxDepth && f.name.lowercase() !in skipFolders) walk(root, f, depth + 1, maxDepth, hint, out)
                continue
            }

            val ext = f.extension.lowercase()
            val system = GameSystem.forExtension(ext)
                ?: if (ext == "zip" && hint?.builtIn == true) hint else null
            if (system == null) continue

            if (system == GameSystem.PC) {
                if (ignoredExe.matches(f.nameWithoutExtension)) continue
                // "Games/Hollow Knight/hollow_knight.exe" -> "Hollow Knight"
                val parent = f.parentFile
                val name = if (parent != null && parent != root) parent.name else cleanName(f.nameWithoutExtension)
                out += Game(f, name, system, f.name)
            } else {
                out += Game(f, cleanName(f.nameWithoutExtension), system, formatSize(f.length()))
            }
        }
    }

    /** "Pokemon - Emerald Version (USA, Europe) [!]" -> "Pokemon - Emerald Version" */
    fun cleanName(raw: String): String {
        val cleaned = raw.replace('_', ' ')
            .replace(Regex("\\s*[\\(\\[][^\\)\\]]*[\\)\\]]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        return cleaned.ifEmpty { raw }
    }

    fun formatSize(bytes: Long): String = when {
        bytes >= 1L shl 30 -> "%.1f GB".format(bytes / (1L shl 30).toDouble())
        bytes >= 1L shl 20 -> "%.0f MB".format(bytes / (1L shl 20).toDouble())
        else -> "${maxOf(1, bytes / 1024)} KB"
    }
}
