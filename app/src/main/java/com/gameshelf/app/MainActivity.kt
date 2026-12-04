package com.gameshelf.app

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : ComponentActivity() {

    private var hasAccess by mutableStateOf(false)

    private val legacyPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { hasAccess = StorageAccess.has(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val dark = isSystemInDarkTheme()
            MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
                GameShelfScreen(hasAccess = hasAccess, onRequestAccess = ::requestAccess)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        hasAccess = StorageAccess.has(this) // user may be coming back from the settings screen
    }

    private fun requestAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                startActivity(
                    Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName"))
                )
            } catch (e: Exception) {
                startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        } else {
            legacyPermission.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun GameShelfScreen(hasAccess: Boolean, onRequestAccess: () -> Unit) {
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
    // Which system we're choosing an emulator for, and (optionally) the game to start afterwards.
    var pickerFor by remember { mutableStateOf<Pair<GameSystem, Game?>?>(null) }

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
        }
    }

    fun play(game: Game) {
        val pkg = prefs.appFor(game.system)?.takeIf { Launcher.isInstalled(ctx, it) }
            ?: Launcher.defaultApp(ctx, game.system)
        if (pkg == null) {
            pickerFor = game.system to game
            return
        }
        Launcher.launch(ctx, game, pkg)?.let { msg -> scope.launch { snackbar.showSnackbar(msg) } }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Game Shelf", fontWeight = FontWeight.Bold) },
                actions = {
                    TextButton(onClick = { pickFolder.launch(null) }) { Text("Folder") }
                    TextButton(onClick = { scanCount++ }, enabled = hasAccess && folder != null) { Text("Rescan") }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
        ) {
            val current = folder
            when {
                !hasAccess -> Message(
                    "Game Shelf needs file access to find the games in your folder and hand them to your emulators.",
                    listOf(Action("Allow file access", onRequestAccess)),
                )

                current == null -> Message(
                    "Choose the folder where you keep your game files. Subfolders are scanned too.",
                    listOf(
                        Action("Choose folder", { pickFolder.launch(null) }),
                        Action("Use Download folder", { useFolder(StorageAccess.downloadFolder) }),
                    ),
                )

                else -> {
                    Text(
                        current,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("Search games") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    )

                    val present = remember(games) { games.map { it.system }.distinct() }
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        item {
                            FilterChip(
                                selected = filter == null,
                                onClick = { filter = null },
                                label = { Text("All (${games.size})") },
                            )
                        }
                        items(present) { s ->
                            FilterChip(
                                selected = filter == s,
                                onClick = { filter = if (filter == s) null else s },
                                label = { Text("${s.label} (${games.count { it.system == s }})") },
                            )
                        }
                    }

                    if (scanning) LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(top = 8.dp))

                    val shown = games.filter {
                        (filter == null || it.system == filter) &&
                            (query.isBlank() || it.name.contains(query.trim(), ignoreCase = true))
                    }

                    if (!scanning && games.isEmpty()) {
                        Message(
                            "No games found here yet. Put your files in this folder (for example .gba, .sfc, .nds, " +
                                ".cue/.chd, .iso, .nsp/.xci, or a PC game folder with its .exe) and tap Rescan.",
                            listOf(
                                Action("Rescan", { scanCount++ }),
                                Action("Choose another folder", { pickFolder.launch(null) }),
                            ),
                        )
                    } else {
                        LazyColumn(Modifier.fillMaxSize()) {
                            items(shown, key = { it.file.path }) { g ->
                                ListItem(
                                    headlineContent = { Text(g.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    supportingContent = {
                                        Text(g.detail, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    },
                                    leadingContent = { SystemBadge(g.system) },
                                    modifier = Modifier.combinedClickable(
                                        onClick = { play(g) },
                                        onLongClick = { pickerFor = g.system to null },
                                    ),
                                )
                                HorizontalDivider()
                            }
                            item {
                                Text(
                                    "Tap to play · Long-press to change the emulator for that system",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    pickerFor?.let { (system, game) ->
        AppPickerDialog(
            system = system,
            current = prefs.appFor(system) ?: Launcher.defaultApp(ctx, system),
            onDismiss = { pickerFor = null },
            onPick = { pkg ->
                prefs.setAppFor(system, pkg)
                pickerFor = null
                if (game != null) play(game)
            },
        )
    }
}

@Composable
private fun SystemBadge(system: GameSystem) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(44.dp)
            .background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(10.dp)),
    ) {
        Text(
            system.short,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
        )
    }
}

private class Action(val label: String, val onClick: () -> Unit)

@Composable
private fun Message(text: String, actions: List<Action>) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(24.dp),
    ) {
        Text(text, textAlign = TextAlign.Center)
        actions.forEachIndexed { i, a ->
            if (i == 0) Button(onClick = a.onClick) { Text(a.label) }
            else OutlinedButton(onClick = a.onClick) { Text(a.label) }
        }
    }
}

@Composable
private fun AppPickerDialog(
    system: GameSystem,
    current: String?,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    val ctx = LocalContext.current
    val apps = remember(system) { Launcher.appChoices(ctx, system) }
    val noneRecommended = apps.none { it.recommended }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        title = { Text("Emulator for ${system.label}") },
        text = {
            Column {
                if (noneRecommended) {
                    Text(
                        "No usual emulator for this system is installed. Install ${system.suggestion}, " +
                            "or pick the app you use below.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(apps, key = { it.pkg }) { a ->
                        ListItem(
                            headlineContent = {
                                Text(if (a.pkg == current) "${a.label}  ✓" else a.label)
                            },
                            supportingContent = {
                                Text(
                                    if (a.recommended) "Recommended · ${a.pkg}" else a.pkg,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            modifier = Modifier.clickable { onPick(a.pkg) },
                        )
                    }
                }
            }
        },
    )
}
