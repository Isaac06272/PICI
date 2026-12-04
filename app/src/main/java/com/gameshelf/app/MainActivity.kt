package com.gameshelf.app

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.format.DateUtils
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : ComponentActivity() {

    companion object {
        const val EXTRA_FOLDER = "folder"   // used for automated screenshots
        const val EXTRA_DEMO = "demo"       // "game", "picker", "settings" or "console"
        const val EXTRA_PLAY = "play"       // path of a game to start straight away
    }

    private var hasAccess by mutableStateOf(false)
    private var showIntro by mutableStateOf(false)

    private val legacyPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { hasAccess = StorageAccess.has(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        val prefs = Prefs(this)
        intent.getStringExtra(EXTRA_FOLDER)?.let { prefs.folder = it }
        Sfx.init(this)
        Sfx.enabled = prefs.sounds
        Look.animatedBackground = prefs.animatedBackground && !Look.reduceMotion(this)
        val demo = intent.getStringExtra(EXTRA_DEMO)
        showIntro = savedInstanceState == null && prefs.intro && !Look.reduceMotion(this) && demo == null && intent.getStringExtra(EXTRA_PLAY) == null
        intent.getStringExtra(EXTRA_PLAY)?.let { path ->
            val file = File(path)
            val system = GameScanner.systemFor(file)
            if (system?.builtIn == true) {
                Launcher.launch(this, Game(file, GameScanner.cleanName(file.nameWithoutExtension), system, ""), Launcher.BUILT_IN)
            }
        }
        setContent {
            AppTheme {
                Surface(color = Brand.Background, modifier = Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize()) {
                        LibraryScreen(hasAccess = hasAccess, onRequestAccess = ::requestAccess, demo = demo)
                        if (showIntro) IntroScreen { showIntro = false }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        hasAccess = StorageAccess.has(this)
    }

    // Controllers: A = OK, B = Back, other buttons go to the library (see Gamepad).
    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        Gamepad.dispatch(event, { super.dispatchKeyEvent(it) }, { onBackPressedDispatcher.onBackPressed() })

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        InputMode.controller = false
        return super.dispatchTouchEvent(ev)
    }

    private fun requestAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")))
            } catch (e: Exception) {
                startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        } else {
            legacyPermission.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }
}

private sealed interface Sheet {
    data class GameDetails(val game: Game) : Sheet
    data class Picker(val system: GameSystem, val thenPlay: Game?) : Sheet
    data object SettingsSheet : Sheet
}

@Composable
fun LibraryScreen(hasAccess: Boolean, onRequestAccess: () -> Unit, demo: String?) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    var folder by remember { mutableStateOf(prefs.folder) }
    var games by remember { mutableStateOf<List<Game>>(emptyList()) }
    var scanning by remember { mutableStateOf(false) }
    var scanCount by remember { mutableIntStateOf(0) }
    var filter by remember { mutableStateOf<GameSystem?>(null) }
    var query by remember { mutableStateOf("") }
    var sheet by remember { mutableStateOf<Sheet?>(null) }
    var editPad by remember { mutableStateOf<PadLayout?>(null) }
    var version by remember { mutableIntStateOf(0) } // bumps when emulator choices / play history change
    var demoShown by remember { mutableStateOf(false) }
    val gridState = rememberLazyGridState()
    val startFocus = remember { FocusRequester() }
    var gridHasFocus by remember { mutableStateOf(false) }

    fun useFolder(f: File) {
        prefs.folder = f.path
        folder = f.path
        filter = null
    }

    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            val f = StorageAccess.treeUriToFile(uri)
            if (f != null) useFolder(f)
            else scope.launch { snackbar.showSnackbar("Pick a folder on internal storage or an SD card.") }
        }
    }

    LaunchedEffect(hasAccess, folder, scanCount) {
        val path = folder
        if (hasAccess && path != null) {
            scanning = true
            games = withContext(Dispatchers.IO) {
                val apps = if (prefs.showAndroidGames) runCatching { AndroidGames.list(ctx) }.getOrDefault(emptyList()) else emptyList()
                (GameScanner.scan(File(path)) + apps).sortedBy { it.name.lowercase() }
            }
            scanning = false
            if (demo != null && !demoShown && games.isNotEmpty()) {
                demoShown = true
                val g = games.firstOrNull { it.system == GameSystem.GBA } ?: games.first()
                sheet = when (demo) {
                    "game" -> Sheet.GameDetails(g)
                    "picker" -> Sheet.Picker(g.system, null)
                    "settings" -> Sheet.SettingsSheet
                    "console" -> { filter = g.system; null }
                    else -> null
                }
            }
        }
    }

    // Refresh "Continue playing" when coming back from a game.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) version++ }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    fun play(game: Game) {
        if (game.system == GameSystem.ANDROID) {
            sheet = null
            prefs.markPlayed(game.id)
            Sfx.play(Sfx.Sound.LAUNCH)
            AndroidGames.launch(ctx, game)?.let { msg -> scope.launch { snackbar.showSnackbar(msg) } }
            return
        }
        val pkg = Launcher.resolve(ctx, prefs, game.system)
        if (pkg == null) {
            sheet = Sheet.Picker(game.system, game)
            return
        }
        sheet = null
        if (pkg != Launcher.BUILT_IN) prefs.markPlayed(game.id)
        Sfx.play(Sfx.Sound.LAUNCH)
        Launcher.launch(ctx, game, pkg)?.let { msg -> scope.launch { snackbar.showSnackbar(msg) } }
    }

    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val layoutDir = LocalLayoutDirection.current
    val current = folder
    val systems = remember(games) { games.map { it.system }.distinct().sortedBy { it.ordinal } }
    val systemsNow by rememberUpdatedState(systems)
    val accessNow by rememberUpdatedState(hasAccess)

    // B clears a console filter or search before it leaves the app.
    BackHandler(enabled = sheet == null && (filter != null || query.isNotEmpty())) {
        Sfx.play(Sfx.Sound.BACK)
        filter = null
        query = ""
    }

    // Controller buttons the UI doesn't handle itself.
    LaunchedEffect(Unit) {
        Gamepad.unhandled.collect { key ->
            when (key) {
                in Gamepad.navKeys -> if (sheet == null && !gridHasFocus) {
                    // Nothing focused yet: start at the top.
                    gridState.scrollToItem(0)
                    delay(32)
                    runCatching { startFocus.requestFocus() }
                }
                KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1 -> if (sheet == null && systemsNow.size > 1) {
                    val order = listOf<GameSystem?>(null) + systemsNow
                    val step = if (key == KeyEvent.KEYCODE_BUTTON_R1) 1 else -1
                    filter = order[(order.indexOf(filter) + step + order.size) % order.size]
                    Sfx.play(Sfx.Sound.MOVE)
                }
                KeyEvent.KEYCODE_BUTTON_START -> if (sheet == null && accessNow && folder != null) sheet = Sheet.SettingsSheet
                KeyEvent.KEYCODE_BUTTON_SELECT -> if (sheet == null) scanCount++
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
    GlowBackground(tint = filter?.let { systemColor(it) } ?: Brand.Accent, modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = Color.Transparent,
            // Keeps content clear of side navigation bars and camera cut-outs in landscape.
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbar) },
        ) { padding ->
            when {
                !hasAccess -> Onboarding(
                    padding,
                    title = "Welcome to Enji",
                    text = "All your games in one place, with emulators built in. Enji needs access to your files to find them.",
                    primary = "Allow file access" to onRequestAccess,
                )

                current == null -> Onboarding(
                    padding,
                    title = "Where are your games?",
                    text = "Choose the folder where you keep your game files. Subfolders are included.",
                    primary = "Choose folder" to { pickFolder.launch(null) },
                    secondary = "Use Download folder" to { useFolder(StorageAccess.downloadFolder) },
                )

                else -> {
                    val shown = remember(games, filter, query) {
                        games.filter {
                            (filter == null || it.system == filter) &&
                                (query.isBlank() || it.name.contains(query.trim(), ignoreCase = true))
                        }
                    }
                    val recent = remember(games, version) {
                        games.map { it to prefs.lastPlayed(it.id) }
                            .filter { it.second > 0 }
                            .sortedByDescending { it.second }
                            .take(10)
                    }
                    // Something to suggest when nothing has been played yet. Prefer games that run in-app.
                    val pick = remember(games) { games.filter { it.system.builtIn }.randomOrNull() ?: games.randomOrNull() }
                    val home = filter == null && query.isBlank()
                    val heroShown = home && (recent.isNotEmpty() || pick != null)
                    // Where a controller starts: the hero, else "All" consoles, else the first game.
                    val startOn = when {
                        heroShown -> "hero"
                        systems.size > 1 -> "all"
                        else -> "game"
                    }

                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(if (landscape) 118.dp else 108.dp),
                        contentPadding = PaddingValues(
                            start = padding.calculateStartPadding(layoutDir) + if (landscape) 24.dp else 16.dp,
                            end = padding.calculateEndPadding(layoutDir) + if (landscape) 24.dp else 16.dp,
                            top = padding.calculateTopPadding() + 8.dp,
                            bottom = padding.calculateBottomPadding() + if (InputMode.controller) 76.dp else 28.dp,
                        ),
                        state = gridState,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .onFocusChanged { gridHasFocus = it.hasFocus },
                    ) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            // Landscape: the search box sits in the header row to save height.
                            Header(
                                count = games.size,
                                systems = systems.size,
                                scanning = scanning,
                                onRefresh = { scanCount++ },
                                onSettings = { sheet = Sheet.SettingsSheet },
                                middle = if (landscape) {
                                    { Box(Modifier.widthIn(max = 420.dp)) { SearchBox(query) { query = it } } }
                                } else null,
                            )
                        }
                        if (!landscape) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                SearchBox(query) { query = it }
                            }
                        }
                        if (heroShown) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                val (g, eyebrow, sub) = if (recent.isNotEmpty()) {
                                    val (game, time) = recent.first()
                                    Triple(game, "Continue playing", "${game.system.label} · ${playedAgo(time)}")
                                } else {
                                    Triple(
                                        pick!!, "Try something new",
                                        if (pick.system.builtIn) "${pick.system.label} · Plays right here" else pick.system.label,
                                    )
                                }
                                Box(Modifier.padding(top = 6.dp, bottom = 4.dp)) {
                                    HeroCard(
                                        g, eyebrow, sub,
                                        height = if (landscape) 172.dp else 212.dp,
                                        onPlay = { play(g) },
                                        onDetails = { sheet = Sheet.GameDetails(g) },
                                        modifier = Modifier.focusRequester(startFocus),
                                    )
                                }
                            }
                        }
                        if (systems.size > 1) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Column {
                                    SectionHeader("Consoles", "${systems.size}")
                                    // Keep the selected console in view (e.g. when switching with L1/R1).
                                    val rowState = rememberLazyListState()
                                    LaunchedEffect(filter) {
                                        val i = filter?.let { systems.indexOf(it) + 1 } ?: 0
                                        if (i >= 0) rowState.animateScrollToItem((i - 1).coerceAtLeast(0))
                                    }
                                    LazyRow(state = rowState, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        item {
                                            ConsoleTile(
                                                null, games.size, filter == null,
                                                modifier = if (startOn == "all") Modifier.focusRequester(startFocus) else Modifier,
                                            ) { filter = null }
                                        }
                                        items(systems) { s ->
                                            ConsoleTile(s, games.count { it.system == s }, filter == s) {
                                                filter = if (filter == s) null else s
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        if (home && recent.size > 1) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Column {
                                    SectionHeader("Recently played")
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        items(recent.drop(1), key = { "r" + it.first.id }) { (g, _) ->
                                            GameCard(
                                                g,
                                                onClick = { play(g) },
                                                onLongClick = { sheet = Sheet.GameDetails(g) },
                                                modifier = Modifier.width(112.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (games.isNotEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                SectionHeader(
                                    when {
                                        query.isNotBlank() -> "Results"
                                        filter != null -> filter!!.label
                                        else -> "All games"
                                    },
                                    "${shown.size}",
                                )
                            }
                        }
                        items(shown, key = { it.id }) { g ->
                            GameCard(
                                g,
                                onClick = { play(g) },
                                onLongClick = { sheet = Sheet.GameDetails(g) },
                                modifier = Modifier
                                    .animateItem()
                                    .then(if (startOn == "game" && g == shown.first()) Modifier.focusRequester(startFocus) else Modifier),
                            )
                        }
                        if (!scanning && games.isEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                EmptyLibrary(onRescan = { scanCount++ }, onChangeFolder = { pickFolder.launch(null) })
                            }
                        } else if (shown.isEmpty() && games.isNotEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Text(
                                    "No games match \"$query\".",
                                    color = Brand.TextDim,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(40.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    when (val s = sheet) {
        is Sheet.GameDetails -> GameSheet(
            game = s.game,
            emulator = remember(s, version) {
                if (s.game.system == GameSystem.ANDROID) "Its own app"
                else Launcher.label(ctx, Launcher.resolve(ctx, prefs, s.game.system))
            },
            onPlay = { play(s.game) },
            onChangeEmulator = { if (s.game.system != GameSystem.ANDROID) sheet = Sheet.Picker(s.game.system, null) },
            onDismiss = { sheet = null },
        )
        is Sheet.Picker -> EmulatorPicker(
            system = s.system,
            current = remember(s, version) { Launcher.resolve(ctx, prefs, s.system) },
            onPick = { pkg ->
                prefs.setAppFor(s.system, pkg)
                version++
                sheet = null
                s.thenPlay?.let { play(it) }
            },
            onDismiss = { sheet = null },
        )
        Sheet.SettingsSheet -> SettingsSheet(
            prefs = prefs,
            folder = folder,
            systems = systems,
            emulatorFor = { sys -> Launcher.label(ctx, Launcher.resolve(ctx, prefs, sys)) },
            version = version,
            onChangeFolder = { pickFolder.launch(null) },
            onUseDownload = { useFolder(StorageAccess.downloadFolder) },
            onPickEmulator = { sheet = Sheet.Picker(it, null) },
            onEditControls = { sheet = null; editPad = it },
            onDismiss = { sheet = null },
        )
        null -> Unit
    }

    editPad?.let { layout ->
        val preview = systems.firstOrNull { it.pad == layout && it.builtIn }
            ?: GameSystem.entries.firstOrNull { it.pad == layout && it.builtIn }
        val close = {
            Sfx.play(Sfx.Sound.BACK)
            editPad = null
            sheet = Sheet.SettingsSheet
        }
        BackHandler { close() }
        TouchControlsEditor(
            layout = layout,
            prefs = prefs,
            onChanged = {},
            onDone = close,
            backdrop = { landscape -> PreviewScreen(preview, landscape) },
        )
    }

    if (InputMode.controller && hasAccess && current != null) {
        ControllerHints(
            if (sheet == null) listOf("A" to "Play", "Y" to "Details", "L1/R1" to "Consoles", "START" to "Settings")
            else listOf("A" to "Select", "B" to "Back"),
            Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 14.dp),
        )
    }
    }
}

private fun playedAgo(time: Long): String {
    val now = System.currentTimeMillis()
    if (now - time < DateUtils.MINUTE_IN_MILLIS) return "Played just now"
    return "Played " + DateUtils.getRelativeTimeSpanString(time, now, DateUtils.MINUTE_IN_MILLIS)
        .toString().replaceFirstChar { it.lowercase() }
}

// ---------- Library pieces ----------

@Composable
private fun Header(
    count: Int,
    systems: Int,
    scanning: Boolean,
    onRefresh: () -> Unit,
    onSettings: () -> Unit,
    middle: (@Composable () -> Unit)? = null,
) {
    Column(Modifier.padding(top = 10.dp, bottom = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppLogo(Modifier.size(44.dp))
            Spacer(Modifier.width(12.dp))
            Column(if (middle != null) Modifier else Modifier.weight(1f)) {
                Text("ENJI", style = GameType.logo, color = Brand.Text)
                Text(
                    when {
                        scanning -> "Scanning your games…"
                        count == 0 -> "Your library"
                        else -> "$count ${if (count == 1) "game" else "games"} · $systems ${if (systems == 1) "system" else "systems"}"
                    },
                    style = GameType.eyebrow,
                    color = Brand.TextDim,
                )
            }
            if (middle != null) {
                Spacer(Modifier.width(20.dp))
                Box(Modifier.weight(1f)) { middle() }
                Spacer(Modifier.width(16.dp))
            }
            RoundIconButton(onRefresh) { Icon(Icons.Filled.Refresh, "Rescan") }
            Spacer(Modifier.width(8.dp))
            RoundIconButton(onSettings) { Icon(Icons.Filled.Settings, "Settings") }
        }
        if (scanning) {
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp)),
                trackColor = Brand.SurfaceHigh,
            )
        }
    }
}

@Composable
private fun RoundIconButton(onClick: () -> Unit, icon: @Composable () -> Unit) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = Brand.SurfaceHigh.copy(alpha = 0.8f),
        contentColor = Brand.Text,
        border = BorderStroke(1.dp, Brand.Outline),
        modifier = Modifier.size(44.dp),
    ) {
        Box(contentAlignment = Alignment.Center) { icon() }
    }
}

@Composable
private fun SearchBox(query: String, onChange: (String) -> Unit) {
    TextField(
        value = query,
        onValueChange = onChange,
        placeholder = { Text("Search your games") },
        leadingIcon = { Icon(Icons.Filled.Search, null, tint = Brand.TextDim) },
        trailingIcon = {
            if (query.isNotEmpty()) IconButton(onClick = { onChange("") }) { Icon(Icons.Filled.Clear, "Clear") }
        },
        singleLine = true,
        shape = RoundedCornerShape(18.dp),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Brand.SurfaceHigh,
            unfocusedContainerColor = Brand.Surface.copy(alpha = 0.85f),
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            cursorColor = Brand.Accent,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .focusProperties { canFocus = !InputMode.controller }
            .border(1.dp, Brand.Outline, RoundedCornerShape(18.dp)),
    )
}

@Composable
private fun EmptyLibrary(onRescan: () -> Unit, onChangeFolder: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 40.dp, horizontal = 16.dp),
    ) {
        ConsoleParade()
        Spacer(Modifier.height(24.dp))
        Text("No games yet", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        Text(
            "Add game files to your folder, then tap Rescan. Supported: .gba .gb .gbc .nes .sfc .n64 .nds .3ds .md .sms .gg .cue .chd .iso .cso .pce .ngp .ws .lnx, arcade .zip, DOS games, .nsp .xci and PC game folders.",
            style = MaterialTheme.typography.bodyMedium,
            color = Brand.TextDim,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onRescan, shape = RoundedCornerShape(14.dp)) { Text("Rescan") }
        TextButton(onClick = onChangeFolder) { Text("Choose another folder") }
    }
}

