package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.BuildConfig
import com.example.ui.components.MonoText
import com.example.ui.theme.LocalDesignTokens
import com.example.updater.UpdateConfig
import com.example.updater.UpdateNotificationHelper
import com.pavi2410.appupdater.UpdateState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun UpdatesScreen(
    config: UpdateConfig,
    updateState: UpdateState,
    onCheckForUpdates: () -> Unit,
    onDownloadUpdate: () -> Unit,
    onInstallUpdate: (String) -> Unit,
    onSaveRepository: (owner: String, repo: String, includePreReleases: Boolean) -> Unit,
    onToggleAutoCheck: (Boolean) -> Unit,
    onToggleAutoInstall: (Boolean) -> Unit,
    onResumePendingInstall: () -> Unit,
    onTogglePreReleases: (Boolean) -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onMarkViewed: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val tokens = LocalDesignTokens.current
    val cardShape = RoundedCornerShape(tokens.cornerRadiusDp.dp)
    val pad = tokens.spacingUnitDp.dp
    val border = tokens.borderWidthDp.dp
    val elevation = tokens.shadowElevationDp.dp

    var ownerInput by remember(config.githubOwner) { mutableStateOf(config.githubOwner) }
    var repoInput by remember(config.githubRepo) { mutableStateOf(config.githubRepo) }
    var showRepoEditor by remember(config.isConfigured) { mutableStateOf(!config.isConfigured) }
    var notificationsAllowed by remember {
        mutableStateOf(UpdateNotificationHelper.hasNotificationPermission(context))
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        notificationsAllowed = granted && UpdateNotificationHelper.hasNotificationPermission(context)
        if (granted) {
            onToggleAutoCheck(true)
        }
    }

    LaunchedEffect(Unit) {
        onMarkViewed()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationsAllowed = UpdateNotificationHelper.hasNotificationPermission(context)
                onResumePendingInstall()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val timeFormat = remember { SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US) }
    val lastCheckedLabel = if (config.lastCheckedAtMs > 0L) {
        timeFormat.format(Date(config.lastCheckedAtMs))
    } else {
        "لم يتم الفحص بعد"
    }

    fun requestNotificationPermissionOrEnable(checked: Boolean) {
        if (!checked) {
            onToggleAutoCheck(false)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !UpdateNotificationHelper.hasNotificationPermission(context)
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            onToggleAutoCheck(true)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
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
                    modifier = Modifier.testTag("header_back_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = "رجوع",
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "التحديثات الهوائية",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "نسخ Release الموقّعة عبر GitHub Releases",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(pad.coerceAtLeast(10.dp)),
        ) {
            // Main Status & Check Action Card
            item {
                val accentColor by animateColorAsState(
                    targetValue = when (updateState) {
                        is UpdateState.UpdateAvailable, is UpdateState.ReadyToInstall -> MaterialTheme.colorScheme.primary
                        UpdateState.UpToDate -> MaterialTheme.colorScheme.secondary
                        is UpdateState.Error -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.primary
                    },
                    animationSpec = tween(220),
                    label = "updates_accent",
                )

                Surface(
                    shape = cardShape,
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = elevation,
                    border = if (border > 0.dp) BorderStroke(border, MaterialTheme.colorScheme.outlineVariant) else null,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(pad),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(46.dp)
                                        .clip(RoundedCornerShape((tokens.cornerRadiusDp * 0.72f).coerceIn(4f, 16f).dp))
                                        .background(accentColor.copy(alpha = 0.14f))
                                        .border(
                                            1.dp,
                                            accentColor.copy(alpha = 0.30f),
                                            RoundedCornerShape((tokens.cornerRadiusDp * 0.72f).coerceIn(4f, 16f).dp),
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    when (updateState) {
                                        UpdateState.Checking -> CircularProgressIndicator(
                                            modifier = Modifier.size(22.dp),
                                            strokeWidth = 2.5.dp,
                                            color = accentColor,
                                        )
                                        UpdateState.UpToDate -> Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = null,
                                            tint = accentColor,
                                        )
                                        is UpdateState.Error -> Icon(
                                            imageVector = Icons.Rounded.ErrorOutline,
                                            contentDescription = null,
                                            tint = accentColor,
                                        )
                                        else -> Icon(
                                            imageVector = Icons.Rounded.SystemUpdate,
                                            contentDescription = null,
                                            tint = accentColor,
                                        )
                                    }
                                }
                                Column {
                                    Text(
                                        text = when (updateState) {
                                            UpdateState.Idle -> if (config.isConfigured) "جاهز للتحقق" else "أضف مستودع GitHub"
                                            UpdateState.Checking -> "جاري التحقق من الإصدارات..."
                                            UpdateState.UpToDate -> "التطبيق محدّث"
                                            is UpdateState.UpdateAvailable -> "إصدار جديد متاح"
                                            is UpdateState.Downloading -> "جاري تنزيل التحديث..."
                                            is UpdateState.ReadyToInstall -> "جاهز للتثبيت"
                                            is UpdateState.Error -> "تعذر إتمام العملية"
                                        },
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = "الإصدار الحالي: ${BuildConfig.VERSION_NAME}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            MonoText(
                                text = "v${BuildConfig.VERSION_NAME}",
                                color = accentColor,
                            )
                        }

                        when (updateState) {
                            is UpdateState.Downloading -> {
                                val progress = updateState.progress.coerceIn(0f, 1f)
                                val downloadedMb = updateState.bytesDownloaded / (1024f * 1024f)
                                val totalMb = updateState.totalBytes / (1024f * 1024f)
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    LinearProgressIndicator(
                                        progress = { progress },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(8.dp)
                                            .clip(RoundedCornerShape(50)),
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        MonoText(
                                            text = if (totalMb > 0f) {
                                                String.format(Locale.US, "%.1f / %.1f MB", downloadedMb, totalMb)
                                            } else {
                                                String.format(Locale.US, "%.1f MB", downloadedMb)
                                            },
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        MonoText(
                                            text = "${(progress * 100f).toInt()}%",
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                            }

                            is UpdateState.Error -> {
                                Text(
                                    text = updateState.message.ifBlank { "حدث خطأ غير متوقع أثناء فحص أو تنزيل التحديث." },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }

                            UpdateState.UpToDate -> {
                                Text(
                                    text = "تستخدم أحدث إصدار متاح من المستودع.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            else -> Unit
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "آخر فحص",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            MonoText(
                                text = lastCheckedLabel,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        // Primary Action Button depending on kmp-app-updater UpdateState
                        when (updateState) {
                            is UpdateState.UpdateAvailable -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Button(
                                        onClick = onDownloadUpdate,
                                        shape = RoundedCornerShape((tokens.cornerRadiusDp * 0.72f).coerceIn(4f, 16f).dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("updates_download_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Download,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(if (config.autoInstallEnabled) "تنزيل وتثبيت تلقائي" else "تنزيل التحديث")
                                    }
                                    OutlinedButton(
                                        onClick = onCheckForUpdates,
                                        shape = RoundedCornerShape((tokens.cornerRadiusDp * 0.72f).coerceIn(4f, 16f).dp),
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("updates_check_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Refresh,
                                            contentDescription = "إعادة التحقق",
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }

                            is UpdateState.ReadyToInstall -> {
                                Button(
                                    onClick = { onInstallUpdate(updateState.filePath) },
                                    shape = RoundedCornerShape((tokens.cornerRadiusDp * 0.72f).coerceIn(4f, 16f).dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("updates_install_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.InstallMobile,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("تثبيت التحديث الآن")
                                }
                            }

                            else -> {
                                Button(
                                    onClick = onCheckForUpdates,
                                    enabled = updateState !is UpdateState.Checking && updateState !is UpdateState.Downloading,
                                    shape = RoundedCornerShape((tokens.cornerRadiusDp * 0.72f).coerceIn(4f, 16f).dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("updates_check_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (updateState is UpdateState.Checking) "جاري التحقق..." else "التحقق من التحديثات",
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Release Notes Card when UpdateAvailable
            if (updateState is UpdateState.UpdateAvailable) {
                item {
                    val release = updateState.release
                    val asset = updateState.asset
                    val assetSizeMb = asset.size / (1024f * 1024f)
                    Surface(
                        shape = cardShape,
                        color = MaterialTheme.colorScheme.surface,
                        shadowElevation = elevation,
                        border = if (border > 0.dp) BorderStroke(border, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)) else null,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(pad),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "تفاصيل الإصدار ${release.tagName.ifBlank { release.version }}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                MonoText(
                                    text = String.format(Locale.US, "%.1f MB", assetSizeMb),
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                            }
                            Text(
                                text = "الملف: ${asset.name}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Text(
                                text = release.changelog.trim().ifEmpty { "لم تُرفق ملاحظات إصدار مع هذه النسخة." },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }

            // Notifications & Auto-check Card
            item {
                Surface(
                    shape = cardShape,
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = elevation,
                    border = if (border > 0.dp) BorderStroke(border, MaterialTheme.colorScheme.outlineVariant) else null,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(pad),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = if (notificationsAllowed) {
                                    Icons.Rounded.NotificationsActive
                                } else {
                                    Icons.Rounded.NotificationsOff
                                },
                                contentDescription = null,
                                tint = if (notificationsAllowed) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = "الإشعارات والفحص التلقائي",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "إشعار عند توفر تحديث جديد",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "يفحص المستودع تلقائياً كل 12 ساعة وعند فتح التطبيق",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Switch(
                                checked = config.autoCheckEnabled,
                                onCheckedChange = ::requestNotificationPermissionOrEnable,
                                modifier = Modifier.testTag("updates_autocheck_switch"),
                            )
                        }

                        if (!notificationsAllowed) {
                            Surface(
                                shape = RoundedCornerShape((tokens.cornerRadiusDp * 0.72f).coerceIn(4f, 14f).dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "إذن الإشعارات غير مفعّل",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButton(
                                        onClick = {
                                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                            } else {
                                                onOpenNotificationSettings()
                                            }
                                        },
                                        modifier = Modifier.testTag("updates_enable_notifications"),
                                    ) {
                                        Text("تفعيل")
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "تثبيت التحديث تلقائياً بعد التنزيل",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "يفتح مثبّت النظام تلقائياً فور انتهاء التنزيل (يطلب أندرويد نقرة تأكيد واحدة للأمان)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Switch(
                                checked = config.autoInstallEnabled,
                                onCheckedChange = onToggleAutoInstall,
                                modifier = Modifier.testTag("updates_autoinstall_switch"),
                            )
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "تضمين الإصدارات التجريبية",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "عرض نسخ Pre-release من GitHub إن وجدت",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Switch(
                                checked = config.includePreReleases,
                                onCheckedChange = onTogglePreReleases,
                                modifier = Modifier.testTag("updates_prerelease_switch"),
                            )
                        }
                    }
                }
            }

            // GitHub Releases Source Card (collapsible once connected)
            item {
                Surface(
                    shape = cardShape,
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = elevation,
                    border = if (border > 0.dp) BorderStroke(border, MaterialTheme.colorScheme.outlineVariant) else null,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(pad),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { showRepoEditor = !showRepoEditor }
                                .padding(vertical = 4.dp)
                                .testTag("updates_toggle_repo_editor"),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (config.isConfigured) MaterialTheme.colorScheme.secondary
                                                else MaterialTheme.colorScheme.onSurfaceVariant
                                            ),
                                    )
                                    Text(
                                        text = "إعدادات المستودع",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                                Text(
                                    text = if (config.isConfigured) config.repositorySlug else "غير مربوط بعد — أضف اسم المستودع",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Icon(
                                imageVector = if (showRepoEditor) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = if (showRepoEditor) "إخفاء الإعدادات" else "تعديل المستودع",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        AnimatedVisibility(visible = showRepoEditor) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    text = "يقبل التطبيق ملفات Release APK الموقّعة فقط من مستودع GitHub العام (تُنشر تلقائياً عند رفع وسم v*).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )

                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedTextField(
                                            value = ownerInput,
                                            onValueChange = { ownerInput = it },
                                            label = { Text("Owner (username / org)") },
                                            singleLine = true,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("updates_owner_input"),
                                        )
                                        OutlinedTextField(
                                            value = repoInput,
                                            onValueChange = { repoInput = it },
                                            label = { Text("Repository name") },
                                            singleLine = true,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("updates_repo_input"),
                                        )
                                    }
                                }

                                val canSave = ownerInput.isNotBlank() && repoInput.isNotBlank()
                                OutlinedButton(
                                    onClick = {
                                        onSaveRepository(
                                            ownerInput,
                                            repoInput,
                                            config.includePreReleases,
                                        )
                                        showRepoEditor = false
                                    },
                                    enabled = canSave,
                                    shape = RoundedCornerShape((tokens.cornerRadiusDp * 0.72f).coerceIn(4f, 16f).dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("updates_save_repo_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Save,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "حفظ المستودع",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}
