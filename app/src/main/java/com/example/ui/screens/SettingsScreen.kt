package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.data.model.EngineSettings
import com.example.ui.theme.PulseAmber
import com.example.ui.theme.PulseEmerald
import com.example.ui.theme.PulseRose
import kotlin.math.roundToInt

private enum class SettingsPage(val title: String) {
    ROOT("Settings"),
    DOWNLOAD_PATH("Download Path"),
    TURBO_ENGINE("Turbo Speed Engine"),
    QUALITY_CAPTURE("Quality & Capture"),
    NETWORK_ALERTS("Network & Notifications"),
    APPEARANCE("Appearance"),
    MAINTENANCE("Queue Maintenance"),
    ABOUT("About & Compatibility")
}

@Composable
fun SettingsScreen(
    settings: EngineSettings,
    totalCompleted: Int,
    onPickFolder: () -> Unit,
    onResetFolder: () -> Unit,
    onConcurrentChange: (Int) -> Unit,
    onSpeedLimitChange: (Int) -> Unit,
    onPreferredQualityChange: (String) -> Unit,
    onInstantStartChange: (Boolean) -> Unit,
    onWifiOnlyChange: (Boolean) -> Unit,
    onAutoClipboardChange: (Boolean) -> Unit,
    onNotifyCompleteChange: (Boolean) -> Unit,
    onDarkModeChange: (Boolean) -> Unit,
    onClearCompleted: () -> Unit,
    onClearFailed: () -> Unit
) {
    var activePage by remember { mutableStateOf(SettingsPage.ROOT) }

    BackHandler(enabled = activePage != SettingsPage.ROOT) {
        activePage = SettingsPage.ROOT
    }

    Crossfade(targetState = activePage, label = "settings_nav") { page ->
        when (page) {
            SettingsPage.ROOT -> SettingsMenuRoot(
                settings = settings,
                totalCompleted = totalCompleted,
                onOpenPage = { activePage = it }
            )

            else -> SettingsSubPageScaffold(
                title = page.title,
                onBack = { activePage = SettingsPage.ROOT }
            ) {
                when (page) {
                    SettingsPage.DOWNLOAD_PATH -> DownloadPathSubPage(
                        settings = settings,
                        onPickFolder = onPickFolder,
                        onResetFolder = onResetFolder
                    )

                    SettingsPage.TURBO_ENGINE -> TurboEngineSubPage(
                        settings = settings,
                        onConcurrentChange = onConcurrentChange,
                        onSpeedLimitChange = onSpeedLimitChange,
                        onInstantStartChange = onInstantStartChange
                    )

                    SettingsPage.QUALITY_CAPTURE -> QualityCaptureSubPage(
                        settings = settings,
                        onPreferredQualityChange = onPreferredQualityChange,
                        onAutoClipboardChange = onAutoClipboardChange
                    )

                    SettingsPage.NETWORK_ALERTS -> NetworkAlertsSubPage(
                        settings = settings,
                        onWifiOnlyChange = onWifiOnlyChange,
                        onNotifyCompleteChange = onNotifyCompleteChange
                    )

                    SettingsPage.APPEARANCE -> AppearanceSubPage(
                        darkMode = settings.darkMode,
                        onDarkModeChange = onDarkModeChange
                    )

                    SettingsPage.MAINTENANCE -> MaintenanceSubPage(
                        totalCompleted = totalCompleted,
                        onClearCompleted = onClearCompleted,
                        onClearFailed = onClearFailed
                    )

                    SettingsPage.ABOUT -> AboutSubPage()

                    SettingsPage.ROOT -> Unit
                }
            }
        }
    }
}

