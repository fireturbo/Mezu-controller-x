package com.example.ui.screens

import android.app.Activity
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.NavigateBefore
import androidx.compose.material.icons.automirrored.rounded.NavigateNext
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.TextDecrease
import androidx.compose.material.icons.rounded.TextIncrease
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.SubcomposeAsyncImage
import com.example.files.MediaCategory
import com.example.files.RemoteFileItem
import com.example.files.formatFileSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun MediaViewerScreen(
    item: RemoteFileItem,
    downloadUrl: String,
    onDownload: () -> Unit,
    onCacheFile: suspend (RemoteFileItem) -> Result<File>,
    onReadText: suspend (RemoteFileItem) -> Result<Pair<String, Boolean>>,
    onOpenExternal: (File, String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var isFullscreen by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val activity = context as? Activity

    BackHandler {
        if (isFullscreen) isFullscreen = false else onClose()
    }

    DisposableEffect(isFullscreen) {
        if (item.mediaCategory == MediaCategory.VIDEO && activity != null) {
            activity.requestedOrientation = if (isFullscreen) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            } else {
                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
        onDispose {
            if (item.mediaCategory == MediaCategory.VIDEO && activity != null) {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }

    Column(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        if (!isFullscreen) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onClose, modifier = Modifier.testTag("viewer_back_button")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "رجوع")
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.name,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = formatFileSize(item.size),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = onDownload, modifier = Modifier.testTag("viewer_download_button")) {
                        Icon(
                            Icons.Rounded.Download,
                            contentDescription = "حفظ في التنزيلات",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (item.mediaCategory) {
                MediaCategory.VIDEO, MediaCategory.AUDIO -> ExoMediaPlayerContent(
                    item = item,
                    url = downloadUrl,
                    isFullscreen = isFullscreen,
                    onToggleFullscreen = { isFullscreen = !isFullscreen },
                )

                MediaCategory.IMAGE -> ZoomableImageContent(
                    url = downloadUrl,
                    fileName = item.name,
                )

                MediaCategory.PDF -> PdfViewerContent(
                    item = item,
                    onCacheFile = onCacheFile,
                    onOpenExternal = onOpenExternal,
                )

                MediaCategory.TEXT -> TextReaderContent(
                    item = item,
                    onReadText = onReadText,
                )

                MediaCategory.EPUB, MediaCategory.OTHER -> ExternalBookOrFileContent(
                    item = item,
                    onCacheFile = onCacheFile,
                    onOpenExternal = onOpenExternal,
                    onDownload = onDownload,
                )
            }
        }
    }
}

@Composable
private fun ExoMediaPlayerContent(
    item: RemoteFileItem,
    url: String,
    isFullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
) {
    val context = LocalContext.current
    var isPlaying by remember { mutableStateOf(false) }
    var playbackError by remember { mutableStateOf<String?>(null) }

    val player = remember(url) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(url))
            prepare()
            playWhenReady = true
        }
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlayerError(error: PlaybackException) {
                playbackError = "تعذر تشغيل الملف. تحقق من اتصال USB أو قد يكون التنسيق غير مدعوم."
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (playbackError != null) {
            ViewerErrorState(message = playbackError ?: "")
            return@Column
        }

        if (item.mediaCategory == MediaCategory.AUDIO) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.AudioFile,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(92.dp),
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = item.name,
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    this.player = player
                    useController = true
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                }
            },
            update = { it.player = player },
            modifier = if (item.mediaCategory == MediaCategory.AUDIO) {
                Modifier.fillMaxWidth().height(96.dp)
            } else {
                Modifier.fillMaxWidth().weight(1f)
            },
        )

        // Quick transport controls
        Surface(
            color = Color(0xFF0E131B),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { player.seekTo((player.currentPosition - 10_000L).coerceAtLeast(0L)) }) {
                    Icon(Icons.Rounded.Replay10, contentDescription = "ترجيع 10 ثوانٍ", tint = Color.White)
                }
                IconButton(
                    onClick = { if (player.isPlaying) player.pause() else player.play() },
                    modifier = Modifier.testTag("viewer_play_pause"),
                ) {
                    Icon(
                        if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) "إيقاف مؤقت" else "تشغيل",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(32.dp),
                    )
                }
                IconButton(onClick = { player.seekTo(player.currentPosition + 10_000L) }) {
                    Icon(Icons.Rounded.Forward10, contentDescription = "تقديم 10 ثوانٍ", tint = Color.White)
                }
                if (item.mediaCategory == MediaCategory.VIDEO) {
                    IconButton(onClick = onToggleFullscreen, modifier = Modifier.testTag("viewer_fullscreen_toggle")) {
                        Icon(
                            if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                            contentDescription = if (isFullscreen) "إنهاء ملء الشاشة" else "ملء الشاشة",
                            tint = Color.White,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ZoomableImageContent(url: String, fileName: String) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = {
                    if (scale > 1.1f) {
                        scale = 1f
                        offset = Offset.Zero
                    } else {
                        scale = 2.5f
                    }
                })
            }
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val next = (scale * zoom).coerceIn(1f, 5f)
                    scale = next
                    offset = if (next > 1f) offset + pan else Offset.Zero
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        SubcomposeAsyncImage(
            model = url,
            contentDescription = fileName,
            contentScale = ContentScale.Fit,
            loading = {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            },
            error = {
                ViewerErrorState("تعذر تحميل الصورة عبر كابل USB.")
            },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offset.x,
                    translationY = offset.y,
                ),
        )
    }
}

