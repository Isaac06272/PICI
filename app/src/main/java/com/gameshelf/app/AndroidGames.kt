package com.gameshelf.app

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import java.io.File

/**
 * Games installed on the phone as Android apps: official Android versions of PC games
 * (Stardew Valley, Terraria, GTA...) and fan-made engine ports that play your PC game files
 * (Half-Life, Morrowind, Diablo...). They're listed on the shelf and open with one tap.
 */
object AndroidGames {

    /** Games are identified by a made-up path, so they fit the same model as game files. */
    private const val ROOT = "/android-app"

    /**
     * Engine ports that play PC games from your own game files. Many don't mark themselves as
     * games, so they're listed by name. (Package -> what it plays.)
     */
    val ports: Map<String, String> = mapOf(
        "su.xash.engine" to "Half-Life engine (Xash3D)",
        "com.libopenmw.openmw" to "Morrowind engine (OpenMW)",
        "org.diasurgical.devilutionx" to "Diablo engine (DevilutionX)",
        "io.openrct2" to "RollerCoaster Tycoon engine (OpenRCT2)",
        "com.alexbatalov.fallout1ce" to "Fallout engine (Fallout CE)",
        "com.alexbatalov.fallout2ce" to "Fallout 2 engine (Fallout 2 CE)",
        "org.openttd.sdl" to "Transport Tycoon engine (OpenTTD)",
        "com.opentouchgaming.deltatouch" to "Doom engines (Delta Touch)",
        "com.opentouchgaming.quadtouch" to "Quake engines (QuadTouch)",
        "org.scummvm.scummvm" to "ScummVM",
    )

    /** Emulators and launchers mark themselves as games too; they aren't games for the shelf. */
    private val notGames = Regex(
        "(?i)(emulator|\\bemu|emu\\b|_emu|retroarch|lemuroid|winlator|ppsspp|dolphinemu|citra|duckstation|" +
            "nethersx2|aethersx2|yuzu|citron|sudachi|melonds|drastic|mupen64|flycast|redream|vita3k|skyline|mobox|gamehub|launcher)"
    )

    fun packageOf(game: Game): String? =
        game.file.path.takeIf { game.system == GameSystem.ANDROID && it.startsWith("$ROOT/") }?.removePrefix("$ROOT/")

    /** Installed Android games, as shelf entries. */
    fun list(ctx: Context): List<Game> {
        val pm = ctx.packageManager
        val emulators = GameSystem.entries.flatMap { it.externalApps }.toSet()
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        @Suppress("DEPRECATION")
        return pm.queryIntentActivities(launcher, 0)
            .map { it.activityInfo.applicationInfo }
            .distinctBy { it.packageName }
            .filter { app ->
                val pkg = app.packageName
                pkg != ctx.packageName && pkg !in emulators &&
                    (pkg in ports || (isGame(app) && !notGames.containsMatchIn(pkg)))
            }
            .map { app ->
                Game(
                    File("$ROOT/${app.packageName}"),
                    pm.getApplicationLabel(app).toString(),
                    GameSystem.ANDROID,
                    ports[app.packageName] ?: "Android game",
                )
            }
    }

    @Suppress("DEPRECATION")
    private fun isGame(app: ApplicationInfo): Boolean =
        app.category == ApplicationInfo.CATEGORY_GAME || app.flags and ApplicationInfo.FLAG_IS_GAME != 0

    /** Opens the game's app. Returns a message if it couldn't. */
    fun launch(ctx: Context, game: Game): String? {
        val pkg = packageOf(game) ?: return "This game isn't installed any more."
        val intent = ctx.packageManager.getLaunchIntentForPackage(pkg)
            ?: return "${game.name} isn't installed any more. Rescan to update your shelf."
        ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return null
    }

    /** The app's own icon, used as its cover when no artwork is found. */
    fun icon(ctx: Context, game: Game): Any? = packageOf(game)?.let { pkg ->
        runCatching { ctx.packageManager.getApplicationIcon(pkg) }.getOrNull()
    }
}