/** A row of console badges, used as decoration on the welcome screens. */
@Composable
private fun ConsoleParade() {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(GameSystem.NES, GameSystem.GBA, GameSystem.N64, GameSystem.PS1, GameSystem.NDS).forEachIndexed { i, s ->
            Box(Modifier.graphicsLayer { rotationZ = (i - 2) * 6f; translationY = kotlin.math.abs(i - 2) * 10f }) {
                SystemBadge(s, 46.dp, filled = true)
            }
        }
    }
}

@Composable
private fun Onboarding(
    padding: PaddingValues,
    title: String,
    text: String,
    primary: Pair<String, () -> Unit>,
    secondary: Pair<String, () -> Unit>? = null,
) {
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val brand: @Composable () -> Unit = {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            AppLogo(
                Modifier
                    .size(if (landscape) 88.dp else 104.dp)
                    .shadow(28.dp, RoundedCornerShape(28), ambientColor = Brand.AccentHot, spotColor = Brand.AccentHot)
            )
            Spacer(Modifier.height(16.dp))
            Text("ENJI", style = GameType.logo.copy(fontSize = 30.sp), color = Brand.Text)
            Spacer(Modifier.height(if (landscape) 20.dp else 28.dp))
            ConsoleParade()
        }
    }
    val message: @Composable () -> Unit = {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            Text(text, style = MaterialTheme.typography.bodyLarge, color = Brand.TextDim, textAlign = TextAlign.Center)
            Spacer(Modifier.height(if (landscape) 24.dp else 36.dp))
            GradientButton(
                primary.first,
                primary.second,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 360.dp),
            )
            if (secondary != null) {
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = secondary.second) { Text(secondary.first) }
            }
        }
    }
    val base = Modifier
        .fillMaxSize()
        .padding(padding)
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 32.dp, vertical = 24.dp)
    if (landscape) {
        Row(base, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(48.dp)) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { brand() }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { message() }
        }
    } else {
        Column(base, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Spacer(Modifier.height(24.dp))
            brand()
            Spacer(Modifier.height(36.dp))
            message()
        }
    }
}

