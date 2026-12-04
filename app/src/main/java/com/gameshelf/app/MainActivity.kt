package com.gameshelf.app

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : ComponentActivity() {

    companion object {
        const val EXTRA_FOLDER = "folder"   // used for automated screenshots
        const val EXTRA_DEMO = "demo"       // "game", "picker" or "settings"
        const val EXTRA_PLAY = "play"       // path of a game to start straight away
    }

    private var hasAccess by mutableStateOf(false)

    private val legacyPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { hasAccess = StorageAccess.has(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        intent.getStringExtra(EXTRA_FOLDER)?.let { Prefs(this).folder = it }
        val demo = intent.getStringExtra(EXTRA_DEMO)
        intent.getStringExtra(EXTRA_PLAY)?.let { path ->
            val file = File(path)
            val system = GameSystem.forExtension(file.extension)
            if (system?.builtIn == true) {
                Launcher.launch(this, Game(file, GameScanner.cleanName(file.nameWithoutExtension), system, ""), Launcher.BUILT_IN)
            }
        }
        setContent {
            AppTheme {
                Surface(color = Brand.Background, modifier = Modifier.fillMaxSize()) {
                    LibraryScreen(hasAccess = hasAccess, onRequestAccess = ::requestAccess, demo = demo)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        hasAccess = StorageAccess.has(this)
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
    var version by remember { mutableIntStateOf(0) } // bumps when emulator choices / play history change
    var demoShown by remember { mutableStateOf(false) }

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
            games = withContext(Dispatchers.IO) { GameScanner.scan(File(path)) }
            scanning = false
            if (demo != null && !demoShown && games.isNotEmpty()) {
                demoShown = true
                val g = games.firstOrNull { it.system == GameSystem.GBA } ?: games.first()
                sheet = when (demo) {
                    "game" -> Sheet.GameDetails(g)
                    "picker" -> Sheet.Picker(g.system, null)
                    "settings" -> Sheet.SettingsSheet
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
        val pkg = Launcher.resolve(ctx, prefs, game.system)
        if (pkg == null) {
            sheet = Sheet.Picker(game.system, game)
            return
        }
        sheet = null
        if (pkg != Launcher.BUILT_IN) prefs.markPlayed(game.id)
        Launcher.launch(ctx, game, pkg)?.let { msg -> scope.launch { snackbar.showSnackbar(msg) } }
    }

    Scaffold(
        containerColor = Brand.Background,
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val current = folder
        when {
            !hasAccess -> Onboarding(
                padding,
                title = "Welcome to Game Shelf",
                text = "All your games in one place, with emulators built in. Game Shelf needs access to your files to find them.",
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
                val systems = remember(games) { games.map { it.system }.distinct().sortedBy { it.ordinal } }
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
                        .map { it.first }
                }
                val showRecent = recent.isNotEmpty() && filter == null && query.isBlank()

                LazyVerticalGrid(
                    columns = GridCells.Adaptive(150.dp),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = padding.calculateTopPadding() + 8.dp,
                        bottom = padding.calculateBottomPadding() + 24.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Header(
                            count = games.size,
                            systems = systems.size,
                            scanning = scanning,
                            onRefresh = { scanCount++ },
                            onSettings = { sheet = Sheet.SettingsSheet },
                        )
                    }
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        SearchBox(query) { query = it }
                    }
                    if (systems.size > 1) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            SystemFilters(systems, games, filter) { filter = it }
                        }
                    }
                    if (showRecent) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Column {
                                SectionHeader("Continue playing")
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    items(recent, key = { "r" + it.id }) { g ->
                                        GameCard(
                                            g,
                                            onClick = { play(g) },
                                            onLongClick = { sheet = Sheet.GameDetails(g) },
                                            modifier = Modifier.width(132.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (games.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            SectionHeader(filter?.label ?: "All games", "${shown.size}")
                        }
                    }
                    items(shown, key = { it.id }) { g ->
                        GameCard(g, onClick = { play(g) }, onLongClick = { sheet = Sheet.GameDetails(g) })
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

    when (val s = sheet) {
        is Sheet.GameDetails -> GameSheet(
            game = s.game,
            emulator = remember(s, version) { Launcher.label(ctx, Launcher.resolve(ctx, prefs, s.game.system)) },
            onPlay = { play(s.game) },
            onChangeEmulator = { sheet = Sheet.Picker(s.game.system, null) },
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
            folder = folder,
            systems = remember(games) { games.map { it.system }.distinct().sortedBy { it.ordinal } },
            emulatorFor = { sys -> Launcher.label(ctx, Launcher.resolve(ctx, prefs, sys)) },
            version = version,
            onChangeFolder = { pickFolder.launch(null) },
            onUseDownload = { useFolder(StorageAccess.downloadFolder) },
            onPickEmulator = { sheet = Sheet.Picker(it, null) },
            onDismiss = { sheet = null },
        )
        null -> Unit
    }
}

// ---------- Library pieces ----------

@Composable
private fun Header(count: Int, systems: Int, scanning: Boolean, onRefresh: () -> Unit, onSettings: () -> Unit) {
    Column(Modifier.padding(top = 12.dp, bottom = 14.dp, start = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Game Shelf", style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(2.dp))
                Text(
                    when {
                        scanning -> "Scanning your games…"
                        count == 0 -> "Your library"
                        else -> "$count ${if (count == 1) "game" else "games"} · $systems ${if (systems == 1) "system" else "systems"}"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = Brand.TextDim,
                )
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
                    .height(2.dp)
                    .clip(RoundedCornerShape(1.dp)),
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
        color = Brand.SurfaceHigh,
        contentColor = Brand.Text,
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
        shape = RoundedCornerShape(16.dp),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Brand.SurfaceHigh,
            unfocusedContainerColor = Brand.Surface,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            cursorColor = Brand.Accent,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp),
    )
}

@Composable
private fun SystemFilters(systems: List<GameSystem>, games: List<Game>, selected: GameSystem?, onSelect: (GameSystem?) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 2.dp)) {
        item { FilterPill("All", null, selected == null) { onSelect(null) } }
        items(systems) { s ->
            FilterPill(s.label, s, selected == s, count = games.count { it.system == s }) {
                onSelect(if (selected == s) null else s)
            }
        }
    }
}

@Composable
private fun FilterPill(label: String, system: GameSystem?, selected: Boolean, count: Int? = null, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = if (selected) Brand.Accent else Brand.Surface,
        contentColor = if (selected) Brand.OnAccent else Brand.Text,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)) {
            if (system != null) {
                Box(
                    Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (selected) Brand.OnAccent else systemColor(system))
                )
                Spacer(Modifier.width(7.dp))
            }
            Text(label, style = MaterialTheme.typography.labelLarge)
            if (count != null) {
                Spacer(Modifier.width(6.dp))
                Text(
                    "$count",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selected) Brand.OnAccent.copy(alpha = 0.7f) else Brand.TextDim,
                )
            }
        }
    }
}

@Composable
private fun EmptyLibrary(onRescan: () -> Unit, onChangeFolder: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp, horizontal = 16.dp),
    ) {
        Text("No games yet", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Text(
            "Add game files to your folder, then tap Rescan. Supported: .gba .gb .gbc .nes .sfc .n64 .nds .3ds .md .sms .gg .cue .chd .iso .cso .pce .ngp .ws .lnx, arcade .zip, .nsp .xci and PC game folders.",
            style = MaterialTheme.typography.bodyMedium,
            color = Brand.TextDim,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onRescan, shape = RoundedCornerShape(14.dp)) { Text("Rescan") }
        TextButton(onClick = onChangeFolder) { Text("Choose another folder") }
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
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(padding)
            .padding(32.dp),
    ) {
        Image(
            painterResource(R.drawable.ic_launcher),
            contentDescription = null,
            modifier = Modifier
                .size(112.dp)
                .clip(RoundedCornerShape(28.dp)),
        )
        Spacer(Modifier.height(28.dp))
        Text(title, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = Brand.TextDim, textAlign = TextAlign.Center)
        Spacer(Modifier.height(36.dp))
        Button(
            onClick = primary.second,
            shape = RoundedCornerShape(16.dp),
            contentPadding = PaddingValues(vertical = 16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 360.dp),
        ) { Text(primary.first, style = MaterialTheme.typography.titleSmall) }
        if (secondary != null) {
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = secondary.second) { Text(secondary.first) }
        }
    }
}

// ---------- Sheets ----------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Brand.Surface,
        contentColor = Brand.Text,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(Modifier.padding(bottom = 24.dp), content = content)
    }
}

