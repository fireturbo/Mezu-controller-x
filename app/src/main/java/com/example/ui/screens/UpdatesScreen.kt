package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.BuildConfig
import com.example.ui.components.MonoText
import com.example.ui.theme.LocalDesignTokens
import com.pavi2410.appupdater.UpdateState
import java.util.Locale

@Composable
fun UpdatesScreen(
    updateState: UpdateState,
    onCheckForUpdates: () -> Unit,
    onDownloadUpdate: () -> Unit,
    onInstallUpdate: (String) -> Unit,
    onResumePendingInstall: () -> Unit,
    onMarkViewed: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val tokens = LocalDesignTokens.current
    val cardShape = RoundedCornerShape(tokens.cornerRadiusDp.dp)
    val pad = tokens.spacingUnitDp.dp
    val border = tokens.borderWidthDp.dp
    val elevation = tokens.shadowElevationDp.dp
    val buttonShape = RoundedCornerShape((tokens.cornerRadiusDp * 0.72f).coerceIn(4f, 16f).dp)

    LaunchedEffect(Unit) {
        onMarkViewed()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onResumePendingInstall()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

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
                Text(
                    text = "التحديثات",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                shape = cardShape,
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = elevation,
                border = if (border > 0.dp) BorderStroke(border, MaterialTheme.colorScheme.outlineVariant) else null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(pad.coerceAtLeast(20.dp)),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(RoundedCornerShape((tokens.cornerRadiusDp * 0.85f).coerceIn(8f, 22f).dp))
                            .background(accentColor.copy(alpha = 0.14f))
                            .border(
                                1.dp,
                                accentColor.copy(alpha = 0.30f),
                                RoundedCornerShape((tokens.cornerRadiusDp * 0.85f).coerceIn(8f, 22f).dp),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        when (updateState) {
                            UpdateState.Checking -> CircularProgressIndicator(
                                modifier = Modifier.size(28.dp),
                                strokeWidth = 3.dp,
                                color = accentColor,
                            )
                            UpdateState.UpToDate -> Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(30.dp),
                            )
                            is UpdateState.Error -> Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(30.dp),
                            )
                            else -> Icon(
                                imageVector = Icons.Rounded.SystemUpdate,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(30.dp),
                            )
                        }
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = when (updateState) {
                                UpdateState.Idle -> "البحث عن التحديثات"
                                UpdateState.Checking -> "جاري البحث عن تحديثات..."
                                UpdateState.UpToDate -> "التطبيق محدّث"
                                is UpdateState.UpdateAvailable -> "يتوفر تحديث جديد (${updateState.release.tagName.ifBlank { updateState.release.version }})"
                                is UpdateState.Downloading -> "جاري تنزيل التحديث..."
                                is UpdateState.ReadyToInstall -> "التحديث جاهز للتثبيت"
                                is UpdateState.Error -> "تعذر التحقق من التحديثات"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = "الإصدار الحالي: ${BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    when (updateState) {
                        is UpdateState.Downloading -> {
                            val progress = updateState.progress.coerceIn(0f, 1f)
                            val downloadedMb = updateState.bytesDownloaded / (1024f * 1024f)
                            val totalMb = updateState.totalBytes / (1024f * 1024f)
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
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
                                text = updateState.message.ifBlank { "حدث خطأ أثناء البحث عن التحديثات." },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                textAlign = TextAlign.Center,
                            )
                        }

                        UpdateState.UpToDate -> {
                            Text(
                                text = "أنت تستخدم أحدث إصدار متاح.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }

                        else -> Unit
                    }

                    when (updateState) {
                        is UpdateState.UpdateAvailable -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Button(
                                    onClick = onDownloadUpdate,
                                    shape = buttonShape,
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
                                    Text("تنزيل التحديث")
                                }
                                OutlinedButton(
                                    onClick = onCheckForUpdates,
                                    shape = buttonShape,
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("updates_check_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = "إعادة البحث",
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }

                        is UpdateState.ReadyToInstall -> {
                            Button(
                                onClick = { onInstallUpdate(updateState.filePath) },
                                shape = buttonShape,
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
                                shape = buttonShape,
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
                                    text = if (updateState is UpdateState.Checking) "جاري البحث..." else "البحث عن التحديثات",
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