// ---------- Sheets ----------

/**
 * Bottom sheet drawn inside the activity (not a separate window), so controller buttons reach it.
 * Slides up with a spring, keeps controller focus inside, and closes with B, Back or a tap outside.
 * [content] gets a FocusRequester to put on the sheet's main action.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun AppSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.(FocusRequester) -> Unit) {
    val anim = remember { Animatable(0f) }
    val first = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }
    fun close() {
        if (closing) return
        closing = true
        Sfx.play(Sfx.Sound.BACK)
        scope.launch {
            anim.animateTo(0f, tween(170))
            onDismiss()
        }
    }
    BackHandler { close() }
    LaunchedEffect(Unit) {
        Sfx.play(Sfx.Sound.OPEN)
        launch { anim.animateTo(1f, spring(dampingRatio = 0.8f, stiffness = 380f)) }
        delay(60)
        if (InputMode.controller) runCatching { first.requestFocus() }
    }
    LaunchedEffect(Unit) {
        // A controller press with nothing focused (e.g. after using touch) lands on the main action.
        Gamepad.unhandled.collect { if (it in Gamepad.navKeys) runCatching { first.requestFocus() } }
    }
    Box(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = anim.value.coerceIn(0f, 1f) }
                .background(Color.Black.copy(alpha = 0.62f))
                .pointerInput(Unit) { detectTapGestures { close() } }
        )
        val shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(top = 24.dp)
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .graphicsLayer { translationY = (1f - anim.value) * size.height }
                .clip(shape)
                .background(Brand.Surface)
                .border(1.dp, Brand.Outline, shape)
                .pointerInput(Unit) { detectTapGestures { } }
                .focusProperties { exit = { FocusRequester.Cancel } }
                .focusGroup()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(top = 10.dp, bottom = 24.dp),
        ) {
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .size(width = 40.dp, height = 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Brand.Outline)
            )
            Spacer(Modifier.height(14.dp))
            content(first)
        }
    }
}

@Composable
private fun SheetTitle(eyebrow: String, title: String) {
    Column(Modifier.padding(horizontal = 24.dp)) {
        Text(eyebrow, style = GameType.eyebrow, color = Brand.Accent)
        Spacer(Modifier.height(4.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall)
    }
}

@Composable
private fun GameSheet(game: Game, emulator: String, onPlay: () -> Unit, onChangeEmulator: () -> Unit, onDismiss: () -> Unit) {
    val c = systemColor(game.system)
    AppSheet(onDismiss) { first ->
        // Banner in the system's colours with the cover on top.
        Box(
            Modifier
                .padding(horizontal = 16.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Brush.linearGradient(listOf(c, deep(c)), start = Offset.Zero, end = Offset.Infinite))
                .drawBehind { drawStripes() },
        ) {
            SystemIcon(
                game.system,
                Modifier
                    .align(Alignment.CenterEnd)
                    .offset(x = 30.dp)
                    .size(180.dp)
                    .graphicsLayer { rotationZ = -14f; alpha = 0.12f },
            )
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                GameCover(
                    game,
                    Modifier
                        .width(112.dp)
                        .aspectRatio(0.72f)
                        .shadow(14.dp, RoundedCornerShape(12.dp)),
                    corner = 12.dp,
                )
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    SystemPill(game.system)
                    Spacer(Modifier.height(10.dp))
                    Text(game.name, style = GameType.hero.copy(fontSize = 24.sp), color = Color.White, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(4.dp))
                    Text(game.detail, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.7f))
                }
            }
        }
        Spacer(Modifier.height(20.dp))
        GradientButton(
            "Play",
            onPlay,
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .focusRequester(first)
                .fillMaxWidth(),
            clickSound = false,
        )
        Spacer(Modifier.height(16.dp))
        InfoRow("Emulator", emulator, onClick = onChangeEmulator)
        val ctx = LocalContext.current
        val scope = rememberCoroutineScope()
        var custom by remember(game.id) { mutableStateOf(Covers.hasCustom(ctx, game)) }
        val pickCover = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) scope.launch { if (Covers.setCustom(ctx, game, uri)) custom = true }
        }
        InfoRow("Cover", if (custom) "Your picture · tap to change" else "Automatic · tap to choose your own", onClick = {
            pickCover.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        })
        if (custom) {
            InfoRow("", "Use the automatic cover again", onClick = {
                scope.launch {
                    Covers.clearCustom(ctx, game)
                    custom = false
                }
            })
        }
        InfoRow("File", game.file.name)
        InfoRow("Location", game.file.parent ?: "")
    }
}

@Composable
private fun InfoRow(label: String, value: String, onClick: (() -> Unit)? = null) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .padding(horizontal = 12.dp)
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.menuClick(onClick) else Modifier)
            .padding(horizontal = 12.dp, vertical = 12.dp),
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = Brand.TextDim, modifier = Modifier.width(92.dp))
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (onClick != null) Icon(Icons.Filled.KeyboardArrowRight, null, tint = Brand.TextDim)
    }
}

/** An installed app's own icon, for the emulator list. */
@Composable
private fun AppIcon(pkg: String, modifier: Modifier) {
    val ctx = LocalContext.current
    val bitmap = remember(pkg) {
        runCatching { ctx.packageManager.getApplicationIcon(pkg).toBitmap(96, 96).asImageBitmap() }.getOrNull()
    }
    if (bitmap != null) Image(bitmap, null, modifier.clip(RoundedCornerShape(12.dp)))
    else Box(modifier.clip(RoundedCornerShape(12.dp)).background(Brand.SurfaceHighest))
}