@Composable
private fun GameSheet(game: Game, emulator: String, onPlay: () -> Unit, onChangeEmulator: () -> Unit, onDismiss: () -> Unit) {
    AppSheet(onDismiss) {
        Row(Modifier.padding(horizontal = 24.dp)) {
            GameCover(
                game,
                Modifier
                    .width(108.dp)
                    .aspectRatio(0.78f),
                corner = 16.dp,
            )
            Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f)) {
                SystemPill(game.system)
                Spacer(Modifier.height(10.dp))
                Text(game.name, style = MaterialTheme.typography.titleLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                Text(game.detail, style = MaterialTheme.typography.bodySmall, color = Brand.TextDim)
            }
        }
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = onPlay,
            shape = RoundedCornerShape(16.dp),
            contentPadding = PaddingValues(vertical = 16.dp),
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .fillMaxWidth(),
        ) {
            Icon(Icons.Filled.PlayArrow, null)
            Spacer(Modifier.width(8.dp))
            Text("Play", style = MaterialTheme.typography.titleSmall)
        }
        Spacer(Modifier.height(16.dp))
        InfoRow("Emulator", emulator, onClick = onChangeEmulator)
        InfoRow("File", game.file.name)
        InfoRow("Location", game.file.parent ?: "")
    }
}

@Composable
private fun InfoRow(label: String, value: String, onClick: (() -> Unit)? = null) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 24.dp, vertical = 12.dp),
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

