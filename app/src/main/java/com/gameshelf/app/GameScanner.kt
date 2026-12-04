package com.gameshelf.app

import java.io.File
import java.io.RandomAccessFile

data class Game(
    val file: File,
    val name: String,
    val system: GameSystem,
    val detail: String,
) {
    val id: String get() = file.path
}

/** Walks the games folder and recognises game files by extension (and folder name for .zip files). */
object GameScanner {

    // Windows helper programs that ship next to the real game .exe.
    private val ignoredExe = Regex(
        "(?i)^(unins\\d*|uninstall.*|setup|install(er)?|vc_?redist.*|dxsetup|dxwebsetup|" +
            "dotnet.*|ue4prereq.*|crash(report|handler|pad).*|notification_helper|.*_?updater)$"
    )
    // Helper programs that come with DOS games.
    private val dosHelpers = Regex(
        "(?i)^(setup|install|instal|config|setsound|sound|sndsetup|soundset|setblast|setmain|setd|" +
            "readme|catalog|order|patch|dos4gw|cwsdpmi|pkunzip|unzip|lha|univbe|vesa.*|ipxsetup|sersetup|go32.*)$"
    )
    private val skipFolders = setOf("android", "bios", "saves", "states")
    // Engine data that sits next to Doom games but isn't a game.
    private val doomHelpers = setOf("prboom", "prboom-plus", "freedm-extras")

    /** Which built-in system plays a single file (used when a game is opened directly). */
    fun systemFor(f: File): GameSystem? = when {
        f.extension.equals("exe", true) && f.nameWithoutExtension.equals("doukutsu", true) -> GameSystem.CAVESTORY
        f.name.equals("pak0.pak", true) -> GameSystem.QUAKE
        generateSequence(f.parentFile) { it.parentFile }.take(4).any { it.name.equals("scummvm", true) } -> GameSystem.SCUMMVM
        else -> GameSystem.forExtension(f.extension)
    }

    /** The file to hand ScummVM: its own ".scummvm" file if there is one, else any game file. */
    fun scummvmContent(folder: File): File? {
        val files = folder.walkTopDown().maxDepth(3).filter { it.isFile && !it.name.startsWith(".") }.toList()
        return files.firstOrNull { it.extension.equals("scummvm", true) }
            ?: files.filterNot { it.extension.lowercase() in setOf("txt", "pdf", "jpg", "png", "html", "url", "ini") }
                .minByOrNull { it.path.count { c -> c == File.separatorChar } * 1000 + it.name.length }
            ?: files.firstOrNull()
    }

    fun scan(root: File, maxDepth: Int = 8): List<Game> {
        val found = mutableListOf<Game>()
        val programs = linkedMapOf<File, MutableList<File>>()
        walk(root, root, 0, maxDepth, null, found, programs)
        // A PC game folder usually holds several programs; list the folder once, with its main one.
        for ((folder, files) in programs) {
            val main = pickProgram(folder, files)
            addProgram(found, main, folder.name)
        }
        // Shortcuts exported from Winlator ("Export to frontend"), wherever the games folder is.
        val export = Winlator.exportFolder
        if (!export.canonicalPath.startsWith(root.canonicalPath)) found += Winlator.exportedGames()
        // A Winlator shortcut and the .exe it starts are the same game: keep the shortcut.
        val viaShortcut = found.filter { it.file.extension.equals("desktop", true) }
            .mapNotNull { g -> Winlator.readDesktop(g.file)?.let { Winlator.androidPathFor(it.windowsPath)?.path } }
            .toSet()
        return found
            .filterNot { it.system == GameSystem.PC && it.file.path in viaShortcut }
            .distinctBy { it.id }
            .sortedBy { it.name.lowercase() }
    }

    private fun addProgram(found: MutableList<Game>, f: File, name: String) {
        val dos = f.extension.equals("com", true) || isDosProgram(f)
        found += Game(f, name, if (dos) GameSystem.DOS else GameSystem.PC, f.name)
    }

