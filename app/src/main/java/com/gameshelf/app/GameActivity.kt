package com.gameshelf.app

import android.content.res.Configuration
import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.swordfish.libretrodroid.GLRetroView
import com.swordfish.libretrodroid.GLRetroViewData
import com.swordfish.libretrodroid.LibretroDroid
import com.swordfish.libretrodroid.ShaderConfig
import com.swordfish.libretrodroid.Variable
import com.swordfish.libretrodroid.ViewportAlignment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipInputStream

/** The built-in player: runs a libretro core with on-screen controls, saves and a pause menu. */
class GameActivity : ComponentActivity() {

    companion object {
        const val EXTRA_PATH = "path"
        const val EXTRA_SYSTEM = "system"
        const val EXTRA_NAME = "name"
        const val EXTRA_OPEN_MENU = "open_menu" // used for automated screenshots
    }

    private sealed interface Screen {
        data class Loading(val text: String, val progress: Float) : Screen
        data class Error(val message: String) : Screen
        data object Playing : Screen
        data object Menu : Screen
        data object Controls : Screen   // touch controls editor
        data object Buttons : Screen    // controller button mapping
    }

    private lateinit var system: GameSystem
    private lateinit var gameFile: File
    private lateinit var gameName: String
    private lateinit var prefs: Prefs
    private lateinit var root: FrameLayout
    private lateinit var overlay: ComposeView

    private var retroView: GLRetroView? = null
    private var padsView: ComposeView? = null
    /** Bumps when the touch controls' layout changes, so they redraw. */
    private var padsVersion by mutableIntStateOf(0)
    private var buttonMap by mutableStateOf<Map<Int, Int>>(emptyMap())
    /** Game button waiting for a controller press (Controller buttons screen). */
    private var waitingFor by mutableStateOf<Int?>(null)
    private var swallowUp = -1
    private var started = false
    private var reopenMenu = false

    private var screen by mutableStateOf<Screen>(Screen.Loading("Preparing…", -1f))
    private var fastForward by mutableStateOf(false)
    private var controlsVisible by mutableStateOf(true)
    private var hasManualState by mutableStateOf(false)

    private val dataRoot: File get() = getExternalFilesDir(null) ?: filesDir
    private val baseName: String get() = gameFile.nameWithoutExtension
    private val sramFile: File get() = File(dataRoot, "saves/${system.name}/$baseName.srm")
    private fun stateFile(slot: String) = File(dataRoot, "states/${system.name}/$baseName.$slot.state")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val path = intent.getStringExtra(EXTRA_PATH)
        val sys = intent.getStringExtra(EXTRA_SYSTEM)?.let { runCatching { GameSystem.valueOf(it) }.getOrNull() }
        if (path == null || sys == null || !sys.builtIn) {
            finish()
            return
        }
        system = sys
        gameFile = File(path)
        gameName = intent.getStringExtra(EXTRA_NAME) ?: GameScanner.cleanName(gameFile.nameWithoutExtension)
        prefs = Prefs(this)
        Sfx.init(this)
        Sfx.enabled = prefs.sounds
        Look.animatedBackground = prefs.animatedBackground && !Look.reduceMotion(this)
        prefs.markPlayed(gameFile.path)
        controlsVisible = prefs.showControls && !gamepadConnected()
        hasManualState = stateFile("manual").exists()
        buttonMap = prefs.buttonMap

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        root = FrameLayout(this).apply { setBackgroundColor(AndroidColor.BLACK) }
        overlay = ComposeView(this).apply { setContent { AppTheme { Overlay() } } }
        root.addView(overlay, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        setContentView(root)

        onBackPressedDispatcher.addCallback(this) {
            when (screen) {
                Screen.Menu -> resumeFromMenu()
                Screen.Controls, Screen.Buttons -> {
                    waitingFor = null
                    Sfx.play(Sfx.Sound.BACK)
                    show(Screen.Menu)
                }
                Screen.Playing -> openMenu()
                else -> finish()
            }
        }

        lifecycleScope.launch { prepareAndStart() }
    }

    // ---------- Loading ----------

    private fun show(s: Screen) {
        screen = s
        overlay.visibility = if (s == Screen.Playing) View.GONE else View.VISIBLE
        // The editor draws its own copy of the controls.
        padsView?.visibility = if (controlsVisible && s != Screen.Controls) View.VISIBLE else View.GONE
    }