@Composable
private fun EmulatorPicker(system: GameSystem, current: String?, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val apps = remember(system) { Launcher.appChoices(ctx, system) }
    AppSheet(onDismiss) {
        Column(Modifier.padding(horizontal = 24.dp)) {
            Text("EMULATOR", style = MaterialTheme.typography.labelSmall, color = Brand.Accent)
            Spacer(Modifier.height(4.dp))
            Text(system.label, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(6.dp))
            Text(
                if (system.builtIn) "The built-in player works out of the box. You can also use another emulator app you've installed."
                else if (apps.none { it.recommended }) "${system.label} games need a separate emulator app. Install ${system.suggestion}, or pick the app you use below."
                else "${system.label} games run in a separate emulator app.",
                style = MaterialTheme.typography.bodyMedium,
                color = Brand.TextDim,
            )
        }
        Spacer(Modifier.height(12.dp))
        var showAll by remember(system) { mutableStateOf(apps.none { it.recommended }) }
        val visible = if (showAll) apps else apps.filter { it.recommended }
        LazyColumn(Modifier.heightIn(max = 440.dp)) {
            items(visible, key = { it.pkg }) { a ->
                val selected = a.pkg == current
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onPick(a.pkg) }
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(a.label, style = MaterialTheme.typography.titleSmall)
                        Text(
                            when {
                                a.pkg == Launcher.BUILT_IN -> "Recommended · runs inside Game Shelf"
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
                            .fillMaxWidth()
                            .clickable { showAll = true }
                            .padding(horizontal = 24.dp, vertical = 14.dp),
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
    folder: String?,
    systems: List<GameSystem>,
    emulatorFor: (GameSystem) -> String,
    version: Int,
    onChangeFolder: () -> Unit,
    onUseDownload: () -> Unit,
    onPickEmulator: (GameSystem) -> Unit,
    onDismiss: () -> Unit,
) {
    AppSheet(onDismiss) {
        Text("Settings", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 24.dp))
        Spacer(Modifier.height(16.dp))

        SettingsLabel("GAMES FOLDER")
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = Brand.SurfaceHigh,
            modifier = Modifier
                .padding(horizontal = 20.dp)
                .fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp)) {
                Text(folder ?: "Not set", style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = onChangeFolder, shape = RoundedCornerShape(12.dp)) { Text("Change") }
                    OutlinedButton(onClick = onUseDownload, shape = RoundedCornerShape(12.dp)) { Text("Use Download") }
                }
            }
        }

        if (systems.isNotEmpty()) {
            Spacer(Modifier.height(20.dp))
            SettingsLabel("EMULATORS")
            key(version) {
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(systems) { s ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPickEmulator(s) }
                                .padding(horizontal = 24.dp, vertical = 12.dp),
                        ) {
                            Box(
                                Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(systemColor(s))
                            )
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
        SettingsLabel("GOOD TO KNOW")
        Column(Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Tip("Each built-in emulator downloads once, the first time you play that system.")
            Tip("Progress saves automatically when you leave a game.")
            Tip("Put BIOS files in a \"bios\" folder inside your games folder.")
            Tip("Long-press any game to see details or change its emulator.")
        }
    }
}

@Composable
private fun SettingsLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = Brand.TextDim,
        modifier = Modifier.padding(start = 24.dp, bottom = 8.dp),
    )
}

@Composable
private fun Tip(text: String) {
    Row {
        Box(
            Modifier
                .padding(top = 7.dp)
                .size(5.dp)
                .clip(CircleShape)
                .background(Brand.Accent)
        )
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = Brand.TextDim)
    }
}
