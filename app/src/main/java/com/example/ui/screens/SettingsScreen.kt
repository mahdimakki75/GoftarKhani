package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.core.JalaliCalendar
import com.example.core.PersianDigits
import com.example.data.backup.BackupImportReport
import com.example.data.db.ArchiveCounts
import com.example.data.db.SyncLogEntity
import com.example.data.db.SyncStatusEntity
import com.example.data.prefs.AppThemeMode
import com.example.data.prefs.ReaderSettings
import com.example.data.sync.SyncUiState
import com.example.ui.CloudBackupUiState
import com.example.ui.theme.LocalGlassTokens
import com.google.firebase.auth.FirebaseUser
import java.util.Locale

@Composable
fun SettingsScreen(
    settings: ReaderSettings,
    archiveCounts: ArchiveCounts,
    syncState: SyncUiState,
    syncStatusEntity: SyncStatusEntity?,
    syncLogs: List<SyncLogEntity>,
    backupReport: BackupImportReport?,
    currentUser: FirebaseUser?,
    cloudState: CloudBackupUiState,
    isSigningIn: Boolean,
    authErrorFa: String?,
    onBack: () -> Unit,
    onChangeThemeMode: (AppThemeMode) -> Unit,
    onChangeFontSize: (Float) -> Unit,
    onChangeUiFontScale: (Float) -> Unit,
    onChangeLineHeight: (Float) -> Unit,
    onChangeMargin: (Int) -> Unit,
    onChangeReduceTransparency: (Boolean) -> Unit,
    onChangeReduceMotion: (Boolean) -> Unit,
    onSignInGoogle: () -> Unit,
    onSignOutGoogle: () -> Unit,
    onToggleAutoCloudBackup: (Boolean) -> Unit,
    onCloudBackupNow: () -> Unit,
    onCloudRestoreNow: () -> Unit,
    onSyncNow: () -> Unit,
    onRecheckAllTexts: () -> Unit,
    onRetryFailed: () -> Unit,
    onExportJson: () -> Unit,
    onImportJson: () -> Unit,
    onExportMarkdown: () -> Unit,
    onDismissBackupReport: () -> Unit,
    onReplayOnboarding: () -> Unit,
    onOpenExternalUrl: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalGlassTokens.current
    var showLogsDialog by rememberSaveable { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxSize()) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("settings_back_button")) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = stringResource(R.string.action_back)
                )
            }
            Text(
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Appearance & Reading Settings
            SettingsCard(title = stringResource(R.string.settings_appearance)) {
                Text(stringResource(R.string.settings_theme_mode), style = MaterialTheme.typography.labelLarge)
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AppThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.themeMode == mode,
                            onClick = { onChangeThemeMode(mode) },
                            label = { Text(mode.labelFa) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "${stringResource(R.string.settings_font_size)}: ${PersianDigits.toPersian(settings.fontSizeSp.toInt())}",
                    style = MaterialTheme.typography.labelLarge
                )
                Slider(
                    value = settings.fontSizeSp,
                    onValueChange = onChangeFontSize,
                    valueRange = 13f..26f
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "${stringResource(R.string.settings_ui_font_scale)}: ${PersianDigits.toPersian((settings.uiFontScale * 100).toInt())}٪",
                        style = MaterialTheme.typography.labelLarge
                    )
                    if (kotlin.math.abs(settings.uiFontScale - 1.0f) > 0.01f) {
                        TextButton(
                            onClick = { onChangeUiFontScale(1.0f) },
                            modifier = Modifier.testTag("settings_ui_font_reset_button")
                        ) {
                            Text(stringResource(R.string.settings_ui_font_reset), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                Text(
                    text = stringResource(R.string.settings_ui_font_scale_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Slider(
                    value = settings.uiFontScale,
                    onValueChange = onChangeUiFontScale,
                    valueRange = 0.85f..1.35f,
                    modifier = Modifier.testTag("settings_ui_font_scale_slider")
                )

                Text(
                    text = "${stringResource(R.string.settings_line_height)}: ${PersianDigits.toPersian(String.format(Locale.US, "%.1f", settings.lineHeightMultiplier))}",
                    style = MaterialTheme.typography.labelLarge
                )
                Slider(
                    value = settings.lineHeightMultiplier,
                    onValueChange = onChangeLineHeight,
                    valueRange = 1.4f..2.2f
                )

                Text(
                    text = "${stringResource(R.string.settings_margin)}: ${PersianDigits.toPersian(settings.horizontalMarginDp)}",
                    style = MaterialTheme.typography.labelLarge
                )
                Slider(
                    value = settings.horizontalMarginDp.toFloat(),
                    onValueChange = { onChangeMargin(it.toInt()) },
                    valueRange = 12f..36f
                )

                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(stringResource(R.string.settings_reduce_transparency), style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = settings.reduceTransparency,
                        onCheckedChange = onChangeReduceTransparency
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(stringResource(R.string.settings_reduce_motion), style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = settings.reduceMotion,
                        onCheckedChange = onChangeReduceMotion
                    )
                }
            }

            // 2. Sync & Direct Connection Diagnostics
            SettingsCard(title = stringResource(R.string.settings_sync_section)) {
                Text(
                    text = stringResource(R.string.settings_sync_direct_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))

                val lastCheckStr = syncStatusEntity?.lastSuccessfulListCheckAt?.let {
                    JalaliCalendar.formatTimestampForDisplay(it)
                }
                Text(
                    text = if (lastCheckStr.isNullOrBlank()) {
                        stringResource(R.string.status_never_checked)
                    } else {
                        stringResource(R.string.status_last_check, lastCheckStr)
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CountPill(
                        label = stringResource(R.string.status_ready_count, PersianDigits.toPersian(archiveCounts.savedCount)),
                        modifier = Modifier.weight(1f)
                    )
                    CountPill(
                        label = stringResource(R.string.status_pending_count, PersianDigits.toPersian(archiveCounts.pendingCount)),
                        modifier = Modifier.weight(1f)
                    )
                    CountPill(
                        label = stringResource(R.string.status_failed_count, PersianDigits.toPersian(archiveCounts.failedCount)),
                        isError = archiveCounts.failedCount > 0,
                        modifier = Modifier.weight(1f)
                    )
                }

                if (!syncState.lastErrorFa.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = syncState.lastErrorFa,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = onSyncNow,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth().testTag("settings_sync_now_button")
                ) {
                    Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.settings_sync_now))
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onRecheckAllTexts,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.weight(1f).testTag("settings_recheck_texts_button")
                    ) {
                        Text(stringResource(R.string.status_recheck_texts), style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                    if (archiveCounts.failedCount > 0) {
                        OutlinedButton(
                            onClick = onRetryFailed,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(R.string.action_retry), style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
                TextButton(
                    onClick = { showLogsDialog = true },
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text(stringResource(R.string.settings_sync_logs))
                }
            }

            // 3. Google Account & Automatic Cloud Backup (Optional, User-Scoped)
            SettingsCard(title = stringResource(R.string.settings_cloud_section)) {
                Text(
                    text = stringResource(R.string.settings_cloud_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))

                if (currentUser == null) {
                    if (!authErrorFa.isNullOrBlank()) {
                        Text(
                            text = authErrorFa,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    Button(
                        onClick = onSignInGoogle,
                        enabled = !isSigningIn,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("settings_google_sign_in_button")
                    ) {
                        if (isSigningIn) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.AccountCircle,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.settings_cloud_sign_in))
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CloudDone,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = currentUser.displayName?.takeIf { it.isNotBlank() } ?: "حساب گوگل متصل است",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = currentUser.email.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.settings_cloud_auto_toggle),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = settings.autoCloudBackupEnabled,
                            onCheckedChange = onToggleAutoCloudBackup,
                            modifier = Modifier.testTag("settings_cloud_auto_switch")
                        )
                    }

                    cloudState.lastBackupAtMs?.let { ts ->
                        Text(
                            text = "آخرین پشتیبان‌گیری ابری: ${JalaliCalendar.formatTimestampForDisplay(ts)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                    }
                    cloudState.lastStatusMessageFa?.let { status ->
                        Text(
                            text = status,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                    }
                    cloudState.lastErrorFa?.let { err ->
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onCloudBackupNow,
                            enabled = !cloudState.isSyncing,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.weight(1f).testTag("settings_cloud_backup_now_button")
                        ) {
                            if (cloudState.isSyncing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            } else {
                                Icon(Icons.Outlined.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.settings_cloud_backup_now),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1
                            )
                        }
                        OutlinedButton(
                            onClick = onCloudRestoreNow,
                            enabled = !cloudState.isSyncing,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.weight(1f).testTag("settings_cloud_restore_now_button")
                        ) {
                            Icon(Icons.Outlined.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.settings_cloud_restore_now),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1
                            )
                        }
                    }

                    TextButton(
                        onClick = onSignOutGoogle,
                        enabled = !cloudState.isSyncing,
                        modifier = Modifier.align(Alignment.End).testTag("settings_google_sign_out_button")
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.settings_cloud_sign_out))
                    }
                }
            }

            // 4. Local Backup & Restore (JSON + Markdown)
            SettingsCard(title = stringResource(R.string.settings_backup_section)) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                    border = BorderStroke(1.dp, tokens.accentGold.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.WarningAmber,
                            contentDescription = null,
                            tint = tokens.accentGold,
                            modifier = Modifier.size(18.dp).padding(top = 2.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.settings_backup_warning),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(
                    onClick = onExportJson,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth().testTag("settings_export_json_button")
                ) {
                    Icon(Icons.Outlined.Upload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.settings_export_json))
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onImportJson,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth().testTag("settings_import_json_button")
                ) {
                    Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.settings_import_json))
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onExportMarkdown,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth().testTag("settings_export_md_button")
                ) {
                    Icon(Icons.Outlined.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.settings_export_md))
                }
            }

            // 4. About App — Creator Attribution strictly separated from Content Source!
            SettingsCard(title = stringResource(R.string.settings_about_section)) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.logo_goftarkhani_mark),
                        contentDescription = stringResource(R.string.welcome_logo_desc),
                        contentScale = ContentScale.Fit,
                        colorFilter = if (tokens.isDark) {
                            ColorFilter.tint(MaterialTheme.colorScheme.primary)
                        } else null,
                        modifier = Modifier.width(128.dp).aspectRatio(1.45f)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = stringResource(R.string.settings_version, PersianDigits.toPersian(BuildConfig.VERSION_NAME)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    HorizontalDivider(color = tokens.accentGold.copy(alpha = 0.4f), modifier = Modifier.width(80.dp))
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.settings_creator_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.creator_line_1),
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = stringResource(R.string.creator_line_2),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = stringResource(R.string.creator_line_3),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = stringResource(R.string.settings_source_label),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = stringResource(R.string.settings_source_url),
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    val eitaaUrl = stringResource(R.string.settings_eitaa_url)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.52f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onOpenExternalUrl(eitaaUrl) }
                            .testTag("settings_eitaa_channel_button")
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.settings_eitaa_label),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = eitaaUrl,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    val imamHadiUrl = stringResource(R.string.settings_imam_hadi_eitaa_url)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onOpenExternalUrl(imamHadiUrl) }
                            .testTag("settings_imam_hadi_eitaa_button")
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.settings_imam_hadi_eitaa_label),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = imamHadiUrl,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = onReplayOnboarding,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_replay_onboarding_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.HelpOutline,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("مشاهدهٔ دوبارهٔ آموزش برنامه")
                    }
                }
            }

            Spacer(modifier = Modifier.height(28.dp))
        }
    }

    if (showLogsDialog) {
        AlertDialog(
            onDismissRequest = { showLogsDialog = false },
            title = { Text(stringResource(R.string.settings_sync_logs)) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (syncLogs.isEmpty()) {
                        Text("هنوز گزارشی ثبت نشده است.")
                    } else {
                        syncLogs.take(40).forEach { log ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                                    .padding(8.dp)
                            ) {
                                Text(
                                    text = "${JalaliCalendar.formatTimestampForDisplay(log.createdAt)} • ${log.eventType}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = log.message,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLogsDialog = false }) {
                    Text(stringResource(R.string.action_close))
                }
            }
        )
    }

    if (backupReport != null) {
        AlertDialog(
            onDismissRequest = onDismissBackupReport,
            title = { Text("نتیجهٔ بازیابی پشتیبان") },
            text = {
                if (!backupReport.errorFa.isNullOrBlank()) {
                    Text(backupReport.errorFa, color = MaterialTheme.colorScheme.error)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("یادداشت‌های واردشده: ${PersianDigits.toPersian(backupReport.importedAnnotations)}")
                        Text("موارد تکراریِ نادیده‌گرفته‌شده: ${PersianDigits.toPersian(backupReport.skippedDuplicates)}")
                        Text("تعارض‌های نگه‌داری‌شده برای بررسی: ${PersianDigits.toPersian(backupReport.conflictsPreserved)}")
                        Text("نشان‌های واردشده: ${PersianDigits.toPersian(backupReport.importedBookmarks)}")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onDismissBackupReport) {
                    Text(stringResource(R.string.action_confirm))
                }
            }
        )
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    Surface(
        modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun CountPill(
    label: String,
    isError: Boolean = false,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (isError) {
                    MaterialTheme.colorScheme.error.copy(alpha = 0.1f)
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f)
                }
            )
            .padding(horizontal = 8.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
    }
}