    private suspend fun prepareAndStart() {
        try {
            val core = system.core!!
            val downloading = "Downloading ${system.label} emulator"
            if (!CoreManager.isDownloaded(this, core)) show(Screen.Loading(downloading, 0f))
            val coreFile = CoreManager.ensureCore(this, core) { p ->
                runOnUiThread { show(Screen.Loading(downloading, p)) }
            }
            if (system == GameSystem.SCUMMVM) {
                CoreManager.ensureScummvmAssets(this) { p ->
                    runOnUiThread { show(Screen.Loading("Downloading ScummVM data files", p)) }
                }
            }
            if (system == GameSystem.PSP) {
                CoreManager.ensurePpssppAssets(this) { p ->
                    runOnUiThread { show(Screen.Loading("Downloading PSP system files", p)) }
                }
            }
            show(Screen.Loading("Starting game", -1f))
            val rom = withContext(Dispatchers.IO) {
                CoreManager.syncBios(this@GameActivity, prefs.folder)
                prepareRom()
            }
            val sram = withContext(Dispatchers.IO) { sramFile.takeIf { it.exists() }?.readBytes() }
            startEmulator(coreFile, rom, sram)
        } catch (e: Exception) {
            show(Screen.Error(friendlyError(e)))
        }
    }

    private fun friendlyError(e: Exception): String = when {
        e is java.net.UnknownHostException || e is java.net.ConnectException ->
            "The emulator for ${system.label} needs to be downloaded once. Connect to the internet and try again."
        else -> "${system.label} couldn't start this game" + (e.message?.let { ": $it" } ?: ".") +
            " Check that the file isn't damaged, or try another emulator from the game's details."
    }

