package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.downloads.AnalyzedVideoInfo
import com.example.downloads.DownloadFormatOption
import com.example.downloads.DownloadRecordEntity
import com.example.downloads.DownloadTaskItem
import com.example.downloads.DownloadTaskStatus
import com.example.downloads.DownloadsViewModel
import com.example.downloads.formatDownloadBytes
import com.example.downloads.formatDuration
import com.example.downloads.formatEtaAr
import com.example.ui.theme.LocalDesignTokens
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DownloadsScreen(
    viewModel: DownloadsViewModel,
    onBack: () -> Unit,
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val tokens = LocalDesignTokens.current
    val cardShape = RoundedCornerShape(tokens.cornerRadiusDp.dp)
    val border = tokens.borderWidthDp.dp
    val dateFmt = remember { SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.getDefault()) }

    var selectedTab by remember { mutableIntStateOf(0) } // 0 = التحميلات, 1 = السجل
    var pendingDownloadAction by remember { mutableStateOf(false) }

    val legacyWriteLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted && pendingDownloadAction) {
            pendingDownloadAction = false
            viewModel.startSelectedDownload()
        } else if (!granted) {
            pendingDownloadAction = false
            onNotify("يلزم إذن التخزين على أندرويد 9 فأقدم لحفظ الفيديو في Downloads/MezuControllerX.")
        }
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        // Proceed with download regardless so background service works even if user declines notification
        if (pendingDownloadAction) {
            pendingDownloadAction = false
            viewModel.startSelectedDownload()
        }
    }

    fun triggerDownloadWithPermissions() {
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                pendingDownloadAction = true
                legacyWriteLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                return
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val notifGranted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!notifGranted) {
                pendingDownloadAction = true
                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        viewModel.startSelectedDownload()
    }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage ?: return@LaunchedEffect
        onNotify(msg)
        viewModel.consumeStatusMessage()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        // Top header with yt-dlp updater action
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("downloads_back_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = "رجوع",
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "التحميلات",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                    )
                    Text(
                        text = "الحفظ في Downloads/MezuControllerX",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                if (state.isUpdatingYtDlp) {
                    Box(
                        modifier = Modifier.size(48.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                        )
                    }
                } else {
                    TextButton(
                        onClick = viewModel::updateYtDlp,
                        modifier = Modifier.testTag("downloads_update_ytdlp_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SystemUpdateAlt,
                            contentDescription = "تحديث yt-dlp",
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("تحديث yt-dlp")
                    }
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        // Sub-tabs: Downloader & Queue / Saved History
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                leadingIcon = {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                },
                label = {
                    val badge = if (state.activeCount > 0) " (${state.activeCount})" else ""
                    Text("التحميل$badge")
                },
                modifier = Modifier.testTag("downloads_tab_active"),
            )
            FilterChip(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                leadingIcon = {
                    Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(18.dp))
                },
                label = {
                    val count = if (state.history.isNotEmpty()) " (${state.history.size})" else ""
                    Text("السجل$count")
                },
                modifier = Modifier.testTag("downloads_tab_history"),
            )
        }

        if (selectedTab == 0) {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // URL Input + Paste + Analyze
                item {
                    Surface(
                        shape = cardShape,
                        color = MaterialTheme.colorScheme.surface,
                        border = if (border > 0.dp) BorderStroke(border, MaterialTheme.colorScheme.outlineVariant) else null,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedTextField(
                                value = state.urlInput,
                                onValueChange = viewModel::onUrlChanged,
                                label = { Text("رابط الفيديو") },
                                placeholder = { Text("https://...") },
                                singleLine = true,
                                trailingIcon = {
                                    if (state.urlInput.isNotEmpty()) {
                                        IconButton(onClick = { viewModel.onUrlChanged("") }) {
                                            Icon(Icons.Rounded.Close, contentDescription = "مسح الرابط")
                                        }
                                    } else {
                                        IconButton(
                                            onClick = {
                                                val pasted = clipboard.getText()?.text?.trim().orEmpty()
                                                if (pasted.isNotEmpty()) {
                                                    viewModel.onUrlChanged(pasted)
                                                } else {
                                                    onNotify("الحافظة فارغة.")
                                                }
                                            },
                                            modifier = Modifier.testTag("downloads_paste_button"),
                                        ) {
                                            Icon(Icons.Rounded.ContentPaste, contentDescription = "لصق الرابط")
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("downloads_url_input"),
                            )

                            Button(
                                onClick = { viewModel.analyzeUrl() },
                                enabled = !state.isAnalyzing,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("downloads_analyze_button"),
                            ) {
                                if (state.isAnalyzing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text("جارٍ التحليل...")
                                } else {
                                    Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("تحليل")
                                }
                            }

                            state.analyzeError?.let { err ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ErrorOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = err,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        }
                    }
                }

                // Analyzed Video Preview + Quality Picker
                val video = state.analyzedVideo
                if (video != null) {
                    item {
                        AnalyzedVideoCard(
                            video = video,
                            selectedFormatId = state.selectedFormat?.id,
                            onSelectFormat = viewModel::selectFormat,
                            onStartDownload = ::triggerDownloadWithPermissions,
                            cardShape = cardShape,
                            border = border,
                        )
                    }
                }

                // Active / Recent Downloads List
                if (state.tasks.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "قائمة التحميلات",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            )
                            if (state.tasks.any { !it.isActive }) {
                                TextButton(onClick = viewModel::clearFinishedTasks) {
                                    Text("مسح المنتهية")
                                }
                            }
                        }
                    }
                    items(state.tasks, key = { it.id }) { task ->
                        DownloadTaskCard(
                            task = task,
                            onCancel = { viewModel.cancelTask(task.id) },
                            onRetry = { viewModel.retryTask(task.id) },
                            onRemove = { viewModel.removeTask(task.id) },
                            onOpen = {
                                task.savedUriString?.let { uri -> viewModel.openMedia(uri, task.extension) }
                            },
                            onShare = {
                                task.savedUriString?.let { uri -> viewModel.shareMedia(uri, task.extension, task.title) }
                            },
                            cardShape = cardShape,
                            border = border,
                        )
                    }
                } else if (video == null) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "ألصق رابط فيديو واضغط «تحليل» لاختيار الجودة وبدء التحميل.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        } else {
            // History tab
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (state.history.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "لا توجد ملفات محفوظة في السجل بعد.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                } else {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "الملفات المحفوظة (${state.history.size})",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            )
                            TextButton(onClick = viewModel::clearHistory) {
                                Text("مسح السجل")
                            }
                        }
                    }
                    items(state.history, key = { it.id }) { record ->
                        HistoryRecordCard(
                            record = record,
                            dateText = dateFmt.format(Date(record.downloadedAt)),
                            onOpen = { viewModel.openMedia(record.savedUriString, record.extension) },
                            onShare = { viewModel.shareMedia(record.savedUriString, record.extension, record.title) },
                            onDelete = { viewModel.deleteHistoryRecord(record.id) },
                            cardShape = cardShape,
                            border = border,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AnalyzedVideoCard(
    video: AnalyzedVideoInfo,
    selectedFormatId: String?,
    onSelectFormat: (String) -> Unit,
    onStartDownload: () -> Unit,
    cardShape: RoundedCornerShape,
    border: androidx.compose.ui.unit.Dp,
) {
    Surface(
        shape = cardShape,
        color = MaterialTheme.colorScheme.surface,
        border = if (border > 0.dp) BorderStroke(border, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)) else null,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                if (!video.thumbnailUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = video.thumbnailUrl,
                        contentDescription = video.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(width = 112.dp, height = 68.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(width = 112.dp, height = 68.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.VideoFile, contentDescription = null)
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = video.title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (video.uploader.isNotBlank()) {
                        Text(
                            text = video.uploader,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = "المدة: ${formatDuration(video.durationSec)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }

            Text(
                text = "اختر الجودة:",
                style = MaterialTheme.typography.labelLarge,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                video.formats.forEach { fmt: DownloadFormatOption ->
                    val sizeHint = formatDownloadBytes(fmt.estimatedSizeBytes)
                    val label = if (sizeHint.isNotBlank()) "${fmt.labelAr} • $sizeHint" else fmt.labelAr
                    FilterChip(
                        selected = fmt.id == selectedFormatId,
                        onClick = { onSelectFormat(fmt.id) },
                        leadingIcon = {
                            Icon(
                                imageVector = if (fmt.isAudioOnly) Icons.Rounded.AudioFile else Icons.Rounded.VideoFile,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        label = { Text(label) },
                        modifier = Modifier.testTag("downloads_format_${fmt.id}"),
                    )
                }
            }

            Button(
                onClick = onStartDownload,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("downloads_start_button"),
            ) {
                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("بدء التحميل")
            }
        }
    }
}

@Composable
private fun DownloadTaskCard(
    task: DownloadTaskItem,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onRemove: () -> Unit,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    cardShape: RoundedCornerShape,
    border: androidx.compose.ui.unit.Dp,
) {
    Surface(
        shape = cardShape,
        color = MaterialTheme.colorScheme.surface,
        border = if (border > 0.dp) BorderStroke(border, MaterialTheme.colorScheme.outlineVariant) else null,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = when {
                        task.status == DownloadTaskStatus.COMPLETED -> Icons.Rounded.CheckCircle
                        task.status == DownloadTaskStatus.FAILED -> Icons.Rounded.ErrorOutline
                        task.isAudioOnly -> Icons.Rounded.AudioFile
                        else -> Icons.Rounded.VideoFile
                    },
                    contentDescription = null,
                    tint = when (task.status) {
                        DownloadTaskStatus.COMPLETED -> MaterialTheme.colorScheme.secondary
                        DownloadTaskStatus.FAILED -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.primary
                    },
                    modifier = Modifier.size(28.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = task.title,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val meta = buildList {
                        add(task.formatLabel)
                        add(task.status.labelAr)
                        val eta = formatEtaAr(task.etaSeconds)
                        if (task.status == DownloadTaskStatus.DOWNLOADING && eta.isNotBlank()) add(eta)
                    }.joinToString(" • ")
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (task.isActive) {
                    IconButton(onClick = onCancel, modifier = Modifier.testTag("downloads_cancel_${task.id}")) {
                        Icon(Icons.Rounded.Close, contentDescription = "إلغاء التحميل")
                    }
                } else {
                    IconButton(onClick = onRemove) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "إزالة")
                    }
                }
            }

            if (task.isActive) {
                val pct = (task.progressPercent / 100f).coerceIn(0f, 1f)
                if (task.status == DownloadTaskStatus.PREPARING || task.status == DownloadTaskStatus.MERGING || task.progressPercent <= 0f) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(6.dp))
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        LinearProgressIndicator(
                            progress = { pct },
                            modifier = Modifier.weight(1f).height(6.dp),
                        )
                        Text(
                            text = "${task.progressPercent.toInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            task.errorMessage?.let { err ->
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (task.status == DownloadTaskStatus.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            when (task.status) {
                DownloadTaskStatus.FAILED, DownloadTaskStatus.CANCELLED -> {
                    OutlinedButton(
                        onClick = onRetry,
                        modifier = Modifier.height(48.dp).testTag("downloads_retry_${task.id}"),
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("إعادة المحاولة")
                    }
                }

                DownloadTaskStatus.COMPLETED -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onOpen, modifier = Modifier.weight(1f).height(48.dp)) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("فتح")
                        }
                        OutlinedButton(onClick = onShare, modifier = Modifier.weight(1f).height(48.dp)) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("مشاركة")
                        }
                    }
                }

                else -> Unit
            }
        }
    }
}

@Composable
private fun HistoryRecordCard(
    record: DownloadRecordEntity,
    dateText: String,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    cardShape: RoundedCornerShape,
    border: androidx.compose.ui.unit.Dp,
) {
    Surface(
        shape = cardShape,
        color = MaterialTheme.colorScheme.surface,
        border = if (border > 0.dp) BorderStroke(border, MaterialTheme.colorScheme.outlineVariant) else null,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!record.thumbnailUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = record.thumbnailUrl,
                        contentDescription = record.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(width = 72.dp, height = 46.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(width = 72.dp, height = 46.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (record.isAudioOnly) Icons.Rounded.AudioFile else Icons.Rounded.VideoFile,
                            contentDescription = null,
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = record.title,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val infoLine = listOf(
                        record.formatLabel,
                        formatDownloadBytes(record.fileSizeBytes),
                        dateText,
                    ).filter { it.isNotBlank() }.joinToString(" • ")
                    Text(
                        text = infoLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "حذف من السجل")
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onOpen, modifier = Modifier.weight(1f).height(48.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("فتح")
                }
                OutlinedButton(onClick = onShare, modifier = Modifier.weight(1f).height(48.dp)) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("مشاركة")
                }
            }
        }
    }
}
