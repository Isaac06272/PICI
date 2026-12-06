package com.isaac.mimicam

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.view.View
import android.widget.Toast
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private suspend fun Context.cameraProvider(): ProcessCameraProvider = suspendCancellableCoroutine { cont ->
    val future = ProcessCameraProvider.getInstance(this)
    future.addListener({
        try {
            cont.resume(future.get())
        } catch (e: Exception) {
            cont.resumeWithException(e)
        }
    }, ContextCompat.getMainExecutor(this))
}

private val ratio43 = ResolutionSelector.Builder()
    .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
    .build()

@Composable
fun CameraScreen(onOpenGallery: () -> Unit) {
    val ctx = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var filterIndex by rememberSaveable { mutableIntStateOf(1) }
    var lensFacing by rememberSaveable { mutableIntStateOf(CameraSelector.LENS_FACING_BACK) }
    var flashMode by rememberSaveable { mutableIntStateOf(0) } // 0 off, 1 on, 2 auto
    var timer by rememberSaveable { mutableIntStateOf(0) }
    var dateStamp by rememberSaveable { mutableStateOf(true) }
    var frame by rememberSaveable { mutableIntStateOf(Frames.NONE) }

    var countdown by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var lastThumb by remember { mutableStateOf<Bitmap?>(null) }
    var focusPoint by remember { mutableStateOf<Offset?>(null) }
    val whiteFlash = remember { Animatable(0f) }
    val focusAnim = remember { Animatable(0f) }

    val filter = Filters.all[filterIndex]

    val previewView = remember {
        PreviewView(ctx).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }
    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .setResolutionSelector(ratio43)
            .build()
    }
    var camera by remember { mutableStateOf<Camera?>(null) }

    LaunchedEffect(lensFacing) {
        try {
            val provider = ctx.cameraProvider()
            val preview = Preview.Builder().setResolutionSelector(ratio43).build()
            preview.setSurfaceProvider(previewView.surfaceProvider)
            val selector = CameraSelector.Builder().requireLensFacing(lensFacing).build()
            provider.unbindAll()
            camera = provider.bindToLifecycle(lifecycleOwner, selector, preview, imageCapture)
        } catch (e: Exception) {
            camera = null
            Toast.makeText(ctx, "Couldn't open this camera", Toast.LENGTH_SHORT).show()
            if (lensFacing == CameraSelector.LENS_FACING_FRONT) lensFacing = CameraSelector.LENS_FACING_BACK
        }
    }

    LaunchedEffect(flashMode) {
        imageCapture.flashMode = when (flashMode) {
            1 -> ImageCapture.FLASH_MODE_ON
            2 -> ImageCapture.FLASH_MODE_AUTO
            else -> ImageCapture.FLASH_MODE_OFF
        }
    }

    // Live filter: tint the preview's hardware layer with the filter's colour matrix.
    LaunchedEffect(filterIndex) {
        val paint = Paint().apply { colorFilter = ColorMatrixColorFilter(filter.matrix) }
        previewView.setLayerType(View.LAYER_TYPE_HARDWARE, paint)
    }

    LaunchedEffect(Unit) {
        lastThumb = withContext(Dispatchers.IO) {
            Photos.list(ctx).firstOrNull()?.let { Photos.load(ctx, it, 240) }
        }
    }

    fun shoot() {
        if (busy) return
        busy = true
        scope.launch {
            try {
                for (i in timer downTo 1) {
                    countdown = i
                    delay(1000)
                }
                countdown = 0
                launch {
                    whiteFlash.snapTo(0.9f)
                    whiteFlash.animateTo(0f, tween(380))
                }
                val raw = Photos.capture(imageCapture)
                val mirror = lensFacing == CameraSelector.LENS_FACING_FRONT
                val thumb = withContext(Dispatchers.Default) {
                    val out = Fx.render(raw, filter, dateStamp, frame, mirror)
                    raw.recycle()
                    Photos.save(ctx, out) ?: throw IllegalStateException("save failed")
                    val k = 240f / maxOf(out.width, out.height)
                    Bitmap.createScaledBitmap(out, (out.width * k).toInt(), (out.height * k).toInt(), true)
                        .also { out.recycle() }
                }
                lastThumb = thumb
                Toast.makeText(ctx, "Saved ♡", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                countdown = 0
                Toast.makeText(ctx, "Oops, that photo didn't save", Toast.LENGTH_SHORT).show()
            } finally {
                busy = false
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(PinkBg, PinkSoft)))
            .systemBarsPadding(),
    ) {
        // Title
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 18.dp, top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Canvas(Modifier.size(34.dp)) {
                drawIntoCanvas { Cuties.drawMimi(it.nativeCanvas, size.width * 0.5f, size.height * 0.68f, size.width * 0.62f) }
            }
            Spacer(Modifier.width(6.dp))
            Text("Mimi Cam", fontSize = 24.sp, fontWeight = FontWeight.Black, color = Pink)
            Spacer(Modifier.weight(1f))
            Text("all filters free ♡", fontSize = 12.sp, color = Plum.copy(alpha = 0.6f), fontWeight = FontWeight.SemiBold)
        }

        // Quick settings
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Pill("⚡ " + listOf("Off", "On", "Auto")[flashMode], flashMode != 0) { flashMode = (flashMode + 1) % 3 }
            Pill("⏱ " + if (timer == 0) "Off" else "${timer}s", timer != 0) {
                timer = when (timer) { 0 -> 3; 3 -> 10; else -> 0 }
            }
            Pill("📅 Date", dateStamp) { dateStamp = !dateStamp }
            Pill("🖼 " + Frames.names[frame], frame != Frames.NONE) { frame = (frame + 1) % Frames.names.size }
        }

        // Viewfinder
        Box(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.aspectRatio(3f / 4f)) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(28.dp))
                        .border(4.dp, Color.White, RoundedCornerShape(28.dp))
                        .background(Plum),
                ) {
                    AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())

                    Canvas(
                        Modifier
                            .fillMaxSize()
                            .pointerInput(camera) {
                                detectTransformGestures { _, _, zoom, _ ->
                                    val cam = camera ?: return@detectTransformGestures
                                    val state = cam.cameraInfo.zoomState.value
                                    val now = state?.zoomRatio ?: 1f
                                    val next = (now * zoom).coerceIn(state?.minZoomRatio ?: 1f, state?.maxZoomRatio ?: 1f)
                                    cam.cameraControl.setZoomRatio(next)
                                }
                            }
                            .pointerInput(camera) {
                                detectTapGestures(
                                    onDoubleTap = {
                                        lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK)
                                            CameraSelector.LENS_FACING_FRONT else CameraSelector.LENS_FACING_BACK
                                    },
                                    onTap = { pos ->
                                        val cam = camera ?: return@detectTapGestures
                                        val point = previewView.meteringPointFactory.createPoint(pos.x, pos.y)
                                        cam.cameraControl.startFocusAndMetering(FocusMeteringAction.Builder(point).build())
                                        focusPoint = pos
                                        scope.launch {
                                            focusAnim.snapTo(1f)
                                            delay(500)
                                            focusAnim.animateTo(0f, tween(400))
                                        }
                                    },
                                )
                            },
                    ) {
                        drawIntoCanvas {
                            Fx.drawOverlays(it.nativeCanvas, size.width, size.height, filter, dateStamp, frame == Frames.CUTIES)
                        }
                        val fp = focusPoint
                        if (fp != null && focusAnim.value > 0f) {
                            drawCircle(
                                Color.White.copy(alpha = focusAnim.value),
                                radius = 34.dp.toPx() * (1.3f - 0.3f * focusAnim.value),
                                center = fp,
                                style = Stroke(width = 2.5.dp.toPx()),
                            )
                        }
                        if (whiteFlash.value > 0f) drawRect(Color.White.copy(alpha = whiteFlash.value))
                    }

                    if (countdown > 0) {
                        Text(
                            countdown.toString(),
                            modifier = Modifier.align(Alignment.Center),
                            fontSize = 110.sp,
                            fontWeight = FontWeight.Black,
                            color = Color.White,
                            style = TextStyle(shadow = Shadow(PinkDeep, Offset(0f, 6f), 18f)),
                        )
                    }

                    // Filter name tag
                    Text(
                        "${filter.emoji} ${filter.name}",
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(14.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.85f))
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                        color = PinkDeep,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                    )
                }

                // Nyx peeking over the top-right corner of the viewfinder
                Canvas(
                    Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 4.dp, y = (-26).dp)
                        .size(76.dp, 60.dp),
                ) {
                    drawIntoCanvas { Cuties.drawNyx(it.nativeCanvas, size.width * 0.5f, size.height * 0.62f, size.width * 0.5f) }
                }
            }
        }

        // Filter carousel
        val listState = rememberLazyListState()
        LaunchedEffect(filterIndex) {
            listState.animateScrollToItem((filterIndex - 2).coerceAtLeast(0))
        }
        LazyRow(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            itemsIndexed(Filters.all) { i, f ->
                FilterBubble(f, i == filterIndex) { filterIndex = i }
            }
        }

        // Shutter row
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 28.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(
                Modifier
                    .size(58.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White)
                    .border(3.dp, Color.White, RoundedCornerShape(16.dp))
                    .clickable(onClick = onOpenGallery),
                contentAlignment = Alignment.Center,
            ) {
                val t = lastThumb
                if (t != null) {
                    Image(
                        t.asImageBitmap(),
                        contentDescription = "Gallery",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(13.dp)),
                    )
                } else {
                    Text("🖼", fontSize = 24.sp)
                }
            }

            val pressScale by animateFloatAsState(if (busy) 0.88f else 1f, label = "shutter")
            Box(
                Modifier
                    .size(84.dp)
                    .scale(pressScale)
                    .clip(CircleShape)
                    .background(Color.White)
                    .clickable { shoot() },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(66.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(Color(0xFFFF8FC0), Pink, PinkDeep))),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("♥", fontSize = 30.sp, color = Color.White)
                }
            }

            Box(
                Modifier
                    .size(58.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .clickable {
                        lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK)
                            CameraSelector.LENS_FACING_FRONT else CameraSelector.LENS_FACING_BACK
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text("🔄", fontSize = 26.sp)
            }
        }
    }
}

@Composable
private fun Pill(text: String, active: Boolean, onClick: () -> Unit) {
    Text(
        text,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (active) Pink else Color.White)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        color = if (active) Color.White else Plum,
        fontWeight = FontWeight.Bold,
        fontSize = 13.sp,
    )
}

@Composable
private fun FilterBubble(f: CamFilter, selected: Boolean, onClick: () -> Unit) {
    Column(
        Modifier
            .width(68.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(if (selected) 56.dp else 50.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(Color(f.swatch.first), Color(f.swatch.second))))
                .border(if (selected) 3.dp else 2.dp, if (selected) Pink else Color.White, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(f.emoji, fontSize = 22.sp)
        }
        Spacer(Modifier.height(4.dp))
        Text(
            f.name,
            fontSize = 11.sp,
            color = if (selected) PinkDeep else Plum,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}
