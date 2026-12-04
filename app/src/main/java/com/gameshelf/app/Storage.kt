package com.gameshelf.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import androidx.core.content.ContextCompat
import java.io.File

object StorageAccess {

    fun has(ctx: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED
        }

    val downloadFolder: File
        get() = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)

    /** Turns a folder picked in the system picker into a real path emulators can read. */
    fun treeUriToFile(uri: Uri): File? {
        val id = try {
            DocumentsContract.getTreeDocumentId(uri)
        } catch (e: Exception) {
            return null
        }
        val parts = id.split(":", limit = 2)
        val volume = parts[0]
        val relative = parts.getOrElse(1) { "" }
        val base = when {
            volume.equals("primary", ignoreCase = true) -> Environment.getExternalStorageDirectory()
            volume.matches(Regex("[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}")) -> File("/storage/$volume")
            else -> return null
        }
        return if (relative.isEmpty()) base else File(base, relative)
    }
}

class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("gameshelf", Context.MODE_PRIVATE)

    var folder: String?
        get() = sp.getString("folder", null)
        set(value) = sp.edit().putString("folder", value).apply()

    /** Package of the emulator for a system, or [Launcher.BUILT_IN]. Null = default. */
    fun appFor(system: GameSystem): String? = sp.getString("app_${system.name}", null)

    fun setAppFor(system: GameSystem, pkg: String) =
        sp.edit().putString("app_${system.name}", pkg).apply()

    fun lastPlayed(gameId: String): Long = sp.getLong("played_$gameId", 0L)

    fun markPlayed(gameId: String) =
        sp.edit().putLong("played_$gameId", System.currentTimeMillis()).apply()

    var sounds: Boolean
        get() = sp.getBoolean("sounds", true)
        set(value) = sp.edit().putBoolean("sounds", value).apply()

    var intro: Boolean
        get() = sp.getBoolean("intro", true)
        set(value) = sp.edit().putBoolean("intro", value).apply()

    var animatedBackground: Boolean
        get() = sp.getBoolean("animated_background", true)
        set(value) = sp.edit().putBoolean("animated_background", value).apply()

    /** Winlator container that Game Shelf's own shortcuts run in (Winlator numbers them from 1). */
    var winlatorContainer: Int
        get() = sp.getInt("winlator_container", 1)
        set(value) = sp.edit().putInt("winlator_container", value).apply()

    var showControls: Boolean
        get() = sp.getBoolean("show_controls", true)
        set(value) = sp.edit().putBoolean("show_controls", value).apply()
}
