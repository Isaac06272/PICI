package com.gameshelf.app

import android.app.ActivityOptions
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.FileProvider

data class AppChoice(val label: String, val pkg: String, val recommended: Boolean)

/** Starts a game, either in the built-in player or in an external emulator app. */
object Launcher {

    const val BUILT_IN = "builtin"

    const val PC_HINT =
        "Winlator is open. This version can't start games from other apps, so start it from Winlator. " +
            "For one-tap launching, install Winlator Cmod."

    fun isInstalled(ctx: Context, pkg: String): Boolean = try {
        ctx.packageManager.getPackageInfo(pkg, 0)
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    /** The emulator that will run games of [system]: saved choice, built-in, or first installed app. */
    fun resolve(ctx: Context, prefs: Prefs, system: GameSystem): String? {
        val saved = prefs.appFor(system)
        if (saved == BUILT_IN && system.builtIn) return BUILT_IN
        if (saved != null && saved != BUILT_IN && isInstalled(ctx, saved)) return saved
        if (system.builtIn) return BUILT_IN
        return system.externalApps.firstOrNull { isInstalled(ctx, it) }
    }

    fun label(ctx: Context, pkg: String?): String = when (pkg) {
        null -> "Not set"
        BUILT_IN -> "Built-in"
        else -> try {
            val pm = ctx.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        } catch (e: Exception) {
            pkg
        }
    }

    /** Built-in (if available), then every launchable app with suitable emulators first. */
    fun appChoices(ctx: Context, system: GameSystem): List<AppChoice> {
        val pm = ctx.packageManager
        val wanted = system.externalApps.toSet()
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        @Suppress("DEPRECATION")
        val apps = pm.queryIntentActivities(launcherIntent, 0)
            .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
            .distinctBy { it.first }
            .filter { it.first != ctx.packageName }
            .map { (pkg, label) -> AppChoice(label, pkg, pkg in wanted) }
            .sortedWith(compareBy<AppChoice>({ !it.recommended }, { it.label.lowercase() }))
        val builtIn = if (system.builtIn) listOf(AppChoice("Built-in player", BUILT_IN, true)) else emptyList()
        return builtIn + apps
    }

    /** Launches [game] with [pkg]. Returns a message for the user, or null if all went fine. */
    fun launch(ctx: Context, game: Game, pkg: String): String? {
        if (pkg == BUILT_IN) {
            ctx.startActivity(
                Intent(ctx, GameActivity::class.java)
                    .putExtra(GameActivity.EXTRA_PATH, game.file.absolutePath)
                    .putExtra(GameActivity.EXTRA_SYSTEM, game.system.name)
                    .putExtra(GameActivity.EXTRA_NAME, game.name),
                ActivityOptions.makeCustomAnimation(ctx, R.anim.game_enter, R.anim.library_exit).toBundle(),
            )
            return null
        }

        // Windows games: start them right inside Winlator when it supports that.
        if (game.system == GameSystem.PC && Winlator.canLaunchDirectly(ctx, pkg)) {
            when (val r = Winlator.launch(ctx, pkg, game, Prefs(ctx).winlatorContainer)) {
                Winlator.Result.Started -> return null
                is Winlator.Result.Fallback -> {
                    ctx.packageManager.getLaunchIntentForPackage(pkg)?.let {
                        ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                    return r.message
                }
            }
        }
        // A Winlator shortcut needs Winlator Cmod; other apps can't open it.
        if (game.file.extension.equals("desktop", true)) {
            return "This is a Winlator shortcut. Choose Winlator Cmod as the PC emulator (long-press the game) to start it."
        }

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
        else "The emulator opened on its own. Load \"${game.file.name}\" from inside it."
    }
}