    private fun walk(
        root: File, dir: File, depth: Int, maxDepth: Int, inheritedHint: GameSystem?,
        out: MutableList<Game>, programs: MutableMap<File, MutableList<File>>,
    ) {
        val children = dir.listFiles() ?: return
        val hint = GameSystem.folderHints[dir.name.lowercase()] ?: inheritedHint

        // "ScummVM/Beneath a Steel Sky/..." : every folder in a ScummVM folder is one game.
        if (dir.name.equals("scummvm", true)) {
            for (game in children.filter { it.isDirectory && !it.name.startsWith(".") }) {
                scummvmContent(game)?.let { out += Game(it, cleanName(game.name), GameSystem.SCUMMVM, "ScummVM") }
            }
            return
        }

        for (f in children) {
            if (f.name.startsWith(".")) continue
            if (f.isDirectory) {
                if (depth < maxDepth && f.name.lowercase() !in skipFolders) walk(root, f, depth + 1, maxDepth, hint, out, programs)
                continue
            }

            val ext = f.extension.lowercase()
            if (ext == "desktop") {
                Winlator.readDesktop(f)?.let { out += Game(f, cleanName(it.name), GameSystem.PC, "Winlator shortcut") }
                continue
            }
            if (ext == "exe" && f.nameWithoutExtension.equals("doukutsu", true)) {
                // Cave Story's freeware release, played by the NXEngine engine.
                out += Game(f, "Cave Story", GameSystem.CAVESTORY, "NXEngine")
                continue
            }
            if (ext == "pak") {
                // Quake: "<game>/id1/pak0.pak". Only the first pak starts the game.
                if (f.name.equals("pak0.pak", true) && dir.name.equals("id1", true)) {
                    val folder = dir.parentFile?.takeIf { it != root }?.name ?: "Quake"
                    out += Game(f, cleanName(folder), GameSystem.QUAKE, "Quake engine")
                }
                continue
            }
            if (ext == "wad" && f.nameWithoutExtension.lowercase() in doomHelpers) continue
            if (ext == "exe" || ext == "com") {
                if (ignoredExe.matches(f.nameWithoutExtension)) continue
                val parent = f.parentFile
                if (parent != null && parent != root) {
                    // "Games/Hollow Knight/hollow_knight.exe" -> "Hollow Knight"
                    programs.getOrPut(parent) { mutableListOf() } += f
                } else {
                    addProgram(out, f, cleanName(f.nameWithoutExtension))
                }
                continue
            }

            val system = GameSystem.forExtension(ext)
                ?: if (ext == "zip" && hint?.builtIn == true) hint else null
            if (system == null) continue
            out += Game(f, cleanName(f.nameWithoutExtension), system, formatSize(f.length()))
        }
    }

    /** The program that starts the game: named like its folder if possible, never an installer. */
    private fun pickProgram(folder: File, files: List<File>): File {
        val usable = files.filterNot { dosHelpers.matches(it.nameWithoutExtension) }.ifEmpty { files }
        val key = folder.name.lowercase().filter { it.isLetterOrDigit() }
        fun matchesFolder(f: File): Boolean {
            val n = f.nameWithoutExtension.lowercase().filter { it.isLetterOrDigit() }
            return n.length >= 3 && key.isNotEmpty() && (key.startsWith(n) || n.startsWith(key) || key.contains(n))
        }
        return usable.maxWith(
            compareBy<File>({ matchesFolder(it) }, { it.extension.equals("exe", true) }, { it.length() })
        )
    }

    /**
     * True for MS-DOS programs (including DOS/4GW games like Doom), false for Windows ones.
     * Windows programs have a "PE" (or old "NE") header after the DOS stub; DOS programs don't.
     */
    fun isDosProgram(f: File): Boolean = try {
        RandomAccessFile(f, "r").use { raf ->
            val len = raf.length()
            if (len < 64) return false
            if (raf.read() != 'M'.code || raf.read() != 'Z'.code) return false
            raf.seek(0x3C)
            val off = Integer.reverseBytes(raf.readInt()).toLong() and 0xFFFFFFFFL
            if (off < 64 || off + 2 > len) return true
            raf.seek(off)
            val sig = String(byteArrayOf(raf.readByte(), raf.readByte()), Charsets.US_ASCII)
            sig != "PE" && sig != "NE"
        }
    } catch (e: Exception) {
        false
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
