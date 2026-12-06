package com.isaac.mimicam

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        setContent { MimiTheme { App() } }
    }
}

@Composable
fun App() {
    val ctx = LocalContext.current
    fun granted() = ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var hasCamera by remember { mutableStateOf(granted()) }
    var asked by rememberSaveable { mutableStateOf(false) }
    var screen by rememberSaveable { mutableStateOf("camera") }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        asked = true
        hasCamera = granted()
    }
    val permissions = buildList {
        add(Manifest.permission.CAMERA)
        if (Build.VERSION.SDK_INT <= 28) add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
    }.toTypedArray()

    if (!hasCamera) {
        WelcomeScreen(
            denied = asked,
            onAllow = { launcher.launch(permissions) },
            onSettings = {
                ctx.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            },
            onRecheck = { hasCamera = granted() },
        )
        return
    }

    when (screen) {
        "gallery" -> {
            BackHandler { screen = "camera" }
            GalleryScreen(onBack = { screen = "camera" })
        }
        else -> CameraScreen(onOpenGallery = { screen = "gallery" })
    }
}

@Composable
fun WelcomeScreen(denied: Boolean, onAllow: () -> Unit, onSettings: () -> Unit, onRecheck: () -> Unit) {
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        onRecheck()
        onPauseOrDispose { }
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(PinkBg, PinkSoft)))
            .systemBarsPadding()
            .padding(24.dp),
    ) {
        Column(
            Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Canvas(Modifier.size(280.dp, 210.dp)) {
                drawIntoCanvas {
                    val c = it.nativeCanvas
                    val w = size.width
                    val h = size.height
                    Cuties.drawMimi(c, w * 0.3f, h * 0.64f, w * 0.36f)
                    Cuties.drawNyx(c, w * 0.72f, h * 0.66f, w * 0.28f)
                    Cuties.drawHeart(c, w * 0.52f, h * 0.18f, w * 0.1f)
                    Cuties.drawHeart(c, w * 0.08f, h * 0.3f, w * 0.06f, 0xFFFF9CC7.toInt())
                    Cuties.drawSparkle(c, w * 0.9f, h * 0.2f, w * 0.04f, 0xFFFF7EB6.toInt())
                    Cuties.drawSparkle(c, w * 0.62f, h * 0.06f, w * 0.025f, 0xFFB57BEA.toInt())
                }
            }
            Text("Mimi Cam", fontSize = 44.sp, fontWeight = FontWeight.Black, color = Pink)
            Text(
                "Cute film filters, light leaks, date stamps & frames.\nEvery filter is free, always ♡",
                color = Plum,
                textAlign = TextAlign.Center,
                fontSize = 15.sp,
            )
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onAllow,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(containerColor = Pink),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 32.dp, vertical = 14.dp),
            ) {
                Text("Let's take cute pics!", fontSize = 17.sp, fontWeight = FontWeight.Bold)
            }
            if (denied) {
                Text(
                    "Mimi needs the camera to take photos. If the button does nothing, allow Camera in settings.",
                    color = Plum.copy(alpha = 0.75f),
                    textAlign = TextAlign.Center,
                    fontSize = 13.sp,
                )
                TextButton(onClick = onSettings) { Text("Open settings", color = PinkDeep, fontWeight = FontWeight.Bold) }
            }
        }
    }
}
