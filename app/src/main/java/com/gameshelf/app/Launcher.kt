package com.gameshelf.app

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Environment
import androidx.core.content.FileProvider
import java.io.File

data class AppChoice(val label: String, val pkg: String, val recommended: Boolean)

/** Starts the right emulator for a game. */
object Launcher {

    val retroArchPackages = listOf("com.retroarch.aarch64", "com.retroarch", "com.retroarch.ra32")
    private const val RETROARCH_ACTIVITY = "com.retroarch.browser.retroactivity.RetroActivityFuture"

    const val PC_HINT =
        "Winlator is open. Add the game from its Shortcuts or file manager. " +
            "Tip: Winlator's D: drive is your Download folder, so keeping PC games there makes them easy to find."

    fun isInstalled(ctx: Context, pkg: String): Boolean = try {
        ctx.packageManager.getPackageInfo(pkg, 0)
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    private fun candidates(system: GameSystem): List<String> =
        (if (system.retroArchCore != null) retroArchPackages else emptyList()) + system.knownApps

    /** First installed emulator that suits this system, or null. */
    fun defaultApp(ctx: Context, system: GameSystem): String? =
        candidates(system).firstOrNull { isInstalled(ctx, it) }

    /** Every launchable app, with suitable emulators first. */
    fun appChoices(ctx: Context, system: GameSystem): List<AppChoice> {
        val pm = ctx.packageManager
        val wanted = candidates(system).toSet()
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        @Suppress("DEPRECATION")
        return pm.queryIntentActivities(launcherIntent, 0)
            .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
            .distinctBy { it.first }
            .filter { it.first != ctx.packageName }
            .map { (pkg, label) -> AppChoice(label, pkg, pkg in wanted) }
            .sortedWith(compareBy<AppChoice>({ !it.recommended }, { it.label.lowercase() }))
    }

    /** Launches [game] with [pkg]. Returns a message for the user, or null if all went fine. */
    fun launch(ctx: Context, game: Game, pkg: String): String? {
        val core = game.system.retroArchCore
        if (pkg in retroArchPackages && core != null) return launchRetroArch(ctx, game, pkg, core)

        // 1) Ask the emulator to open the file directly ("open with").
        val uri = try {
            FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", game.file)
        } catch (e: IllegalArgumentException) {
            null
        }
        if (uri != null) {
            val view = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/octet-stream")
                .setPackage(pkg)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                ctx.startActivity(view)
                return null
            } catch (e: ActivityNotFoundException) {
                // Emulator doesn't accept files from other apps; fall through.
            } catch (e: SecurityException) {
                // Same.
            }
        }

        // 2) Just open the emulator and tell the user what to do.
        val open = ctx.packageManager.getLaunchIntentForPackage(pkg)
            ?: return "That app can't be opened. Long-press the game to choose another emulator."
        ctx.startActivity(open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return if (game.system == GameSystem.PC) PC_HINT
        else "This emulator opened on its own. Load \"${game.file.name}\" from inside it."
    }

    private fun launchRetroArch(ctx: Context, game: Game, pkg: String, core: String): String? {
        val corePath = "/data/data/$pkg/cores/${core}_libretro_android.so"
        val config = File(Environment.getExternalStorageDirectory(), "Android/data/$pkg/files/retroarch.cfg").path
        val intent = Intent(Intent.ACTION_MAIN)
            .setComponent(ComponentName(pkg, RETROARCH_ACTIVITY))
            .putExtra("ROM", game.file.absolutePath)
            .putExtra("LIBRETRO", corePath)
            .putExtra("CONFIGFILE", config)
            .putExtra("QUITFOCUS", "")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        return try {
            ctx.startActivity(intent)
            null
        } catch (e: Exception) {
            "Couldn't start RetroArch (${e.javaClass.simpleName}). Open RetroArch once and download the \"$core\" core."
        }
    }
}
