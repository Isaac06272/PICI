package com.gameshelf.app

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Finds a cover for every game, in this order:
 *  1. one you picked yourself (Game details > Change cover)
 *  2. an image next to the game: "Game.png/.jpg", a covers/ or boxart/ folder, or cover.jpg /
 *     folder.jpg in a PC game's folder
 *  3. libretro box art (from GitHub), matched by name even when your file isn't named exactly like the
 *     No-Intro set ("Zelda Minish Cap.gba" finds "Legend of Zelda, The - The Minish Cap (USA)")
 */
object Covers {
    /** Game id -> what Coil should load (a File or a URL). Absent = not resolved yet / none. */
    private val models = mutableStateMapOf<String, Any>()
    private val attempted = ConcurrentHashMap.newKeySet<String>()
    private val indexLocks = ConcurrentHashMap<String, Mutex>()
    private val indexes = ConcurrentHashMap<String, BoxArtMatcher.Index>()

    private const val TAG = "EnjiCovers"
    private const val RAW = "https://raw.githubusercontent.com/libretro-thumbnails"
    private const val INDEX_MAX_AGE = 30L * 24 * 60 * 60 * 1000

    fun model(game: Game): Any? = models[game.id]

    /** Works out the cover for [game] once (cheap if already done). */
    suspend fun resolve(ctx: Context, game: Game) {
        if (!attempted.add(game.id)) return
        val found = withContext(Dispatchers.IO) {
            custom(ctx, game)?.takeIf { it.exists() }
                ?: local(game)
                ?: runCatching { remote(ctx, game) }.onFailure { Log.w(TAG, "${game.name}: ${it}") }.getOrNull()
        }
        Log.i(TAG, "${game.name} -> ${found ?: "no cover"}")
        withContext(Dispatchers.Main) { if (found != null) models[game.id] = found else models.remove(game.id) }
    }

    /** Uses the picked image as [game]'s cover. */
    suspend fun setCustom(ctx: Context, game: Game, uri: Uri): Boolean {
        val dest = customFile(ctx, game)
        val ok = withContext(Dispatchers.IO) {
            runCatching {
                dest.parentFile?.mkdirs()
                ctx.contentResolver.openInputStream(uri)!!.use { input -> dest.outputStream().use { input.copyTo(it) } }
                true
            }.getOrDefault(false)
        }
        if (ok) {
            // A new File object so Coil doesn't reuse the old picture.
            withContext(Dispatchers.Main) { models[game.id] = File(dest.path + "") }
            attempted.add(game.id)
        }
        return ok
    }

    suspend fun clearCustom(ctx: Context, game: Game) {
        withContext(Dispatchers.IO) { customFile(ctx, game).delete() }
        attempted.remove(game.id)
        withContext(Dispatchers.Main) { models.remove(game.id) }
        resolve(ctx, game)
    }

    fun hasCustom(ctx: Context, game: Game) = customFile(ctx, game).exists()

    private fun customFile(ctx: Context, game: Game): File {
        val hash = MessageDigest.getInstance("SHA-1").digest(game.id.toByteArray()).joinToString("") { "%02x".format(it) }
        return File(ctx.filesDir, "covers/$hash.img")
    }

    private fun custom(ctx: Context, game: Game): File? = customFile(ctx, game)

    // ---------- Images next to the game ----------

    private val imageExts = listOf("png", "jpg", "jpeg", "webp")
    private val folderCoverNames = listOf("cover", "folder", "boxart", "box", "poster", "front")

    private fun local(game: Game): File? {
        val f = game.file
        val dir = f.parentFile ?: return null
        val base = f.nameWithoutExtension
        fun firstImage(folder: File, name: String): File? =
            imageExts.asSequence().map { File(folder, "$name.$it") }.firstOrNull { it.isFile }
        firstImage(dir, base)?.let { return it }
        for (sub in listOf("covers", "boxart", "media/covers", "media/box2dfront", "Named_Boxarts")) {
            firstImage(File(dir, sub), base)?.let { return it }
            dir.parentFile?.let { p -> firstImage(File(p, sub), base)?.let { return it } }
        }
        // PC and DOS games live in their own folder.
        if (game.system in setOf(GameSystem.PC, GameSystem.DOS, GameSystem.SCUMMVM, GameSystem.QUAKE, GameSystem.CAVESTORY)) {
            for (n in folderCoverNames) firstImage(dir, n)?.let { return it }
        }
        return null
    }

