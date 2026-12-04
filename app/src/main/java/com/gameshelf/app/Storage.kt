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

    /** Winlator container that Enji's own shortcuts run in (Winlator numbers them from 1). */
    var winlatorContainer: Int
        get() = sp.getInt("winlator_container", 1)
        set(value) = sp.edit().putInt("winlator_container", value).apply()

    // Touch controls (Settings or Pause menu > Customize touch controls).
    var padScale: Float
        get() = sp.getFloat("pad_scale", 1f)
        set(value) = sp.edit().putFloat("pad_scale", value).apply()

    var padOpacity: Float
        get() = sp.getFloat("pad_opacity", 1f)
        set(value) = sp.edit().putFloat("pad_opacity", value).apply()

    /** Small vibration when a touch control is pressed. */
    var padHaptics: Boolean
        get() = sp.getBoolean("pad_haptics", true)
        set(value) = sp.edit().putBoolean("pad_haptics", value).apply()

    /** Where each touch control sits, per kind of console and orientation (only moved ones). */
    fun touchLayout(layout: PadLayout, landscape: Boolean): Map<String, Placement> =
        TouchLayouts.decode(sp.getString(touchKey(layout, landscape), "")!!)

    fun setTouchLayout(layout: PadLayout, landscape: Boolean, places: Map<String, Placement>) =
        sp.edit().putString(touchKey(layout, landscape), TouchLayouts.encode(places)).apply()

    private fun touchKey(layout: PadLayout, landscape: Boolean) =
        "touch_${layout.name}_${if (landscape) "land" else "port"}"

    /** Controller remapping: physical key code -> the button it acts as. */
    var buttonMap: Map<Int, Int>
        get() = sp.getString("button_map", "")!!.split(';').mapNotNull { pair ->
            val (a, b) = pair.split('=').takeIf { it.size == 2 } ?: return@mapNotNull null
            val k = a.toIntOrNull() ?: return@mapNotNull null
            val v = b.toIntOrNull() ?: return@mapNotNull null
            k to v
        }.toMap()
        set(value) = sp.edit().putString("button_map", value.entries.joinToString(";") { "${it.key}=${it.value}" }).apply()

    var showAndroidGames: Boolean
        get() = sp.getBoolean("show_android_games", true)
        set(value) = sp.edit().putBoolean("show_android_games", value).apply()

    var showControls: Boolean
        get() = sp.getBoolean("show_controls", true)
        set(value) = sp.edit().putBoolean("show_controls", value).apply()
}