@Composable
private fun PdfViewerContent(
    item: RemoteFileItem,
    onCacheFile: suspend (RemoteFileItem) -> Result<File>,
    onOpenExternal: (File, String) -> Unit,
) {
    var loading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var cachedFile by remember { mutableStateOf<File?>(null) }
    var pageIndex by remember { mutableIntStateOf(0) }
    var pageCount by remember { mutableIntStateOf(0) }
    var pageBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var renderer by remember { mutableStateOf<PdfRenderer?>(null) }
    var fd by remember { mutableStateOf<ParcelFileDescriptor?>(null) }

    LaunchedEffect(item.path) {
        loading = true
        errorMsg = null
        val res = onCacheFile(item)
        res.onSuccess { file ->
            cachedFile = file
            val openRes = withContext(Dispatchers.IO) {
                runCatching {
                    val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                    val pdf = PdfRenderer(pfd)
                    pfd to pdf
                }
            }
            openRes.onSuccess { (pfd, pdf) ->
                fd = pfd
                renderer = pdf
                pageCount = pdf.pageCount
                pageIndex = 0
                loading = false
            }.onFailure {
                errorMsg = "تعذر فتح ملف PDF داخل التطبيق."
                loading = false
            }
        }.onFailure { err ->
            errorMsg = err.message ?: "تعذر تنزيل ملف PDF."
            loading = false
        }
    }

    LaunchedEffect(renderer, pageIndex) {
        val pdf = renderer ?: return@LaunchedEffect
        if (pageCount <= 0) return@LaunchedEffect
        val bmp = withContext(Dispatchers.IO) {
            runCatching {
                pdf.openPage(pageIndex.coerceIn(0, pageCount - 1)).use { page ->
                    val w = (page.width * 2).coerceAtMost(2000)
                    val h = (page.height * 2).coerceAtMost(2800)
                    Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bitmap ->
                        bitmap.eraseColor(android.graphics.Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    }
                }
            }.getOrNull()
        }
        pageBitmap = bmp
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { renderer?.close() }
            runCatching { fd?.close() }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        when {
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    CircularProgressIndicator()
                    Text("جارٍ تجهيز ملف PDF...", style = MaterialTheme.typography.bodyMedium)
                }
            }

            errorMsg != null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ViewerErrorState(errorMsg ?: "")
                    cachedFile?.let { f ->
                        OutlinedButton(onClick = { onOpenExternal(f, "application/pdf") }) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("فتح بتطبيق خارجي")
                        }
                    }
                }
            }

            else -> {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                        .verticalScroll(rememberScrollState()),
                    contentAlignment = Alignment.Center,
                ) {
                    pageBitmap?.let { bmp ->
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "صفحة ${pageIndex + 1}",
                            contentScale = ContentScale.FillWidth,
                            modifier = Modifier.fillMaxWidth().padding(8.dp),
                        )
                    } ?: CircularProgressIndicator()
                }
                Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = { if (pageIndex > 0) pageIndex-- },
                            enabled = pageIndex > 0,
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.NavigateNext, contentDescription = "الصفحة السابقة")
                        }
                        Text(
                            text = "صفحة ${pageIndex + 1} من $pageCount",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        IconButton(
                            onClick = { if (pageIndex < pageCount - 1) pageIndex++ },
                            enabled = pageIndex < pageCount - 1,
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.NavigateBefore, contentDescription = "الصفحة التالية")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TextReaderContent(
    item: RemoteFileItem,
    onReadText: suspend (RemoteFileItem) -> Result<Pair<String, Boolean>>,
) {
    var loading by remember { mutableStateOf(true) }
    var text by remember { mutableStateOf("") }
    var truncated by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var fontSize by remember { mutableFloatStateOf(15f) }

    LaunchedEffect(item.path) {
        loading = true
        onReadText(item)
            .onSuccess { (content, isTrunc) ->
                text = content
                truncated = isTrunc
                loading = false
            }
            .onFailure { err ->
                errorMsg = err.message ?: "تعذر قراءة الملف النصي."
                loading = false
            }
    }

    when {
        loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }

        errorMsg != null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            ViewerErrorState(errorMsg ?: "")
        }

        else -> Column(modifier = Modifier.fillMaxSize()) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (truncated) "عُرض أول 2 ميجابايت فقط" else "قارئ النصوص",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row {
                        IconButton(onClick = { fontSize = (fontSize - 1.5f).coerceAtLeast(11f) }) {
                            Icon(Icons.Rounded.TextDecrease, contentDescription = "تصغير الخط")
                        }
                        IconButton(onClick = { fontSize = (fontSize + 1.5f).coerceAtMost(28f) }) {
                            Icon(Icons.Rounded.TextIncrease, contentDescription = "تكبير الخط")
                        }
                    }
                }
            }
            SelectionContainer(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                Text(
                    text = text,
                    fontSize = fontSize.sp,
                    lineHeight = (fontSize * 1.55f).sp,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                )
            }
        }
    }
}

