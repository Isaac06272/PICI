package com.gameshelf.app

import android.content.Context
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

/**
 * Downloads emulator cores the first time a system is played, so the app itself stays small.
 * Cores come from the LemuroidCores project, which builds them for the LibretroDroid frontend we use.
 */
object CoreManager {
    private const val CORES_VERSION = "1.17.0"
    private const val PPSSPP_ASSETS_VERSION = "1.15"
    private const val BASE = "https://github.com/Swordfish90/LemuroidCores/raw"
    private const val BUILDBOT = "https://buildbot.libretro.com/nightly/android/latest"
    private const val SCUMMVM_ASSETS = "https://buildbot.libretro.com/assets/system/ScummVM.zip"

    private fun coresDir(ctx: Context) = File(ctx.filesDir, "cores/$CORES_VERSION").apply { mkdirs() }
    fun systemDir(ctx: Context) = File(ctx.filesDir, "system").apply { mkdirs() }

    private fun libName(core: String) = "lib${core}_libretro_android.so"

    fun isDownloaded(ctx: Context, core: String) = File(coresDir(ctx), libName(core)).exists()

    /** Returns the core library, downloading it if needed. [onProgress] gets 0..1, or -1 if unknown. */
    suspend fun ensureCore(ctx: Context, core: String, onProgress: (Float) -> Unit): File =
        withContext(Dispatchers.IO) {
            val dest = File(coresDir(ctx), libName(core))
            if (dest.exists()) return@withContext dest
            val abi = Build.SUPPORTED_ABIS.first()
            if (GameSystem.entries.any { it.core == core && it.fromBuildbot }) {
                // libretro's build server ships each core zipped.
                val zip = File(ctx.cacheDir, "$core.zip")
                download("$BUILDBOT/$abi/${core}_libretro_android.so.zip", zip, onProgress)
                unzip(zip, coresDir(ctx)) { it.endsWith(".so") }
                zip.delete()
                File(coresDir(ctx), "${core}_libretro_android.so").takeIf { it.exists() }?.renameTo(dest)
                if (!dest.exists()) throw IOException("The ${core} download didn't contain the emulator")
            } else {
                download("$BASE/$CORES_VERSION/lemuroid_core_$core/src/main/jniLibs/$abi/${libName(core)}", dest, onProgress)
            }
            dest
        }

    /** PPSSPP needs fonts and other files in its system folder. */
    suspend fun ensurePpssppAssets(ctx: Context, onProgress: (Float) -> Unit) = withContext(Dispatchers.IO) {
        val dir = File(systemDir(ctx), "PPSSPP")
        val marker = File(dir, ".version-$PPSSPP_ASSETS_VERSION")
        if (marker.exists()) return@withContext
        val zip = File(ctx.cacheDir, "ppsspp.zip")
        download("$BASE/$PPSSPP_ASSETS_VERSION/assets/ppsspp.zip", zip, onProgress)
        dir.deleteRecursively()
        dir.mkdirs()
        ZipInputStream(zip.inputStream().buffered()).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                val out = File(dir, entry.name)
                if (!out.canonicalPath.startsWith(dir.canonicalPath)) continue
                if (entry.isDirectory) out.mkdirs()
                else {
                    out.parentFile?.mkdirs()
                    out.outputStream().use { zis.copyTo(it) }
                }
            }
        }
        zip.delete()
        marker.createNewFile()
    }

    /**
     * ScummVM's data files and themes (needed by some games). Optional: games that don't need
     * them still run if this download fails, so errors are ignored.
     */
    suspend fun ensureScummvmAssets(ctx: Context, onProgress: (Float) -> Unit) = withContext(Dispatchers.IO) {
        val marker = File(systemDir(ctx), "scummvm/.downloaded")
        if (marker.exists()) return@withContext
        runCatching {
            val zip = File(ctx.cacheDir, "scummvm-assets.zip")
            download(SCUMMVM_ASSETS, zip, onProgress)
            unzip(zip, systemDir(ctx)) { true }
            zip.delete()
            marker.parentFile?.mkdirs()
            marker.createNewFile()
        }
    }

    private fun unzip(zip: File, dir: File, keep: (String) -> Boolean) {
        ZipInputStream(zip.inputStream().buffered()).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                val out = File(dir, entry.name)
                if (!out.canonicalPath.startsWith(dir.canonicalPath)) continue
                if (entry.isDirectory) out.mkdirs()
                else if (keep(entry.name)) {
                    out.parentFile?.mkdirs()
                    out.outputStream().use { zis.copyTo(it) }
                }
            }
        }
    }

    /** Copies BIOS files the user put in "<games folder>/bios" into the emulator system folder. */
    fun syncBios(ctx: Context, gamesFolder: String?) {
        val src = gamesFolder?.let { File(it, "bios") }?.takeIf { it.isDirectory } ?: return
        val dest = systemDir(ctx)
        src.listFiles()?.filter { it.isFile }?.forEach { f ->
            val target = File(dest, f.name)
            if (!target.exists() || target.length() != f.length()) runCatching { f.copyTo(target, overwrite = true) }
        }
    }

    private fun download(url: String, dest: File, onProgress: (Float) -> Unit) {
        val tmp = File(dest.path + ".part")
        var conn = URL(url).openConnection() as HttpURLConnection
        var redirects = 0
        while (conn.responseCode in 300..399 && redirects < 5) {
            val next = conn.getHeaderField("Location") ?: break
            conn.disconnect()
            conn = URL(URL(url), next).openConnection() as HttpURLConnection
            redirects++
        }
        if (conn.responseCode != 200) throw IOException("Download failed (HTTP ${conn.responseCode})")
        val total = conn.contentLengthLong
        conn.inputStream.use { input ->
            tmp.outputStream().use { output ->
                val buf = ByteArray(64 * 1024)
                var done = 0L
                var lastReport = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    output.write(buf, 0, n)
                    done += n
                    if (done - lastReport > 256 * 1024) {
                        lastReport = done
                        onProgress(if (total > 0) done.toFloat() / total else -1f)
                    }
                }
            }
        }
        conn.disconnect()
        if (!tmp.renameTo(dest)) throw IOException("Couldn't save ${dest.name}")
        onProgress(1f)
    }
}
