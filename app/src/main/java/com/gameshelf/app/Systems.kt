package com.gameshelf.app

/** Which on-screen controller a system gets. */
enum class PadLayout { TWO_BUTTONS, GBA, FOUR_BUTTONS, NDS, ARCADE, FULL }

/**
 * Every system Enji knows about.
 *
 * - core: libretro core that runs the system inside the app (null = needs an external emulator app)
 * - variables: default core options
 * - externalApps: standalone emulator packages that can be used instead (long-press a game to switch)
 * - thumbnails: libretro thumbnail folder used for box art (null = no box art)
 * - fromBuildbot: the core comes from libretro's own build server, not the LemuroidCores set
 */
enum class GameSystem(
    val label: String,
    val short: String,
    val color: Long,
    val extensions: Set<String>,
    val core: String?,
    val pad: PadLayout = PadLayout.FOUR_BUTTONS,
    val variables: Map<String, String> = emptyMap(),
    val externalApps: List<String> = emptyList(),
    val thumbnails: String? = null,
    val supportsStates: Boolean = true,
    val fromBuildbot: Boolean = false,
) {
    NES(
        "NES", "NES", 0xFFD64545, setOf("nes"), "fceumm", PadLayout.TWO_BUTTONS,
        thumbnails = "Nintendo - Nintendo Entertainment System",
    ),
    SNES(
        "Super Nintendo", "SNES", 0xFF7B61C9, setOf("sfc", "smc"), "snes9x",
        thumbnails = "Nintendo - Super Nintendo Entertainment System",
    ),
    GB(
        "Game Boy", "GB", 0xFF8BAC3E, setOf("gb"), "gambatte", PadLayout.TWO_BUTTONS,
        variables = mapOf("gambatte_gb_colorization" to "internal", "gambatte_gb_internal_palette" to "GB - Pocket"),
        thumbnails = "Nintendo - Game Boy",
    ),
    GBC(
        "Game Boy Color", "GBC", 0xFF3FA796, setOf("gbc"), "gambatte", PadLayout.TWO_BUTTONS,
        variables = mapOf("gambatte_gbc_color_correction" to "disabled"),
        thumbnails = "Nintendo - Game Boy Color",
    ),
    GBA(
        "Game Boy Advance", "GBA", 0xFF5A5FD6, setOf("gba"), "mgba", PadLayout.GBA,
        thumbnails = "Nintendo - Game Boy Advance",
    ),
    N64(
        "Nintendo 64", "N64", 0xFF2E9E57, setOf("n64", "z64", "v64"), "mupen64plus_next_gles3", PadLayout.FULL,
        variables = mapOf("mupen64plus-43screensize" to "320x240", "mupen64plus-FrameDuping" to "True"),
        thumbnails = "Nintendo - Nintendo 64",
    ),
    NDS(
        "Nintendo DS", "DS", 0xFF4A90D9, setOf("nds"), "melonds", PadLayout.NDS,
        variables = mapOf(
            "melonds_number_of_screen_layouts" to "1",
            "melonds_touch_mode" to "Touch",
            "melonds_threaded_renderer" to "enabled",
        ),
        externalApps = listOf("me.magnum.melonds"),
        thumbnails = "Nintendo - Nintendo DS",
    ),
    N3DS(
        "Nintendo 3DS", "3DS", 0xFFD94A6A, setOf("3ds", "cci", "cxi"), "citra", PadLayout.FULL,
        variables = mapOf(
            "citra_use_acc_mul" to "disabled",
            "citra_touch_touchscreen" to "enabled",
            "citra_mouse_touchscreen" to "disabled",
            "citra_render_touchscreen" to "disabled",
            "citra_use_hw_shader_cache" to "disabled",
        ),
        thumbnails = "Nintendo - Nintendo 3DS",
    ),
    GENESIS(
        "Mega Drive / Genesis", "MD", 0xFF3D63B0, setOf("md", "gen", "smd"), "genesis_plus_gx",
        thumbnails = "Sega - Mega Drive - Genesis",
    ),
    SMS(
        "Master System", "SMS", 0xFFC2453A, setOf("sms"), "genesis_plus_gx", PadLayout.TWO_BUTTONS,
        thumbnails = "Sega - Master System - Mark III",
    ),
    GG(
        "Game Gear", "GG", 0xFF2F8FB3, setOf("gg"), "genesis_plus_gx", PadLayout.TWO_BUTTONS,
        thumbnails = "Sega - Game Gear",
    ),
    PS1(
        "PlayStation", "PS1", 0xFF8A93A3, setOf("cue", "chd", "pbp", "m3u"), "pcsx_rearmed", PadLayout.FULL,
        variables = mapOf("pcsx_rearmed_drc" to "disabled"),
        externalApps = listOf("com.github.stenzek.duckstation"),
        thumbnails = "Sony - PlayStation",
    ),
    PSP(
        "PlayStation Portable", "PSP", 0xFF4E5D8A, setOf("iso", "cso"), "ppsspp", PadLayout.FULL,
        variables = mapOf("ppsspp_frame_duplication" to "enabled"),
        externalApps = listOf("org.ppsspp.ppssppgold", "org.ppsspp.ppsspp"),
        thumbnails = "Sony - PlayStation Portable",
    ),
    PCE(
        "PC Engine", "PCE", 0xFFE07B39, setOf("pce"), "mednafen_pce_fast", PadLayout.TWO_BUTTONS,
        thumbnails = "NEC - PC Engine - TurboGrafx 16",
    ),
    NGP(
        "Neo Geo Pocket", "NGP", 0xFF5C6BC0, setOf("ngp", "ngc"), "mednafen_ngp", PadLayout.TWO_BUTTONS,
        thumbnails = "SNK - Neo Geo Pocket Color",
    ),
    WS(
        "WonderSwan", "WS", 0xFF9C6ADE, setOf("ws", "wsc"), "mednafen_wswan", PadLayout.TWO_BUTTONS,
        variables = mapOf("wswan_rotate_display" to "landscape"),
        thumbnails = "Bandai - WonderSwan Color",
    ),
    LYNX(
        "Atari Lynx", "LNX", 0xFFB08D57, setOf("lnx"), "handy", PadLayout.TWO_BUTTONS,
        variables = mapOf("handy_rot" to "None", "handy_refresh_rate" to "60"),
        thumbnails = "Atari - Lynx",
    ),
    ATARI2600(
        "Atari 2600", "2600", 0xFFA0522D, setOf("a26"), "stella", PadLayout.TWO_BUTTONS,
        thumbnails = "Atari - 2600",
    ),
    ATARI7800(
        "Atari 7800", "7800", 0xFF8B5A2B, setOf("a78"), "prosystem", PadLayout.TWO_BUTTONS,
        thumbnails = "Atari - 7800",
    ),
    ARCADE("Arcade", "ARC", 0xFFE0A030, emptySet(), "fbneo", PadLayout.ARCADE),
    // DOS programs (.exe/.com) are told apart from Windows ones by GameScanner and run in DOSBox Pure.
    DOS(
        "DOS (PC classics)", "DOS", 0xFF3F8F6A, setOf("dosz", "com"), "dosbox_pure", PadLayout.FULL,
        supportsStates = false, thumbnails = "DOS",
    ),
    // Classic PC games through their own engines. GameScanner finds these by folder and file name.
    SCUMMVM(
        "ScummVM (adventures)", "SCUMM", 0xFF8E5BD6, setOf("scummvm"), "scummvm", PadLayout.FOUR_BUTTONS,
        thumbnails = "ScummVM", supportsStates = false, fromBuildbot = true,
    ),
    DOOM(
        "Doom", "DOOM", 0xFFC0392B, setOf("wad"), "prboom", PadLayout.FULL,
        thumbnails = "DOOM", fromBuildbot = true,
    ),
    QUAKE(
        "Quake", "QUAKE", 0xFF8D6E4A, emptySet(), "tyrquake", PadLayout.FULL,
        thumbnails = "Quake", fromBuildbot = true,
    ),
    CAVESTORY(
        "Cave Story", "CAVE", 0xFFD9822B, emptySet(), "nxengine", PadLayout.FOUR_BUTTONS,
        thumbnails = "Cave Story", fromBuildbot = true,
    ),

    // Games installed as Android apps (see AndroidGames). Each opens its own app.
    ANDROID("Android games", "APP", 0xFF2FA66B, emptySet(), null, thumbnails = null),

    // These need a separate emulator app: they're too big to run inside Enji.
    GAMECUBE(
        "GameCube / Wii", "GC", 0xFF6A5ACD, setOf("rvz", "gcm", "wbfs", "wia"), null,
        externalApps = listOf("org.dolphinemu.dolphinemu"),
        thumbnails = "Nintendo - GameCube",
    ),
    SWITCH(
        "Nintendo Switch", "NSW", 0xFFE4002B, setOf("nsp", "xci"), null,
        externalApps = listOf("dev.eden.eden_emulator", "org.citron.citron_emu", "org.sudachi.sudachi_emu", "org.yuzu.yuzu_emu"),
    ),
    PC(
        "PC (Windows)", "PC", 0xFF1E88E5, setOf("exe"), null,
        externalApps = listOf("com.winlator.cmod", "com.winlator"), // Cmod first: it can start games directly
    ),
    ;

    val builtIn: Boolean get() = core != null

    /** What to suggest installing when no external app is found. */
    val suggestion: String
        get() = when (this) {
            GAMECUBE -> "Dolphin"
            SWITCH -> "a Switch emulator"
            PC -> "Winlator Cmod"
            else -> "an emulator for this system"
        }

    companion object {
        private val byExtension: Map<String, GameSystem> =
            entries.flatMap { s -> s.extensions.map { it to s } }.toMap()

        fun forExtension(ext: String): GameSystem? = byExtension[ext.lowercase()]

        /** Folder names that tell us what's inside a .zip. */
        val folderHints: Map<String, GameSystem> = mapOf(
            "nes" to NES, "famicom" to NES,
            "snes" to SNES, "sfc" to SNES, "supernintendo" to SNES,
            "gb" to GB, "gameboy" to GB, "gbc" to GBC,
            "gba" to GBA, "n64" to N64, "nds" to NDS, "ds" to NDS,
            "genesis" to GENESIS, "megadrive" to GENESIS, "md" to GENESIS,
            "sms" to SMS, "mastersystem" to SMS, "gg" to GG, "gamegear" to GG,
            "pce" to PCE, "pcengine" to PCE, "tg16" to PCE,
            "ngp" to NGP, "ws" to WS, "wonderswan" to WS, "lynx" to LYNX,
            "atari2600" to ATARI2600, "2600" to ATARI2600, "atari7800" to ATARI7800, "7800" to ATARI7800,
            "arcade" to ARCADE, "fbneo" to ARCADE, "mame" to ARCADE, "neogeo" to ARCADE,
            "dos" to DOS,
            "doom" to DOOM,
        )
    }
}
