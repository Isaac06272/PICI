package com.isaac.mimicam

import android.app.RecoverableSecurityException
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun GalleryScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var photos by remember { mutableStateOf<List<Uri>?>(null) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var openIndex by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(refreshKey) {
        photos = withContext(Dispatchers.IO) { Photos.list(ctx) }
    }

    val deleteLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        refreshKey++
    }

    fun delete(uri: Uri) {
        try {
            ctx.contentResolver.delete(uri, null, null)
            refreshKey++
        } catch (e: SecurityException) {
            val sender = when {
                Build.VERSION.SDK_INT >= 30 ->
                    MediaStore.createDeleteRequest(ctx.contentResolver, listOf(uri)).intentSender
                Build.VERSION.SDK_INT == 29 && e is RecoverableSecurityException ->
                    e.userAction.actionIntent.intentSender
                else -> null
            }
            if (sender != null) deleteLauncher.launch(IntentSenderRequest.Builder(sender).build())
        }
    }

    fun share(uri: Uri) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/jpeg"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(send, "Share your cute pic"))
    }

    val list = photos
    val index = openIndex
    if (list != null && index != null && list.isNotEmpty()) {
        BackHandler { openIndex = null }
        Viewer(
            photos = list,
            start = index.coerceIn(0, list.lastIndex),
            onClose = { openIndex = null },
            onShare = ::share,
            onDelete = { uri ->
                delete(uri)
                if (list.size <= 1) openIndex = null
            },
        )
        return
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(PinkBg, PinkSoft)))
            .systemBarsPadding(),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RoundButton("←", onBack)
            Spacer(Modifier.width(12.dp))
            Column {
                Text("My cute photos", fontSize = 22.sp, fontWeight = FontWeight.Black, color = Pink)
                Text(
                    if (list == null) "" else "${list.size} photo" + if (list.size == 1) "" else "s",
                    fontSize = 12.sp,
                    color = Plum.copy(alpha = 0.6f),
                )
            }
        }

        when {
            list == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Pink)
            }
            list.isEmpty() -> Column(
                Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Canvas(Modifier.size(160.dp, 130.dp)) {
                    drawIntoCanvas { Cuties.drawNyx(it.nativeCanvas, size.width * 0.5f, size.height * 0.62f, size.width * 0.5f) }
                }
                Text("No photos yet!", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Plum)
                Text("Go snap something cute ♡", color = Plum.copy(alpha = 0.7f))
            }
            else -> LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                contentPadding = PaddingValues(10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                itemsIndexed(list, key = { _, u -> u.toString() }) { i, uri ->
                    val thumb by produceState<Bitmap?>(null, uri) {
                        value = withContext(Dispatchers.IO) { Photos.load(ctx, uri, 360) }
                    }
                    Box(
                        Modifier
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White)
                            .clickable { openIndex = i },
                    ) {
                        thumb?.let {
                            Image(it.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Viewer(
    photos: List<Uri>,
    start: Int,
    onClose: () -> Unit,
    onShare: (Uri) -> Unit,
    onDelete: (Uri) -> Unit,
) {
    val ctx = LocalContext.current
    val pager = rememberPagerState(initialPage = start) { photos.size }
    Column(
        Modifier
            .fillMaxSize()
            .background(Plum)
            .systemBarsPadding(),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RoundButton("✕", onClose)
            Spacer(Modifier.weight(1f))
            Text("${pager.currentPage + 1} / ${photos.size}", color = Color.White, fontWeight = FontWeight.Bold)
        }
        HorizontalPager(state = pager, modifier = Modifier.weight(1f).fillMaxWidth()) { page ->
            val uri = photos[page]
            val bmp by produceState<Bitmap?>(null, uri) {
                value = withContext(Dispatchers.IO) { Photos.load(ctx, uri, 2048) }
            }
            Box(Modifier.fillMaxSize().padding(8.dp), contentAlignment = Alignment.Center) {
                val b = bmp
                if (b == null) {
                    CircularProgressIndicator(color = Pink)
                } else {
                    Image(
                        b.asImageBitmap(),
                        null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)),
                    )
                }
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ActionButton("Share ♡", Pink, Modifier.weight(1f)) {
                photos.getOrNull(pager.currentPage)?.let(onShare)
            }
            ActionButton("Delete", Color.White.copy(alpha = 0.18f), Modifier.weight(1f)) {
                photos.getOrNull(pager.currentPage)?.let(onDelete)
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun RoundButton(label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(Color.White)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = 20.sp, color = PinkDeep, fontWeight = FontWeight.Black)
    }
}

@Composable
private fun ActionButton(label: String, bg: Color, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .height(52.dp)
            .clip(RoundedCornerShape(50))
            .background(bg)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
    }
}
