package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.UsbOff
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.files.DriveInfo
import com.example.files.FileBridgeConnectionState
import com.example.files.FileBridgeViewModel
import com.example.files.FileFilterCategory
import com.example.files.FileSortField
import com.example.files.MediaCategory
import com.example.files.RemoteFileItem
import com.example.files.TransferStatus
import com.example.files.formatFileSize
import com.example.ui.theme.AccentDisplay
import com.example.ui.theme.AccentEthernet
import com.example.ui.theme.AccentKeyboard
import com.example.ui.theme.AccentMouse
import com.example.ui.theme.AccentWebcam
import com.example.ui.theme.AccentXbox
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun FilesScreen(
    viewModel: FileBridgeViewModel,
    isUsbCablePlugged: Boolean,
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val dateFmt = remember { SimpleDateFormat("yyyy/MM/dd", Locale.getDefault()) }

    var showSearch by remember { mutableStateOf(false) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var pendingDownloadItem by remember { mutableStateOf<RemoteFileItem?>(null) }

    val legacyWritePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val item = pendingDownloadItem
        pendingDownloadItem = null
        if (granted && item != null) {
            viewModel.downloadItem(item)
        } else if (!granted) {
            onNotify("تم رفض صلاحية التخزين — لا يمكن حفظ الملف في التنزيلات.")
        }
    }

    val uploadPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.uploadUris(uris)
        }
    }

    fun requestDownload(item: RemoteFileItem) {
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                pendingDownloadItem = item
                legacyWritePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                return
            }
        }
        viewModel.downloadItem(item)
    }

    LaunchedEffect(isUsbCablePlugged) {
        viewModel.setUsbPlugged(isUsbCablePlugged)
    }

    DisposableEffect(Unit) {
        viewModel.startMonitoring()
        onDispose { viewModel.stopMonitoring() }
    }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage ?: return@LaunchedEffect
        onNotify(msg)
        viewModel.consumeStatusMessage()
    }

    LaunchedEffect(state.errorMessage) {
        val err = state.errorMessage ?: return@LaunchedEffect
        if (state.connectionState == FileBridgeConnectionState.CONNECTED) {
            onNotify(err)
            viewModel.consumeErrorMessage()
        }
    }

    // Inline unified media viewer
    val viewerItem = state.activeViewerItem
    if (viewerItem != null) {
        MediaViewerScreen(
            item = viewerItem,
            downloadUrl = viewModel.repository.buildDownloadUrl(viewerItem.path),
            onDownload = { requestDownload(viewerItem) },
            onCacheFile = viewModel::downloadToCacheForViewer,
            onReadText = viewModel::readTextForViewer,
            onOpenExternal = viewModel::openExternal,
            onClose = viewModel::closeViewer,
            modifier = modifier,
        )
        return
    }

    BackHandler(enabled = state.currentPath != null) {
        viewModel.navigateUp()
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Header
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (state.currentPath != null) {
                    IconButton(onClick = { viewModel.navigateUp() }, modifier = Modifier.testTag("files_back_button")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "رجوع")
                    }
                }
                Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                    Text(
                        text = "الملفات والوسائط",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                    )
                    val connColor = when (state.connectionState) {
                        FileBridgeConnectionState.CONNECTED -> AccentXbox
                        FileBridgeConnectionState.CHECKING -> AccentDisplay
                        FileBridgeConnectionState.DISCONNECTED -> MaterialTheme.colorScheme.error
                    }
                    Text(
                        text = state.connectionState.labelAr,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = connColor,
                    )
                }
                if (state.currentPath != null && state.connectionState == FileBridgeConnectionState.CONNECTED) {
                    IconButton(onClick = { showSearch = !showSearch }, modifier = Modifier.testTag("files_search_toggle")) {
                        Icon(Icons.Rounded.Search, contentDescription = "بحث")
                    }
                    IconButton(
                        onClick = {
                            newFolderName = ""
                            showNewFolderDialog = true
                        },
                        modifier = Modifier.testTag("files_mkdir_button"),
                    ) {
                        Icon(Icons.Rounded.CreateNewFolder, contentDescription = "مجلد جديد")
                    }
                    IconButton(
                        onClick = { uploadPickerLauncher.launch(arrayOf("*/*")) },
                        modifier = Modifier.testTag("files_upload_button"),
                    ) {
                        Icon(Icons.Rounded.UploadFile, contentDescription = "رفع ملفات من الهاتف", tint = MaterialTheme.colorScheme.primary)
                    }
                }
                IconButton(onClick = viewModel::refreshCurrent, modifier = Modifier.testTag("files_refresh_button")) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "تحديث")
                }
            }
        }

        // Transfer progress banner
        val transfer = state.transfer
        if (transfer is TransferStatus.Running) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                shape = RoundedCornerShape(14.dp),
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            val dirLabel = if (transfer.isUpload) "جارٍ الرفع" else "جارٍ التنزيل"
                            val queueLabel = if (transfer.queueTotal > 1) " (${transfer.queueIndex}/${transfer.queueTotal})" else ""
                            Text(
                                text = "$dirLabel$queueLabel: ${transfer.fileName}",
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (transfer.totalBytes > 0) {
                                    "${formatFileSize(transfer.bytesDone)} / ${formatFileSize(transfer.totalBytes)}"
                                } else formatFileSize(transfer.bytesDone),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                            )
                        }
                        IconButton(onClick = viewModel::cancelTransfer, modifier = Modifier.testTag("files_cancel_transfer")) {
                            Icon(Icons.Rounded.Close, contentDescription = "إلغاء النقل")
                        }
                    }
                    val pct = transfer.progress
                    if (pct >= 0f) {
                        LinearProgressIndicator(progress = { pct }, modifier = Modifier.fillMaxWidth())
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }

        // Search box
        if (showSearch && state.currentPath != null) {
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = viewModel::setSearchQuery,
                label = { Text("بحث في المجلد الحالي") },
                singleLine = true,
                trailingIcon = {
                    if (state.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { viewModel.setSearchQuery("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = "مسح البحث")
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .testTag("files_search_input"),
            )
        }

        // Main body
        when {
            state.connectionState == FileBridgeConnectionState.DISCONNECTED && state.drives.isEmpty() -> {
                OfflineBridgeCard(
                    message = state.errorMessage ?: "وصّل الهاتف بالكمبيوتر عبر كابل USB وشغّل برنامج Mezu Controller X.",
                    onRetry = viewModel::refreshConnectionAndDrives,
                )
            }

            state.currentPath == null -> {
                // Drives overview
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item {
                        Text(
                            text = "وحدات التخزين على الكمبيوتر",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 2.dp),
                        )
                    }
                    if (state.isLoading && state.drives.isEmpty()) {
                        item {
                            Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                        }
                    } else if (state.drives.isEmpty()) {
                        item {
                            Text(
                                text = "لم يُعثر على وحدات تخزين متاحة.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    } else {
                        items(state.drives, key = { it.mountPath }) { drive ->
                            DriveCard(drive = drive, onClick = { viewModel.openDrive(drive) })
                        }
                    }
                }
            }

            else -> {
                // Breadcrumbs
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    FilterChip(
                        selected = false,
                        onClick = viewModel::returnToDrives,
                        label = { Text("الأقراص") },
                    )
                    state.breadcrumbs.forEachIndexed { idx, seg ->
                        val isLast = idx == state.breadcrumbs.lastIndex
                        Text("/", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        FilterChip(
                            selected = isLast,
                            onClick = { if (!isLast) viewModel.navigateToPath(seg.path) },
                            label = { Text(seg.label, maxLines = 1) },
                        )
                    }
                }

                // Sort & filter strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FileSortField.entries.forEach { field ->
                        val selected = state.sortField == field
                        val arrow = if (selected) (if (state.sortAscending) " ↑" else " ↓") else ""
                        FilterChip(
                            selected = selected,
                            onClick = { viewModel.setSort(field) },
                            label = { Text("${field.labelAr}$arrow") },
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    FileFilterCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = state.filterCategory == cat,
                            onClick = { viewModel.setFilter(cat) },
                            label = { Text(cat.labelAr) },
                        )
                    }
                }

                // Listing
                val visible = state.visibleItems
                if (state.isLoading && visible.isEmpty()) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else if (visible.isEmpty()) {
                    Box(Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = "هذا المجلد فارغ.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(visible, key = { it.path }) { item ->
                            FileListRow(
                                item = item,
                                dateText = if (item.modifiedMillis > 0) dateFmt.format(Date(item.modifiedMillis)) else "",
                                onClick = { viewModel.openItem(item) },
                                onDownload = { requestDownload(item) },
                            )
                        }
                    }
                }
            }
        }
    }

    // Create Folder dialog
    if (showNewFolderDialog) {
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            title = { Text("إنشاء مجلد جديد") },
            text = {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    label = { Text("اسم المجلد") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.createFolder(newFolderName)
                        showNewFolderDialog = false
                    },
                    enabled = newFolderName.isNotBlank(),
                ) {
                    Text("إنشاء")
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewFolderDialog = false }) { Text("إلغاء") }
            },
        )
    }

    // Overwrite conflict (409) dialog
    val conflict = state.uploadConflict
    if (conflict != null) {
        AlertDialog(
            onDismissRequest = { viewModel.resolveUploadConflict(overwrite = false) },
            title = { Text("الملف موجود مسبقاً") },
            text = { Text("يوجد ملف باسم «${conflict.fileName}» في هذا المجلد. هل تريد استبداله؟") },
            confirmButton = {
                Button(onClick = { viewModel.resolveUploadConflict(overwrite = true) }) {
                    Text("استبدال")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.resolveUploadConflict(overwrite = false) }) {
                    Text("إلغاء")
                }
            },
        )
    }
}