    // ---------- libretro box art ----------

    private suspend fun remote(ctx: Context, game: Game): Any? {
        if (game.system == GameSystem.PC) return steam(game.name)
        if (game.system == GameSystem.ANDROID) return runCatching { steam(game.name) }.getOrNull() ?: AndroidGames.icon(ctx, game)
        val folder = game.system.thumbnails ?: return null
        if (game.file.extension.equals("desktop", true)) return null
        val index = index(ctx, folder)
        val queries = listOf(game.file.nameWithoutExtension, game.name)
        val match = if (index != null) {
            BoxArtMatcher.best(queries, index)
        } else {
            // No list available (offline?): guess the exact name, like before.
            game.file.nameWithoutExtension.replace(Regex("[&*/:`<>?\\\\|\"]"), "_")
        } ?: return null
        return imageUrl(folder, match)
    }

    /**
     * The libretro-thumbnails image on GitHub. (thumbnails.libretro.com stopped serving these
     * paths, so images and the name list both come from the GitHub copy of the collection.)
     */
    fun imageUrl(folder: String, name: String): String =
        "$RAW/${folder.replace(' ', '_')}/master/Named_Boxarts/${enc(name)}.png"

    // ---------- Steam artwork for Windows games ----------

    private const val STEAM_CDN = "https://cdn.cloudflare.steamstatic.com/steam/apps"

    /**
     * Looks the game up in the Steam store by name (no account or key needed) and returns its
     * tall library art, or the wide store header for games that have no tall art.
     */
    private fun steam(name: String): String? {
        val term = name.replace(Regex("(?i)\\b(goty|game of the year|edition|definitive|remastered)\\b"), " ").trim()
        if (term.length < 2) return null
        val json = JSONObject(get("https://store.steampowered.com/api/storesearch/?term=${enc(term)}&l=english&cc=US"))
        val items = json.optJSONArray("items") ?: return null
        val apps = (0 until items.length()).map { items.getJSONObject(it) }
            .filter { it.optString("type", "app") == "app" }
            .associate { it.getString("name") to it.getInt("id") }
        if (apps.isEmpty()) return null
        val match = BoxArtMatcher.best(listOf(name, term), BoxArtMatcher.Index(apps.keys.toList())) ?: return null
        val id = apps[match] ?: return null
        val tall = "$STEAM_CDN/$id/library_600x900.jpg"
        return if (exists(tall)) tall else "$STEAM_CDN/$id/header.jpg"
    }

    private fun exists(url: String): Boolean = runCatching {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = "HEAD"
        c.connectTimeout = 10000
        c.readTimeout = 10000
        c.instanceFollowRedirects = true
        try { c.responseCode == 200 } finally { c.disconnect() }
    }.getOrDefault(false)

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    /** All box-art names for a system, downloaded once and kept for a month. */
    private suspend fun index(ctx: Context, folder: String): BoxArtMatcher.Index? {
        indexes[folder]?.let { return it }
        return indexLocks.getOrPut(folder) { Mutex() }.withLock {
            indexes[folder]?.let { return@withLock it }
            val cache = File(ctx.filesDir, "boxart-index/${folder.replace(Regex("[^A-Za-z0-9]+"), "_")}.txt")
            val fresh = cache.isFile && System.currentTimeMillis() - cache.lastModified() < INDEX_MAX_AGE
            val names = if (fresh) cache.readLines() else {
                val downloaded = runCatching { fromGitHub(folder) }
                    .onFailure { Log.w(TAG, "GitHub list for $folder: $it") }.getOrNull()?.takeIf { it.isNotEmpty() }
                Log.i(TAG, "$folder: ${downloaded?.size ?: 0} names downloaded")
                if (downloaded != null) {
                    cache.parentFile?.mkdirs()
                    cache.writeText(downloaded.joinToString("\n"))
                    downloaded
                } else if (cache.isFile) cache.readLines() // old list beats no list
                else null
            } ?: return@withLock null
            BoxArtMatcher.Index(names.filter { it.isNotBlank() }).also { indexes[folder] = it }
        }
    }

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 30000
        c.setRequestProperty("User-Agent", "Enji")
        try {
            if (c.responseCode != 200) throw IllegalStateException("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().readText()
        } finally {
            c.disconnect()
        }
    }