@Composable
private fun EmulatorPicker(system: GameSystem, current: String?, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val apps = remember(system) { Launcher.appChoices(ctx, system) }
    AppSheet(onDismiss) { first ->
        Row(Modifier.padding(end = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { SheetTitle("Emulator", system.label) }
            SystemBadge(system, 48.dp, filled = true)
        }
        Text(
            if (system == GameSystem.PC) "Windows games run in Winlator. Winlator Cmod starts them with one tap; with other versions, Winlator opens and you start the game there."
            else if (system.builtIn) "The built-in player works out of the box. You can also use another emulator app you've installed."
            else if (apps.none { it.recommended }) "${system.label} games need a separate emulator app. Install ${system.suggestion}, or pick the app you use below."
            else "${system.label} games run in a separate emulator app.",
            style = MaterialTheme.typography.bodyMedium,
            color = Brand.TextDim,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
        )
        Spacer(Modifier.height(4.dp))
        var showAll by remember(system) { mutableStateOf(apps.none { it.recommended }) }
        val visible = if (showAll) apps else apps.filter { it.recommended }
        LazyColumn(Modifier.heightIn(max = 440.dp)) {
            itemsIndexed(visible, key = { _, a -> a.pkg }) { index, a ->
                val selected = a.pkg == current
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 3.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (selected) Brand.Accent.copy(alpha = 0.10f) else Color.Transparent)
                        .border(1.dp, if (selected) Brand.Accent.copy(alpha = 0.45f) else Color.Transparent, RoundedCornerShape(18.dp))
                        .then(if (index == 0) Modifier.focusRequester(first) else Modifier)
                        .menuClick({ onPick(a.pkg) }, 18.dp)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    if (a.pkg == Launcher.BUILT_IN) AppLogo(Modifier.size(42.dp))
                    else AppIcon(a.pkg, Modifier.size(42.dp))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(a.label, style = MaterialTheme.typography.titleSmall)
                        Text(
                            when {
                                a.pkg == Launcher.BUILT_IN -> "Recommended · runs inside Enji"
                                a.recommended -> "Recommended for ${system.label}"
                                else -> a.pkg
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = Brand.TextDim,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (selected) Icon(Icons.Filled.Check, "Selected", tint = Brand.Accent)
                }
            }
            if (!showAll) {
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .padding(horizontal = 16.dp)
                            .fillMaxWidth()
                            .menuClick({ showAll = true }, 18.dp)
                            .padding(horizontal = 12.dp, vertical = 14.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Use another app", style = MaterialTheme.typography.titleSmall, color = Brand.Accent)
                            Text("Choose any emulator installed on your phone", style = MaterialTheme.typography.bodySmall, color = Brand.TextDim)
                        }
                        Icon(Icons.Filled.KeyboardArrowRight, null, tint = Brand.TextDim)
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSheet(
    prefs: Prefs,
    folder: String?,
    systems: List<GameSystem>,
    emulatorFor: (GameSystem) -> String,
    version: Int,
    onChangeFolder: () -> Unit,
    onUseDownload: () -> Unit,
    onPickEmulator: (GameSystem) -> Unit,
    onEditControls: (PadLayout) -> Unit,
    onDismiss: () -> Unit,
) {
    AppSheet(onDismiss) { first ->
        SheetTitle("Enji", "Settings")
        Spacer(Modifier.height(18.dp))

        SettingsLabel("Games folder")
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = Brand.SurfaceHigh,
            border = BorderStroke(1.dp, Brand.Outline),
            modifier = Modifier
                .padding(horizontal = 20.dp)
                .fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp)) {
                Text(folder ?: "Not set", style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = onChangeFolder,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.focusRequester(first),
                    ) { Text("Change") }
                    OutlinedButton(onClick = onUseDownload, shape = RoundedCornerShape(12.dp)) { Text("Use Download") }
                }
            }
        }

        if (systems.isNotEmpty()) {
            Spacer(Modifier.height(20.dp))
            SettingsLabel("Emulators")
            key(version) {
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(systems) { s ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .padding(horizontal = 12.dp)
                                .fillMaxWidth()
                                .menuClick({ onPickEmulator(s) })
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            SystemBadge(s, 36.dp)
                            Spacer(Modifier.width(14.dp))
                            Text(s.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            Text(emulatorFor(s), style = MaterialTheme.typography.bodyMedium, color = Brand.TextDim)
                            Icon(Icons.Filled.KeyboardArrowRight, null, tint = Brand.TextDim)
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(20.dp))
        SettingsLabel("Touch controls")
        Text(
            "Move and resize every on-screen button. Each kind of console has its own layout, used by all its games.",
            style = MaterialTheme.typography.bodySmall,
            color = Brand.TextDim,
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 6.dp),
        )
        for (layout in PadLayout.entries) {
            val users = GameSystem.entries.filter { it.pad == layout && it.builtIn }
            if (users.isEmpty()) continue
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .fillMaxWidth()
                    .menuClick({ onEditControls(layout) })
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                SystemBadge(users.first(), 36.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(TouchLayouts.title(layout), style = MaterialTheme.typography.titleSmall)
                    Text(
                        users.joinToString(", ") { it.short },
                        style = MaterialTheme.typography.bodySmall,
                        color = Brand.TextDim,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(Icons.Filled.KeyboardArrowRight, null, tint = Brand.TextDim)
            }
        }

        Spacer(Modifier.height(20.dp))
        SettingsLabel("Look and sound")
        var sounds by remember { mutableStateOf(prefs.sounds) }
        var intro by remember { mutableStateOf(prefs.intro) }
        var waves by remember { mutableStateOf(prefs.animatedBackground) }
        ToggleSetting("Sound effects", "Menu sounds when you move and select", sounds) {
            sounds = it
            prefs.sounds = it
            Sfx.enabled = it
            if (it) Sfx.play(Sfx.Sound.SELECT)
        }
        ToggleSetting("Startup animation", "Play the intro when Enji opens", intro) {
            intro = it
            prefs.intro = it
        }
        ToggleSetting("Animated background", "Slow waves of light behind your library", waves) {
            waves = it
            prefs.animatedBackground = it
            Look.animatedBackground = it
        }
        var androidGames by remember { mutableStateOf(prefs.showAndroidGames) }
        ToggleSetting("Android games on the shelf", "Games installed on this phone, like Stardew Valley or GTA, and PC engine ports. Shows after the next rescan.", androidGames) {
            androidGames = it
            prefs.showAndroidGames = it
        }

        Spacer(Modifier.height(20.dp))
        SettingsLabel("Windows games")
        var container by remember { mutableStateOf(prefs.winlatorContainer) }
        ValueSetting(
            "Winlator container",
            "Which Winlator container runs games from your Download folder",
            "$container",
        ) {
            container = container % 8 + 1
            prefs.winlatorContainer = container
        }
        Column(
            Modifier.padding(horizontal = 24.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Tip("With Winlator Cmod installed, Windows games start with one tap.")
            Tip("Keep games in your Download folder (Winlator's D: drive), or in Winlator open Shortcuts, then Export to frontend.")
        }

        Spacer(Modifier.height(20.dp))
        SettingsLabel("Controller")
        Column(Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            for ((b, what) in listOf(
                "A" to "Play / select", "B" to "Back", "Y" to "Game details",
                "L1/R1" to "Switch console", "START" to "Settings", "SELECT" to "Rescan",
            )) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(56.dp)) { ButtonGlyph(b, if (b.length == 1) Brand.Accent else Color(0xFFC9CEDD)) }
                    Text(what, style = MaterialTheme.typography.bodyMedium, color = Brand.TextDim)
                }
            }
        }

        Spacer(Modifier.height(20.dp))
        SettingsLabel("Good to know")
        Column(Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Tip("Each built-in emulator downloads once, the first time you play that system.")
            Tip("Progress saves automatically when you leave a game.")
            Tip("Put BIOS files in a \"bios\" folder inside your games folder.")
            Tip("DOS games play right here: put each one in its own folder.")
            Tip("Windows games open in Winlator. See Windows games above for one-tap launching.")
            Tip("Long-press any game to see details or change its emulator.")
        }
    }
}

@Composable
private fun ToggleSetting(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .padding(horizontal = 12.dp)
            .fillMaxWidth()
            .menuClick({ onChange(!checked) })
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Brand.TextDim)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun ValueSetting(title: String, subtitle: String, value: String, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .padding(horizontal = 12.dp)
            .fillMaxWidth()
            .menuClick(onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Brand.TextDim)
        }
        Spacer(Modifier.width(12.dp))
        Text(
            value,
            style = GameType.section,
            color = Brand.Accent,
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(Brand.Accent.copy(alpha = 0.14f))
                .padding(horizontal = 14.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun SettingsLabel(text: String) {
    Text(
        text,
        style = GameType.eyebrow,
        color = Brand.TextDim,
        modifier = Modifier.padding(start = 24.dp, bottom = 8.dp),
    )
}

@Composable
private fun Tip(text: String) {
    Row {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = Brand.TextDim)
    }
}