@Composable
private fun SettingsMenuRoot(
    settings: EngineSettings,
    totalCompleted: Int,
    onOpenPage: (SettingsPage) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Text(
                text = "Settings",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        // Standout Compact Creator Card: Developed by Jawad Ahmad
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(
                                Color(0xFF0F1B33),
                                Color(0xFF13223D),
                                Color(0xFF0B1324)
                            )
                        )
                    )
                    .border(
                        1.2.dp,
                        Brush.horizontalGradient(
                            listOf(
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.75f),
                                PulseAmber.copy(alpha = 0.65f)
                            )
                        ),
                        RoundedCornerShape(20.dp)
                    )
                    .clickable { onOpenPage(SettingsPage.ABOUT) }
                    .padding(16.dp)
                    .testTag("developer_card_jawad_ahmad")
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        painter = painterResource(id = R.drawable.img_jawad_logo),
                        contentDescription = "Jawad Ahmad creator logo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(54.dp)
                            .clip(CircleShape)
                            .border(
                                1.5.dp,
                                Brush.linearGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.9f),
                                        PulseAmber.copy(alpha = 0.75f)
                                    )
                                ),
                                CircleShape
                            )
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Developed by ${stringResource(R.string.developer_name)}",
                                style = MaterialTheme.typography.titleSmall,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.width(5.dp))
                            Icon(
                                Icons.Rounded.Verified,
                                contentDescription = "Verified",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "PulseDL v${BuildConfig.VERSION_NAME} • ${stringResource(R.string.developer_role)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF94A3B8)
                        )
                    }
                }
            }
        }

        // Grouped Uncluttered Navigation Rows ONLY (matching approved mockup!)
        item {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f), RoundedCornerShape(22.dp))
            ) {
                Column {
                    SettingsMenuRow(
                        icon = Icons.Rounded.FolderOpen,
                        accent = MaterialTheme.colorScheme.primary,
                        title = "Download Path",
                        subtitle = settings.customDownloadLabel,
                        onClick = { onOpenPage(SettingsPage.DOWNLOAD_PATH) },
                        testTag = "menu_download_path"
                    )
                    RowDivider()
                    SettingsMenuRow(
                        icon = Icons.Rounded.Bolt,
                        accent = PulseAmber,
                        title = "Turbo Speed Engine",
                        subtitle = "Auto-tuned • ${settings.maxConcurrentDownloads} simultaneous",
                        onClick = { onOpenPage(SettingsPage.TURBO_ENGINE) },
                        testTag = "menu_turbo_engine"
                    )
                    RowDivider()
                    SettingsMenuRow(
                        icon = Icons.Rounded.HighQuality,
                        accent = PulseEmerald,
                        title = "Quality & Capture",
                        subtitle = "${settings.preferredQuality} • Auto-detect ${if (settings.autoDetectClipboard) "on" else "off"}",
                        onClick = { onOpenPage(SettingsPage.QUALITY_CAPTURE) },
                        testTag = "menu_quality_capture"
                    )
                    RowDivider()
                    SettingsMenuRow(
                        icon = Icons.Rounded.Wifi,
                        accent = Color(0xFF60A5FA),
                        title = "Network & Notifications",
                        subtitle = "Wi-Fi only ${if (settings.wifiOnly) "on" else "off"} • Alerts ${if (settings.notifyOnComplete) "on" else "off"}",
                        onClick = { onOpenPage(SettingsPage.NETWORK_ALERTS) },
                        testTag = "menu_network_alerts"
                    )
                    RowDivider()
                    SettingsMenuRow(
                        icon = Icons.Rounded.Palette,
                        accent = Color(0xFFC084FC),
                        title = "Appearance",
                        subtitle = if (settings.darkMode) "Dark Obsidian" else "Light Cobalt",
                        onClick = { onOpenPage(SettingsPage.APPEARANCE) },
                        testTag = "menu_appearance"
                    )
                    RowDivider()
                    SettingsMenuRow(
                        icon = Icons.Rounded.DeleteSweep,
                        accent = PulseRose,
                        title = "Queue Maintenance",
                        subtitle = "$totalCompleted saved • Clear history",
                        onClick = { onOpenPage(SettingsPage.MAINTENANCE) },
                        testTag = "menu_maintenance"
                    )
                    RowDivider()
                    SettingsMenuRow(
                        icon = Icons.Rounded.Info,
                        accent = Color(0xFF94A3B8),
                        title = "About & Compatibility",
                        subtitle = "Android 7.0 – 16+ (API 24–37)",
                        onClick = { onOpenPage(SettingsPage.ABOUT) },
                        testTag = "menu_about"
                    )
                }
            }
        }

        item { Spacer(Modifier.height(10.dp)) }
    }
}