@Composable
private fun DriveCard(drive: DriveInfo, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("drive_card_${drive.id}"),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = AccentMouse.copy(alpha = 0.14f),
                modifier = Modifier.size(48.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Storage, contentDescription = null, tint = AccentMouse)
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    text = drive.label,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                LinearProgressIndicator(
                    progress = { drive.usedFraction },
                    color = AccentMouse,
                    modifier = Modifier.fillMaxWidth().height(6.dp),
                )
                Text(
                    text = "متاح ${formatFileSize(drive.freeBytes)} من ${formatFileSize(drive.totalBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun FileListRow(
    item: RemoteFileItem,
    dateText: String,
    onClick: () -> Unit,
    onDownload: () -> Unit,
) {
    val (icon, tint) = iconAndColorFor(item)
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(28.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = if (item.isDir) {
                    "مجلد"
                } else {
                    listOf(formatFileSize(item.size), dateText).filter { it.isNotBlank() }.joinToString(" • ")
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!item.isDir) {
                IconButton(onClick = onDownload) {
                    Icon(
                        Icons.Rounded.Download,
                        contentDescription = "تنزيل ${item.name}",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun OfflineBridgeCard(message: String, onRetry: () -> Unit) {
    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.UsbOff,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(48.dp),
                )
                Text(
                    text = "جسر الملفات غير متصل",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                OutlinedButton(onClick = onRetry, modifier = Modifier.testTag("files_retry_button")) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("إعادة المحاولة")
                }
            }
        }
    }
}

private fun iconAndColorFor(item: RemoteFileItem): Pair<ImageVector, Color> {
    if (item.isDir) return Icons.Rounded.Folder to AccentDisplay
    return when (item.mediaCategory) {
        MediaCategory.IMAGE -> Icons.Rounded.Image to AccentEthernet
        MediaCategory.VIDEO -> Icons.Rounded.VideoFile to AccentWebcam
        MediaCategory.AUDIO -> Icons.Rounded.AudioFile to AccentKeyboard
        MediaCategory.PDF -> Icons.Rounded.PictureAsPdf to Color(0xFFE05D5D)
        MediaCategory.EPUB -> Icons.Rounded.MenuBook to AccentXbox
        MediaCategory.TEXT -> Icons.Rounded.Description to AccentMouse
        MediaCategory.OTHER -> Icons.AutoMirrored.Rounded.InsertDriveFile to Color(0xFF94A3B8)
    }
}
