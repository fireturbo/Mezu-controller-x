package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.ui.theme.LocalDesignTokens
import kotlinx.coroutines.delay

private data class DeveloperContact(
    val id: String,
    val titleAr: String,
    val subtitle: String,
    val copyValue: String,
    val intentUri: String,
    val isEmail: Boolean = false,
    val iconRes: Int? = null,
    val accentStart: Color,
    val accentEnd: Color,
)

@Composable
fun AboutDeveloperScreen(
    onBack: () -> Unit,
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val tokens = LocalDesignTokens.current
    val cardShape = RoundedCornerShape(tokens.cornerRadiusDp.dp.coerceAtLeast(16.dp))
    val border = tokens.borderWidthDp.dp

    val contacts = remember {
        listOf(
            DeveloperContact(
                id = "whatsapp",
                titleAr = "واتساب",
                subtitle = "+20 128 297 6509",
                copyValue = "https://wa.me/201282976509",
                intentUri = "https://wa.me/201282976509",
                iconRes = R.drawable.ic_social_whatsapp,
                accentStart = Color(0xFF25D366),
                accentEnd = Color(0xFF128C7E),
            ),
            DeveloperContact(
                id = "facebook",
                titleAr = "فيسبوك",
                subtitle = "Mezo Tek",
                copyValue = "https://www.facebook.com/share/1ATH86MWaS/",
                intentUri = "https://www.facebook.com/share/1ATH86MWaS/",
                iconRes = R.drawable.ic_social_facebook,
                accentStart = Color(0xFF1877F2),
                accentEnd = Color(0xFF0A4DB8),
            ),
            DeveloperContact(
                id = "instagram",
                titleAr = "انستقرام",
                subtitle = "@mezo1236td",
                copyValue = "https://www.instagram.com/mezo1236td",
                intentUri = "https://www.instagram.com/mezo1236td",
                iconRes = R.drawable.ic_social_instagram,
                accentStart = Color(0xFFE1306C),
                accentEnd = Color(0xFF833AB4),
            ),
            DeveloperContact(
                id = "email",
                titleAr = "البريد الإلكتروني",
                subtitle = "mezotekmarket@gmail.com",
                copyValue = "mezotekmarket@gmail.com",
                intentUri = "mailto:mezotekmarket@gmail.com",
                isEmail = true,
                accentStart = Color(0xFF00D4FF),
                accentEnd = Color(0xFF2563EB),
            ),
        )
    }

    var headerVisible by remember { mutableStateOf(false) }
    var cardsVisible by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        headerVisible = true
        delay(90L)
        cardsVisible = true
    }

    fun openContact(contact: DeveloperContact) {
        val intent = if (contact.isEmail) {
            Intent(Intent.ACTION_SENDTO).apply {
                data = Uri.parse(contact.intentUri)
                putExtra(Intent.EXTRA_SUBJECT, "تواصل حول تطبيق ميزو كنترولر اكس")
            }
        } else {
            Intent(Intent.ACTION_VIEW, Uri.parse(contact.intentUri))
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        val opened = runCatching {
            context.startActivity(intent)
        }.isSuccess

        if (!opened) {
            val missingMsg = if (contact.isEmail) {
                "لا يوجد تطبيق بريد إلكتروني متاح على الجهاز."
            } else {
                "لا يوجد تطبيق متاح لفتح ${contact.titleAr} على الجهاز."
            }
            onNotify(missingMsg)
        }
    }

    fun copyContact(contact: DeveloperContact) {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText(contact.titleAr, contact.copyValue))
            onNotify(
                if (contact.isEmail) "تم نسخ البريد الإلكتروني: ${contact.copyValue}"
                else "تم نسخ رابط ${contact.titleAr} إلى الحافظة"
            )
        } else {
            onNotify("تعذر النسخ إلى الحافظة.")
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        // Header Bar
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
                    modifier = Modifier.testTag("about_back_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = "رجوع",
                    )
                }
                Text(
                    text = "عن المطور",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Developer Hero Section
            item {
                AnimatedVisibility(
                    visible = headerVisible,
                    enter = fadeIn(tween(360)) + slideInVertically(
                        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                        initialOffsetY = { -it / 4 },
                    ),
                ) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            width = border.coerceAtLeast(1.dp),
                            color = MaterialTheme.colorScheme.outlineVariant,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(106.dp)
                                    .clip(CircleShape)
                                    .background(
                                        Brush.linearGradient(
                                            colors = listOf(
                                                MaterialTheme.colorScheme.primary,
                                                MaterialTheme.colorScheme.secondary,
                                            )
                                        )
                                    )
                                    .padding(3.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.developer_mezo_photo),
                                    contentDescription = "صورة المطور Mezo Tek",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(CircleShape)
                                        .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape),
                                )
                            }

                            Text(
                                text = "Mezo Tek",
                                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                            )

                            Text(
                                text = "مطوّر تطبيقات Android وأدوات التحكم الذكية — مبتكر تطبيق ميزو كنترولر اكس.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )

                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.primaryContainer,
                            ) {
                                Text(
                                    text = "ميزو كنترولر اكس • v${BuildConfig.VERSION_NAME}",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "تواصل مع المطور",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = "ضغطة مطولة للنسخ",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Animated Social Contact Cards
            itemsIndexed(contacts, key = { _, item -> item.id }) { index, contact ->
                AnimatedVisibility(
                    visible = cardsVisible,
                    enter = fadeIn(
                        animationSpec = tween(durationMillis = 320, delayMillis = index * 75),
                    ) + slideInVertically(
                        animationSpec = tween(durationMillis = 360, delayMillis = index * 75),
                        initialOffsetY = { it / 2 },
                    ),
                ) {
                    ContactCard(
                        contact = contact,
                        shape = cardShape,
                        borderWidth = border.coerceAtLeast(1.dp),
                        onClick = { openContact(contact) },
                        onLongClick = { copyContact(contact) },
                    )
                }
            }

            item {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "شكراً لاستخدامك تطبيق ميزو كنترولر اكس",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ContactCard(
    contact: DeveloperContact,
    shape: RoundedCornerShape,
    borderWidth: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(borderWidth, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .testTag("about_contact_${contact.id}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(contact.accentStart, contact.accentEnd),
                        )
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (contact.iconRes != null) {
                    Icon(
                        painter = painterResource(id = contact.iconRes),
                        contentDescription = contact.titleAr,
                        tint = Color.White,
                        modifier = Modifier.size(26.dp),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Email,
                        contentDescription = contact.titleAr,
                        tint = Color.White,
                        modifier = Modifier.size(25.dp),
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = contact.titleAr,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = contact.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            IconButton(
                onClick = onLongClick,
                modifier = Modifier.testTag("about_copy_${contact.id}"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = "نسخ ${contact.titleAr}",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(19.dp),
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                contentDescription = "فتح ${contact.titleAr}",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(2.dp))
        }
    }
}