@Composable
private fun SettingsMenuRow(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(accent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun RowDivider() {
    HorizontalDivider(
        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
        modifier = Modifier.padding(start = 70.dp, end = 16.dp)
    )
}

@Composable
private fun SettingsSubPageScaffold(
    title: String,
    onBack: () -> Unit,
    content: @Composable () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("settings_subpage_back")) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back to Settings",
                    tint = MaterialTheme.colorScheme.onBackground
                )
            }
            Spacer(Modifier.width(4.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item { content() }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun SubCard(content: @Composable () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f), RoundedCornerShape(20.dp))
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            content()
        }
    }
}

@Composable
private fun DownloadPathSubPage(
    settings: EngineSettings,
    onPickFolder: () -> Unit,
    onResetFolder: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SubCard {
            Text("Current Save Location", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(6.dp))
            Text(
                text = settings.customDownloadLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "By default, videos save to Movies/PulseDL and audio saves to Music/PulseDL. You can pick any custom folder with Android's zero-permission folder picker.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = onPickFolder,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("pick_download_folder_button")
            ) {
                Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Choose Custom Folder")
            }
            if (settings.customDownloadUri.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onResetFolder,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("reset_download_folder_button")
                ) {
                    Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Reset to Default Path")
                }
            }
        }
    }
}

@Composable
private fun TurboEngineSubPage(
    settings: EngineSettings,
    onConcurrentChange: (Int) -> Unit,
    onSpeedLimitChange: (Int) -> Unit,
    onInstantStartChange: (Boolean) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Card 1: Smart Automatic Acceleration (replaces manual connection picker)
        SubCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(PulseEmerald.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Bolt, contentDescription = null, tint = PulseEmerald, modifier = Modifier.size(21.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Smart Auto-Acceleration", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Managed automatically for peak speed",
                        style = MaterialTheme.typography.bodySmall,
                        color = PulseEmerald
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "PulseDL automatically adjusts parallel connections based on video size, duration, and server support—and auto-pauses and resumes cleanly if a call or weak network interrupts your download.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Card 2: Max Simultaneous Downloads
        SubCard {
            Text("Max Simultaneous Downloads", style = MaterialTheme.typography.titleSmall)
            Text(
                "Active videos downloading at once",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1, 2, 3, 4, 5).forEach { count ->
                    FilterChip(
                        selected = settings.maxConcurrentDownloads == count,
                        onClick = { onConcurrentChange(count) },
                        label = { Text("$count", style = MaterialTheme.typography.labelMedium) },
                        modifier = Modifier.testTag("settings_concurrent_$count")
                    )
                }
            }
        }

        // Card 3: Speed Limiter Slider
        SubCard {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Speed Limiter", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = if (settings.speedLimitMbps == 0) "Unlimited" else "${settings.speedLimitMbps} MB/s",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.height(6.dp))
            Slider(
                value = settings.speedLimitMbps.toFloat(),
                onValueChange = { onSpeedLimitChange(it.roundToInt()) },
                valueRange = 0f..20f,
                steps = 19,
                modifier = Modifier.testTag("settings_speed_slider")
            )
            Text(
                "Slide to 0 for unlimited full bandwidth.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Card 4: Instant Download Start Toggle
        SubCard {
            ToggleLine(
                icon = Icons.Rounded.Bolt,
                accent = PulseEmerald,
                title = "Instant Download Start",
                subtitle = "Start immediately using your default quality",
                checked = settings.instantDownloadStart,
                onCheckedChange = onInstantStartChange,
                testTag = "settings_instant_start_switch"
            )
        }
    }
}

@Composable
private fun QualityCaptureSubPage(
    settings: EngineSettings,
    onPreferredQualityChange: (String) -> Unit,
    onAutoClipboardChange: (Boolean) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SubCard {
            Text("Default Video Resolution", style = MaterialTheme.typography.titleSmall)
            Text(
                "Used for Instant Start and pre-selection in Share Popup",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("Best", "4K", "1080p", "720p", "480p", "360p", "Audio").forEach { q ->
                    FilterChip(
                        selected = settings.preferredQuality == q,
                        onClick = { onPreferredQualityChange(q) },
                        label = { Text(q, style = MaterialTheme.typography.labelMedium) }
                    )
                }
            }
        }
        SubCard {
            ToggleLine(
                icon = Icons.Rounded.ContentPaste,
                accent = PulseAmber,
                title = "Auto-Detect Clipboard Links",
                subtitle = "Offer one-tap fetch when opening PulseDL with a copied URL",
                checked = settings.autoDetectClipboard,
                onCheckedChange = onAutoClipboardChange,
                testTag = "settings_clipboard_switch"
            )
        }
    }
}

@Composable
private fun NetworkAlertsSubPage(
    settings: EngineSettings,
    onWifiOnlyChange: (Boolean) -> Unit,
    onNotifyCompleteChange: (Boolean) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SubCard {
            ToggleLine(
                icon = Icons.Rounded.Wifi,
                accent = MaterialTheme.colorScheme.primary,
                title = "Wi-Fi Only Downloads",
                subtitle = "Pause transfers automatically when on mobile data",
                checked = settings.wifiOnly,
                onCheckedChange = onWifiOnlyChange,
                testTag = "settings_wifi_switch"
            )
        }
        SubCard {
            ToggleLine(
                icon = Icons.Rounded.NotificationsActive,
                accent = PulseEmerald,
                title = "Completion Notifications",
                subtitle = "Alert when background downloads finish saving",
                checked = settings.notifyOnComplete,
                onCheckedChange = onNotifyCompleteChange,
                testTag = "settings_notify_switch"
            )
        }
    }
}