@Composable
private fun ExternalBookOrFileContent(
    item: RemoteFileItem,
    onCacheFile: suspend (RemoteFileItem) -> Result<File>,
    onOpenExternal: (File, String) -> Unit,
    onDownload: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var preparing by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    val isEpub = item.mediaCategory == MediaCategory.EPUB

    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.MenuBook,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(56.dp),
                )
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = if (isEpub) {
                        "سيتم تجهيز كتاب EPUB وفتحه بتطبيق القراءة المفضّل على هاتفك."
                    } else {
                        "هذا النوع غير مدعوم للعرض المباشر داخل التطبيق. يمكنك فتحه بتطبيق خارجي أو حفظه في التنزيلات."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                err?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                }
                if (preparing) {
                    CircularProgressIndicator()
                } else {
                    Button(
                        onClick = {
                            preparing = true
                            err = null
                            scope.launch {
                                onCacheFile(item)
                                    .onSuccess { f ->
                                        preparing = false
                                        onOpenExternal(f, item.mimeType)
                                    }
                                    .onFailure { e ->
                                        preparing = false
                                        err = e.message ?: "تعذر تجهيز الملف."
                                    }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("فتح بتطبيق خارجي")
                    }
                    OutlinedButton(
                        onClick = onDownload,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("حفظ في التنزيلات")
                    }
                }
            }
        }
    }
}

@Composable
private fun ViewerErrorState(message: String) {
    Column(
        modifier = Modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(44.dp))
        Text(
            text = message,
            color = MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
    }
}