    /** Zipped console games are unpacked to the cache; arcade and DOS cores read zips themselves. */
    private fun prepareRom(): String {
        if (gameFile.extension.lowercase() != "zip" || system == GameSystem.ARCADE || system == GameSystem.DOS) {
            return gameFile.absolutePath
        }
        val outDir = File(cacheDir, "rom").apply { deleteRecursively(); mkdirs() }
        ZipInputStream(gameFile.inputStream().buffered()).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                val name = File(entry.name).name
                if (entry.isDirectory || File(name).extension.lowercase() !in system.extensions) continue
                val out = File(outDir, name)
                out.outputStream().use { zis.copyTo(it) }
                return out.absolutePath
            }
        }
        throw IllegalStateException("No ${system.label} game found inside ${gameFile.name}.")
    }

    private fun startEmulator(core: File, rom: String, sram: ByteArray?) {
        val portrait = resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
        val is3D = system in setOf(GameSystem.N64, GameSystem.PS1, GameSystem.PSP, GameSystem.N3DS, GameSystem.NDS)
        val data = GLRetroViewData(this).apply {
            coreFilePath = core.absolutePath
            gameFilePath = rom
            systemDirectory = CoreManager.systemDir(this@GameActivity).absolutePath
            savesDirectory = File(dataRoot, "saves/${system.name}").apply { mkdirs() }.absolutePath
            variables = system.variables.map { Variable(it.key, it.value) }.toTypedArray()
            saveRAMState = sram
            shader = if (is3D) ShaderConfig.Default else ShaderConfig.Sharp
            viewportAlignment = if (portrait) ViewportAlignment.TOP else ViewportAlignment.CENTER
            rumbleEventsEnabled = false
            preferLowLatencyAudio = true
        }

        val view = GLRetroView(this, data)
        retroView = view
        lifecycle.addObserver(view)
        root.addView(view, 0, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        addPads()

        lifecycleScope.launch {
            view.getGLRetroErrors().collect { code ->
                val msg = when (code) {
                    GLRetroView.ERROR_LOAD_GAME -> "This game couldn't be loaded. The file may be damaged, or it may need a BIOS file in your games folder's \"bios\" folder."
                    GLRetroView.ERROR_LOAD_LIBRARY -> "The emulator couldn't start on this device."
                    GLRetroView.ERROR_GL_NOT_COMPATIBLE -> "Your phone's graphics aren't supported by this emulator."
                    else -> "The emulator stopped unexpectedly."
                }
                show(Screen.Error(msg))
            }
        }

        lifecycleScope.launch {
            view.getGLRetroEvents().filterIsInstance<GLRetroView.GLRetroEvents.FrameRendered>().first()
            started = true
            restoreAutoState(view)
            show(Screen.Playing)
            if (intent.getBooleanExtra(EXTRA_OPEN_MENU, false)) {
                delay(2500)
                openMenu()
            }
        }
    }

    private suspend fun restoreAutoState(view: GLRetroView) {
        val file = stateFile("auto")
        if (!system.supportsStates || !file.exists()) return
        withContext(Dispatchers.IO) {
            val bytes = file.readBytes()
            var tries = 10
            while (tries-- > 0 && !runCatching { view.unserializeState(bytes) }.getOrDefault(false)) delay(200)
        }
    }

    // ---------- Controls ----------

    private fun addPads() {
        if (padsView != null) return
        val pads = ComposeView(this).apply {
            setContent {
                AppTheme {
                    TouchControlsLayer(
                        layout = system.pad,
                        prefs = prefs,
                        version = padsVersion,
                        onKey = { action, code -> retroView?.sendKeyEvent(action, code) },
                        onMotion = { source, x, y -> retroView?.sendMotionEvent(source, x, y) },
                        onMenu = { openMenu() },
                    )
                }
            }
            // Never take keyboard focus, or Android draws a grey focus box.
            isFocusable = false
            isFocusableInTouchMode = false
            visibility = if (controlsVisible) View.VISIBLE else View.GONE
        }
        root.addView(pads, 1, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        padsView = pads
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val view = retroView ?: return
        val portrait = newConfig.orientation == Configuration.ORIENTATION_PORTRAIT
        view.viewportAlignment = if (portrait) ViewportAlignment.TOP else ViewportAlignment.CENTER
    }

    private fun gamepadConnected(): Boolean = InputDevice.getDeviceIds().any { id ->
        val sources = InputDevice.getDevice(id)?.sources ?: 0
        sources and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD
    }

    private fun isGamepad(event: android.view.InputEvent) =
        event.source and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD ||
            event.source and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // Controller buttons screen: the next button pressed is assigned.
        if (event.keyCode == swallowUp && event.action == KeyEvent.ACTION_UP) {
            swallowUp = -1
            return true
        }
        val target = waitingFor
        if (target != null && isGamepad(event) && event.keyCode != KeyEvent.KEYCODE_BACK) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                assignButton(target, event.keyCode)
                swallowUp = event.keyCode
            }
            return true
        }
        val view = retroView
        if (view != null && screen == Screen.Playing && isGamepad(event) && event.keyCode != KeyEvent.KEYCODE_BACK) {
            val code = buttonMap[event.keyCode] ?: event.keyCode
            if (code == KeyEvent.KEYCODE_BUTTON_MODE) {
                if (event.action == KeyEvent.ACTION_UP) openMenu()
            } else {
                view.sendKeyEvent(event.action, code)
            }
            return true
        }
        // Menus: A = OK, B = Back (resumes from the pause menu).
        return Gamepad.dispatch(event, { super.dispatchKeyEvent(it) }, { onBackPressedDispatcher.onBackPressed() })
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        InputMode.controller = false
        return super.dispatchTouchEvent(ev)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        val view = retroView
        if (view != null && screen == Screen.Playing && event.source and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK) {
            view.sendMotionEvent(GLRetroView.MOTION_SOURCE_DPAD, event.getAxisValue(MotionEvent.AXIS_HAT_X), event.getAxisValue(MotionEvent.AXIS_HAT_Y))
            view.sendMotionEvent(GLRetroView.MOTION_SOURCE_ANALOG_LEFT, event.getAxisValue(MotionEvent.AXIS_X), event.getAxisValue(MotionEvent.AXIS_Y))
            view.sendMotionEvent(GLRetroView.MOTION_SOURCE_ANALOG_RIGHT, event.getAxisValue(MotionEvent.AXIS_Z), event.getAxisValue(MotionEvent.AXIS_RZ))
            return true
        }
        return super.dispatchGenericMotionEvent(event)
    }

    // ---------- Menu & saves ----------

    private fun pauseEmulation() {
        retroView?.onPause()
        LibretroDroid.pause()
    }

    private fun resumeEmulation() {
        LibretroDroid.resume()
        retroView?.onResume()
    }

    private fun openMenu() {
        if (!started || screen != Screen.Playing) return
        pauseEmulation()
        Sfx.play(Sfx.Sound.OPEN)
        show(Screen.Menu)
    }

    private fun resumeFromMenu() {
        if (screen != Screen.Menu) return
        Sfx.play(Sfx.Sound.BACK)
        resumeEmulation()
        show(Screen.Playing)
    }

    private fun toast(text: String) = runOnUiThread { Toast.makeText(this, text, Toast.LENGTH_SHORT).show() }

    private fun saveState() {
        val view = retroView ?: return
        resumeFromMenu()
        lifecycleScope.launch(Dispatchers.IO) {
            runCatching {
                val bytes = view.serializeState()
                stateFile("manual").apply { parentFile?.mkdirs() }.writeBytes(bytes)
                hasManualState = true
            }.onSuccess { toast("State saved") }.onFailure { toast("Couldn't save state") }
        }
    }

    private fun loadState() {
        val view = retroView ?: return
        val file = stateFile("manual")
        resumeFromMenu()
        lifecycleScope.launch(Dispatchers.IO) {
            val ok = file.exists() && runCatching { view.unserializeState(file.readBytes()) }.getOrDefault(false)
            toast(if (ok) "State loaded" else "Couldn't load state")
        }
    }

    private fun restart() {
        resumeFromMenu()
        retroView?.reset()
    }

    /** Makes controller key [physical] act as game button [button]. */
    private fun assignButton(button: Int, physical: Int) {
        val m = buttonMap.toMutableMap()
        m.entries.removeAll { it.value == button }
        if (physical == button) m.remove(physical) else m[physical] = button
        // The key's old job is now free; if [button]'s own key isn't mapped elsewhere it keeps working as itself.
        buttonMap = m
        prefs.buttonMap = m
        waitingFor = null
        Sfx.play(Sfx.Sound.SELECT)
    }

    /** The controller key that currently acts as [button], or null if none does. */
    private fun keyFor(button: Int): Int? =
        buttonMap.entries.firstOrNull { it.value == button }?.key
            ?: button.takeIf { it !in buttonMap }

    private fun applyFastForward(on: Boolean) {
        fastForward = on
        LibretroDroid.setFrameSpeed(if (on) 2 else 1)
    }

    private fun setControls(on: Boolean) {
        controlsVisible = on
        prefs.showControls = on
        padsView?.visibility = if (on) View.VISIBLE else View.GONE
    }

    override fun onPause() {
        super.onPause()
        val view = retroView ?: return
        if (!started) return
        reopenMenu = screen == Screen.Menu
        // Emulation is already paused here, so we read saves directly on this thread.
        runCatching { sramFile.apply { parentFile?.mkdirs() }.writeBytes(view.serializeSRAM(false)) }
        if (system.supportsStates) {
            runCatching { stateFile("auto").apply { parentFile?.mkdirs() }.writeBytes(view.serializeState(false)) }
        }
        if (reopenMenu) show(Screen.Playing)
    }

    override fun onResume() {
        super.onResume()
        if (reopenMenu) {
            reopenMenu = false
            lifecycleScope.launch {
                delay(300)
                openMenu()
            }
        }
    }

    // ---------- Overlay UI ----------

    @Composable
    private fun Overlay() {
        when (val s = screen) {
            is Screen.Loading -> StatusScreen(s.text, s.progress, null)
            is Screen.Error -> StatusScreen(null, null, s.message)
            Screen.Menu -> PauseMenu()
            Screen.Controls -> ControlsEditor()
            Screen.Buttons -> ButtonsScreen()
            Screen.Playing -> Unit
        }
    }

    @Composable
    private fun StatusScreen(status: String?, progress: Float?, error: String?) {
        GlowBackground(systemColor(system), Modifier.fillMaxSize()) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(32.dp)
                    .widthIn(max = 360.dp),
            ) {
                SystemBadge(system, 84.dp, filled = true)
                Spacer(Modifier.height(18.dp))
                SystemPill(system)
                Spacer(Modifier.height(12.dp))
                Text(
                    gameName,
                    style = GameType.hero,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(28.dp))
                if (error == null) {
                    val mod = Modifier
                        .width(220.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                    if (progress != null && progress >= 0f) {
                        LinearProgressIndicator(progress = { progress }, modifier = mod, color = systemTint(system), trackColor = Brand.SurfaceHighest)
                    } else {
                        LinearProgressIndicator(modifier = mod, color = systemTint(system), trackColor = Brand.SurfaceHighest)
                    }
                    Spacer(Modifier.height(14.dp))
                    val pct = if (progress != null && progress > 0f) "  ·  ${(progress * 100).toInt()}%" else ""
                    Text("${status ?: ""}$pct", style = MaterialTheme.typography.bodyMedium, color = Brand.TextDim)
                } else {
                    Text(error, style = MaterialTheme.typography.bodyMedium, color = Brand.TextDim, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(24.dp))
                    Button(onClick = { finish() }, shape = RoundedCornerShape(14.dp)) { Text("Back to library") }
                }
            }
        }
    }

    @Composable
    private fun PauseMenu() {
        val resumeFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            delay(50)
            if (InputMode.controller) runCatching { resumeFocus.requestFocus() }
        }
        LaunchedEffect(Unit) {
            Gamepad.unhandled.collect { if (it in Gamepad.navKeys) runCatching { resumeFocus.requestFocus() } }
        }

        val header: @Composable () -> Unit = {
            Row(Modifier.padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                SystemBadge(system, 48.dp, filled = true)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("Paused", style = GameType.eyebrow, color = Brand.Accent)
                    Text(gameName, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(system.label, style = MaterialTheme.typography.bodySmall, color = Brand.TextDim)
                }
            }
        }
        val actions: @Composable ColumnScope.() -> Unit = {
            GradientButton(
                "Resume",
                { resumeFromMenu() },
                modifier = Modifier
                    .padding(horizontal = 20.dp)
                    .focusRequester(resumeFocus)
                    .fillMaxWidth(),
                clickSound = false,
            )
            Spacer(Modifier.height(10.dp))
            if (system.supportsStates) {
                Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MenuTile("Save state", Modifier.weight(1f)) { saveState() }
                    MenuTile("Load state", Modifier.weight(1f), enabled = hasManualState) { loadState() }
                }
            }
        }
        val options: @Composable ColumnScope.() -> Unit = {
            ToggleRow("Fast-forward", "Run the game at double speed", fastForward) { applyFastForward(it) }
            ToggleRow("Touch controls", "Hide them when using a controller", controlsVisible) { setControls(it) }
            MenuRow("Customize touch controls", "Move and resize each button") {
                Sfx.play(Sfx.Sound.OPEN)
                show(Screen.Controls)
            }
            MenuRow("Controller buttons", "Choose what each button on your controller does") {
                Sfx.play(Sfx.Sound.OPEN)
                show(Screen.Buttons)
            }
            MenuRow("Restart game", "Start again from the beginning") { restart() }
        }
        val exit: @Composable () -> Unit = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .fillMaxWidth()
                    .menuClick({ finish() })
                    .padding(horizontal = 12.dp, vertical = 14.dp),
            ) {
                Icon(Icons.Filled.Close, contentDescription = null, tint = Brand.Danger, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("Exit game", style = MaterialTheme.typography.titleSmall, color = Brand.Danger)
                    Text("Your progress is saved automatically", style = MaterialTheme.typography.bodySmall, color = Brand.TextDim)
                }
            }
        }

        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.72f))
                .safeDrawingPadding(),
            contentAlignment = Alignment.Center,
        ) {
            // Landscape phones are short: lay the menu out in two columns so it all fits.
            val wide = maxWidth > maxHeight && maxHeight < 600.dp
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = Brand.Surface,
                tonalElevation = 0.dp,
                border = BorderStroke(1.dp, Brand.Outline),
                modifier = Modifier
                    .padding(if (wide) 12.dp else 20.dp)
                    .widthIn(max = if (wide) 780.dp else 400.dp)
                    .heightIn(max = maxHeight - 24.dp)
                    .fillMaxWidth(),
            ) {
                if (wide) {
                    Row(Modifier.padding(vertical = 16.dp)) {
                        Column(
                            Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState()),
                        ) {
                            header()
                            Spacer(Modifier.height(16.dp))
                            actions()
                            Spacer(Modifier.height(4.dp))
                            exit()
                        }
                        VerticalDivider(color = Brand.Outline)
                        Column(
                            Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState()),
                        ) { options() }
                    }
                } else {
                    Column(
                        Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = 20.dp),
                    ) {
                        header()
                        Spacer(Modifier.height(18.dp))
                        actions()
                        Spacer(Modifier.height(10.dp))
                        HorizontalDivider(color = Brand.Outline, modifier = Modifier.padding(vertical = 6.dp))
                        options()
                        HorizontalDivider(color = Brand.Outline, modifier = Modifier.padding(vertical = 6.dp))
                        exit()
                    }
                }
            }
        }
    }

    /** Move and resize the touch controls over the paused game. */
    @Composable
    private fun ControlsEditor() {
        TouchControlsEditor(
            layout = system.pad,
            prefs = prefs,
            onChanged = { padsVersion++ },
            onDone = {
                Sfx.play(Sfx.Sound.BACK)
                show(Screen.Menu)
            },
            backdrop = { Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f))) },
        )
    }

    private val mappable = listOf(
        KeyEvent.KEYCODE_BUTTON_A to "A",
        KeyEvent.KEYCODE_BUTTON_B to "B",
        KeyEvent.KEYCODE_BUTTON_X to "X",
        KeyEvent.KEYCODE_BUTTON_Y to "Y",
        KeyEvent.KEYCODE_BUTTON_L1 to "L",
        KeyEvent.KEYCODE_BUTTON_R1 to "R",
        KeyEvent.KEYCODE_BUTTON_L2 to "L2",
        KeyEvent.KEYCODE_BUTTON_R2 to "R2",
        KeyEvent.KEYCODE_BUTTON_SELECT to "Select",
        KeyEvent.KEYCODE_BUTTON_START to "Start",
        KeyEvent.KEYCODE_BUTTON_THUMBL to "L3 (left stick press)",
        KeyEvent.KEYCODE_BUTTON_THUMBR to "R3 (right stick press)",
        KeyEvent.KEYCODE_BUTTON_MODE to "Pause menu",
    )

    private fun keyName(code: Int): String =
        KeyEvent.keyCodeToString(code)
            .removePrefix("KEYCODE_")
            .removePrefix("BUTTON_")
            .replace("DPAD_", "D-pad ")
            .replace('_', ' ')
            .let { if (it.length <= 3) it else it.lowercase().replaceFirstChar { c -> c.uppercase() } }

    /** Controller remapping: tap a game button, then press the controller button you want for it. */
    @Composable
    private fun ButtonsScreen() {
        val firstFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            delay(50)
            if (InputMode.controller) runCatching { firstFocus.requestFocus() }
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.72f))
                .safeDrawingPadding()
                .padding(12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Brand.Surface,
                border = BorderStroke(1.dp, Brand.Outline),
                modifier = Modifier
                    .widthIn(max = 480.dp)
                    .fillMaxWidth(),
            ) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 16.dp)) {
                    Column(Modifier.padding(horizontal = 24.dp)) {
                        Text("Controller buttons", style = GameType.eyebrow, color = Brand.Accent)
                        Text(
                            if (waitingFor != null) "Press a button on your controller…"
                            else "Tap a game button, then press the controller button you want for it.",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (waitingFor != null) Brand.Accent else Brand.TextDim,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    mappable.forEachIndexed { i, (button, label) ->
                        val waiting = waitingFor == button
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .padding(horizontal = 12.dp)
                                .fillMaxWidth()
                                .then(if (i == 0) Modifier.focusRequester(firstFocus) else Modifier)
                                .menuClick({ waitingFor = if (waiting) null else button })
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Text(label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            val key = keyFor(button)
                            Text(
                                when {
                                    waiting -> "Press a button…"
                                    key == null -> "Not set"
                                    else -> keyName(key)
                                },
                                style = MaterialTheme.typography.labelLarge,
                                color = if (waiting) Brand.Accent else Brand.TextDim,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (waiting) Brand.Accent.copy(alpha = 0.15f) else Brand.SurfaceHigh)
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MenuTile("Reset all", Modifier.weight(1f)) {
                            buttonMap = emptyMap()
                            prefs.buttonMap = emptyMap()
                            waitingFor = null
                        }
                        GradientButton(
                            "Done",
                            {
                                waitingFor = null
                                Sfx.play(Sfx.Sound.BACK)
                                show(Screen.Menu)
                            },
                            modifier = Modifier.weight(1f),
                            compact = true,
                            clickSound = false,
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun MenuTile(label: String, modifier: Modifier, enabled: Boolean = true, onClick: () -> Unit) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Brand.SurfaceHigh,
            modifier = modifier,
        ) {
            Box(
                Modifier
                    .then(if (enabled) Modifier.menuClick(onClick, 16.dp) else Modifier)
                    .padding(vertical = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (enabled) Brand.Text else Brand.TextDim.copy(alpha = 0.5f),
                )
            }
        }
    }

    @Composable
    private fun MenuRow(title: String, subtitle: String, onClick: () -> Unit) {
        Column(
            Modifier
                .padding(horizontal = 12.dp)
                .fillMaxWidth()
                .menuClick(onClick)
                .padding(horizontal = 12.dp, vertical = 12.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Brand.TextDim)
        }
    }

    @Composable
    private fun ToggleRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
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
}