@Composable
private fun AppearanceSubPage(
    darkMode: Boolean,
    onDarkModeChange: (Boolean) -> Unit
) {
    SubCard {
        ToggleLine(
            icon = Icons.Rounded.DarkMode,
            accent = PulseAmber,
            title = "Dark Obsidian Theme",
            subtitle = "Switch off for crisp daylight Cobalt theme",
            checked = darkMode,
            onCheckedChange = onDarkModeChange,
            testTag = "settings_theme_switch"
        )
    }
}

@Composable
private fun MaintenanceSubPage(
    totalCompleted: Int,
    onClearCompleted: () -> Unit,
    onClearFailed: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SubCard {
            Text("Saved History", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(4.dp))
            Text(
                "$totalCompleted completed records in queue history. Clearing history does not delete exported videos from Movies/PulseDL.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(14.dp))
            Button(
                onClick = onClearCompleted,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("settings_clear_completed")
            ) {
                Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Clear Completed History")
            }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = onClearFailed,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("settings_clear_failed")
            ) {
                Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Clear Failed Items")
            }
        }
    }
}

@Composable
private fun AboutSubPage() {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SubCard {
            InfoRow("App Name", "PulseDL")
            InfoRow("Version", "${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})")
            InfoRow("Developer", stringResource(R.string.developer_name))
            InfoRow("Android Support", "Android 7.0 – 16+ (API 24–37)")
            InfoRow("Engine", "Smart Auto-Tuned Multi-Stream • HLS")
            InfoRow("Network Safety", "Auto-pause & auto-resume on drops")
            InfoRow("Permissions", "Scoped Storage / Zero broad storage")
        }
        SubCard {
            Text("Platform Compatibility", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(6.dp))
            Text(
                "Supports direct MP4, WebM, MOV, MP3, M4A, adaptive HLS (.m3u8), and non-DRM streams detected on-device via layout-independent network and browser capture (with zero external servers). Encrypted or DRM-protected platforms like YouTube are not bypassed.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ToggleLine(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(accent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange, modifier = Modifier.testTag(testTag))
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        Text(
            value,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
