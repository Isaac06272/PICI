package com.gameshelf.app

import java.io.File

data class Game(
    val file: File,
    val name: String,
    val system: GameSystem,
    val detail: String,
)

/** Walks the games folder and recognises game files by extension (and folder name for archives). */
object GameScanner {

    // Windows helper programs that ship next to the real game .exe.
    private val ignoredExe = Regex(
        "(?i)^(unins\\d*|uninstall.*|setup|install(er)?|vc_?redist.*|dxsetup|dxwebsetup|" +
            "dotnet.*|ue4prereq.*|crash(report|handler|pad).*|notification_helper|.*_?updater)$"
    )
    private val archiveExtensions = setOf("zip", "7z")

    fun scan(root: File, maxDepth: Int = 8): List<Game> {
        val found = mutableListOf<Game>()
        walk(root, root, 0, maxDepth, null, found)
        return found.sortedWith(compareBy<Game>({ it.system.ordinal }, { it.name.lowercase() }))
    }

    private fun walk(
        root: File,
        dir: File,
        depth: Int,
        maxDepth: Int,
        inheritedHint: GameSystem?,
        out: MutableList<Game>,
    ) {
        val children = dir.listFiles() ?: return
        val hint = GameSystem.folderHints[dir.name.lowercase()] ?: inheritedHint

        for (f in children) {
            if (f.name.startsWith(".")) continue
            if (f.isDirectory) {
                if (depth < maxDepth && f.name != "Android") walk(root, f, depth + 1, maxDepth, hint, out)
                continue
            }

            val ext = f.extension.lowercase()
            val system = GameSystem.forExtension(ext)
                ?: if (ext in archiveExtensions && hint?.retroArchCore != null) hint else null
            if (system == null) continue

            if (system == GameSystem.PC) {
                if (ignoredExe.matches(f.nameWithoutExtension)) continue
                // "Games/Hollow Knight/hollow_knight.exe" -> "Hollow Knight"
                val inSubfolder = f.parentFile != null && f.parentFile != root
                val name = if (inSubfolder) f.parentFile!!.name else prettify(f.nameWithoutExtension)
                out += Game(f, name, system, "${system.label} · ${f.name}")
            } else {
                out += Game(f, prettify(f.nameWithoutExtension), system, "${system.label} · ${formatSize(f.length())}")
            }
        }
    }

    private fun prettify(name: String) = name.replace('_', ' ').trim()

    fun formatSize(bytes: Long): String = when {
        bytes >= 1L shl 30 -> "%.1f GB".format(bytes / (1L shl 30).toDouble())
        bytes >= 1L shl 20 -> "%.0f MB".format(bytes / (1L shl 20).toDouble())
        else -> "${bytes / 1024} KB"
    }
}