    /** All box-art names for [folder], from the libretro-thumbnails repository on GitHub. */
    private fun fromGitHub(folder: String): List<String> {
        val repo = folder.replace(' ', '_')
        val root = JSONObject(get("https://api.github.com/repos/libretro-thumbnails/$repo/git/trees/master"))
        val tree = root.getJSONArray("tree")
        var sha: String? = null
        for (i in 0 until tree.length()) {
            val e = tree.getJSONObject(i)
            if (e.getString("path") == "Named_Boxarts") sha = e.getString("sha")
        }
        val files = JSONObject(get("https://api.github.com/repos/libretro-thumbnails/$repo/git/trees/${sha ?: return emptyList()}"))
            .getJSONArray("tree")
        return (0 until files.length())
            .map { files.getJSONObject(it).getString("path") }
            .filter { it.endsWith(".png") }
            .map { it.removeSuffix(".png") }
    }
}

/** Matches a game's name to the closest box-art name. Pure logic, unit-tested. */
object BoxArtMatcher {

    private val stopWords = setOf("the", "a", "an", "of", "and", "version", "edition", "game")
    private val badTags = Regex("(?i)\\((?:[^)]*\\b(?:demo|beta|proto|prototype|kiosk|sample|alternate|alt|hack|pirate|unl)\\b[^)]*)\\)")

    class Entry(val name: String, val tokens: Set<String>, val joined: String, val rank: Int)

    class Index(names: List<String>) {
        val exact: Set<String> = names.toHashSet()
        val entries: List<Entry> = names.map { n ->
            val t = tokens(n)
            Entry(n, t.toSet(), t.joinToString(""), rank(n))
        }
    }

    /** Lower numbers are better versions to show: USA, then Europe/World, then others; no demos. */
    private fun rank(name: String): Int {
        var r = when {
            name.contains("(USA", true) -> 0
            name.contains("World", true) -> 1
            name.contains("Europe", true) -> 2
            name.contains("Japan", true) -> 4
            else -> 3
        }
        if (badTags.containsMatchIn(name)) r += 10
        return r
    }

    /** "Legend of Zelda, The - The Minish Cap (USA)" -> [legend, zelda, minish, cap] */
    fun tokens(name: String): List<String> =
        name.replace(Regex("[\\(\\[][^\\)\\]]*[\\)\\]]"), " ")
            .lowercase()
            .replace("&", " and ")
            .replace(Regex("'s\\b"), "s")
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()
            .split(' ')
            .filter { it.isNotEmpty() && it !in stopWords }

    /** Best box-art name for any of [queries], or null if nothing is close enough. */
    fun best(queries: List<String>, index: Index): String? {
        // 1) Exactly the file name (already No-Intro).
        for (q in queries) {
            val safe = q.replace(Regex("[&*/:`<>?\\\\|\"]"), "_")
            if (safe in index.exact) return safe
        }
        var bestEntry: Entry? = null
        var bestScore = 0.0
        for (q in queries) {
            val qt = tokens(q)
            if (qt.isEmpty()) continue
            val qs = qt.toSet()
            val qj = qt.joinToString("")
            for (e in index.entries) {
                val score = when {
                    e.joined == qj -> 1.0
                    // A one-word name ("Mario") is too vague to guess from: exact matches only.
                    qs.size == 1 -> continue
                    else -> {
                        val inter = qs.count { it in e.tokens }
                        if (inter == 0) continue
                        val jaccard = inter.toDouble() / (qs.size + e.tokens.size - inter)
                        if (inter == qs.size) 0.5 + 0.45 * jaccard else 0.8 * jaccard
                    }
                }
                val better = score > bestScore + 1e-9 ||
                    (score > bestScore - 1e-9 && bestEntry != null && (e.rank < bestEntry.rank ||
                        (e.rank == bestEntry.rank && e.name.length < bestEntry.name.length)))
                if (better) {
                    bestScore = score
                    bestEntry = e
                }
            }
        }
        return if (bestScore >= 0.62) bestEntry?.name else null
    }
}
