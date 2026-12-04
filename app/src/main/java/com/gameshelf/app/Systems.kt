package com.gameshelf.app

/**
 * Every system the app knows about.
 *
 * - extensions: file types that belong to this system
 * - retroArchCore: libretro core used when RetroArch is the emulator (null = RetroArch not used)
 * - knownApps: standalone emulator packages, tried in order when RetroArch isn't used/installed
 * - suggestion: what to tell the user to install when nothing suitable is found
 *
 * To add a system, add a line here. If you use an emulator that isn't listed,
 * long-press any game of that system in the app and pick it from the list.
 */
enum class GameSystem(
    val label: String,
    val short: String,
    val extensions: Set<String>,
    val retroArchCore: String?,
    val knownApps: List<String>,
    val suggestion: String,
) {
    GBA("Game Boy Advance", "GBA", setOf("gba"), "mgba", emptyList(), "RetroArch"),
    GB("Game Boy / Color", "GB", setOf("gb", "gbc"), "gambatte", emptyList(), "RetroArch"),
    NES("NES", "NES", setOf("nes"), "fceumm", emptyList(), "RetroArch"),
    SNES("SNES", "SNES", setOf("sfc", "smc"), "snes9x", emptyList(), "RetroArch"),
    N64("Nintendo 64", "N64", setOf("n64", "z64", "v64"), "mupen64plus_next_gles3", emptyList(), "RetroArch"),
    NDS("Nintendo DS", "DS", setOf("nds"), "melonds", listOf("me.magnum.melonds"), "RetroArch or melonDS"),
    GENESIS("Mega Drive / Genesis", "MD", setOf("md", "gen", "smd"), "genesis_plus_gx", emptyList(), "RetroArch"),
    PS1(
        "PlayStation", "PS1", setOf("cue", "chd", "pbp", "m3u"), "pcsx_rearmed",
        listOf("com.github.stenzek.duckstation"), "RetroArch or DuckStation",
    ),
    PSP("PSP", "PSP", setOf("cso"), null, listOf("org.ppsspp.ppssppgold", "org.ppsspp.ppsspp"), "PPSSPP"),
    DISC(
        "Disc image (ISO)", "ISO", setOf("iso"), null,
        listOf("org.ppsspp.ppssppgold", "org.ppsspp.ppsspp", "com.github.stenzek.duckstation", "org.dolphinemu.dolphinemu"),
        "the emulator for that console (PPSSPP, DuckStation, Dolphin…)",
    ),
    GAMECUBE("GameCube / Wii", "GC", setOf("rvz", "gcm", "wbfs", "wia"), null, listOf("org.dolphinemu.dolphinemu"), "Dolphin"),
    SWITCH(
        "Nintendo Switch", "NSW", setOf("nsp", "xci"), null,
        // Package names of community Switch emulators change often; pick yours with a long-press if it isn't found.
        listOf("dev.eden.eden_emulator", "org.citron.citron_emu", "org.sudachi.sudachi_emu", "org.yuzu.yuzu_emu"),
        "a Switch emulator",
    ),
    PC("PC (Windows)", "PC", setOf("exe"), null, listOf("com.winlator", "com.winlator.cmod"), "Winlator"),
    ;

    companion object {
        private val byExtension: Map<String, GameSystem> =
            entries.flatMap { s -> s.extensions.map { it to s } }.toMap()

        fun forExtension(ext: String): GameSystem? = byExtension[ext.lowercase()]

        /** Folder names that tell us what's inside a .zip / .7z. */
        val folderHints: Map<String, GameSystem> = mapOf(
            "gba" to GBA, "gb" to GB, "gbc" to GB, "gameboy" to GB,
            "nes" to NES, "famicom" to NES,
            "snes" to SNES, "sfc" to SNES, "supernintendo" to SNES,
            "n64" to N64, "nds" to NDS, "ds" to NDS,
            "genesis" to GENESIS, "megadrive" to GENESIS, "md" to GENESIS,
            "psx" to PS1, "ps1" to PS1, "playstation" to PS1,
        )
    }
}
