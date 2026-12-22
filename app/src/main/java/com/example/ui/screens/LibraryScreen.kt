package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.PersianDigits
import com.example.core.PersianSeason
import com.example.data.db.ArchiveCounts
import com.example.data.db.MessageEntity
import com.example.data.sync.SyncPhase
import com.example.data.sync.SyncUiState
import com.example.ui.SeasonFolderUi
import com.example.ui.components.EmptyStateView
import com.example.ui.components.LtrJalaliDateText
import com.example.ui.components.seasonIcon
import com.example.ui.theme.LocalGlassTokens

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    folders: List<SeasonFolderUi>,
    allMessages: List<MessageEntity>,
    messageNumbers: Map<Long, Int>,
    archiveCounts: ArchiveCounts,
    syncState: SyncUiState,
    lastReadMessage: MessageEntity?,
    compactHeader: Boolean,
    bottomContentPadding: androidx.compose.ui.unit.Dp,
    onRefresh: () -> Unit,
    onRetryFailed: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenFolder: (SeasonFolderUi) -> Unit,
    onOpenMessage: (Long) -> Unit,
    onToggleRead: (MessageEntity) -> Unit,
    onContinueReading: (MessageEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val groupedByYear = remember(folders) {
        val regular = folders.filter { !it.dateNeedsReview }
            .groupBy { it.year ?: 0 }
            .toSortedMap(compareByDescending { it })
        val needsReview = folders.firstOrNull { it.dateNeedsReview }
        regular to needsReview
    }

    PullToRefreshBox(
        isRefreshing = syncState.isRunning && syncState.phase == SyncPhase.CHECKING_LIST,
        onRefresh = onRefresh,
        modifier = modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("library_list"),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = if (compactHeader) 6.dp else 12.dp,
                bottom = bottomContentPadding + 16.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Header
            item(key = "header") {
                Row(
                    modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = if (compactHeader) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (archiveCounts.totalCount > 0) {
                            Text(
                                text = "${PersianDigits.toPersian(archiveCounts.totalCount)} پیام در آرشیو محلی • ${PersianDigits.toPersian(archiveCounts.savedCount)} متن آماده",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onRefresh,
                            modifier = Modifier.testTag("library_refresh_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = stringResource(R.string.action_refresh),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        IconButton(
                            onClick = onOpenSettings,
                            modifier = Modifier.testTag("library_settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Settings,
                                contentDescription = stringResource(R.string.nav_settings),
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }
                    }
                }
            }

            // Sync Status / Offline Indicator Card
            item(key = "sync_banner") {
                SyncStatusBanner(
                    syncState = syncState,
                    archiveCounts = archiveCounts,
                    onRetry = onRefresh,
                    onRetryFailed = onRetryFailed,
                    modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth()
                )
            }

            // Collapsible Full Archive Checklist (grouped by year & season with read/unread checkmarks)
            if (allMessages.isNotEmpty()) {
                item(key = "all_messages_checklist") {
                    AllMessagesChecklistAccordion(
                        allMessages = allMessages,
                        messageNumbers = messageNumbers,
                        onOpenMessage = onOpenMessage,
                        onToggleRead = onToggleRead,
                        modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth()
                    )
                }
            }

            // Continue Reading Card — ONLY shown after user actually begins reading!
            if (lastReadMessage != null) {
                item(key = "continue_reading") {
                    ContinueReadingCard(
                        message = lastReadMessage,
                        onClick = { onContinueReading(lastReadMessage) },
                        modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth()
                    )
                }
            }

            // Empty first-run state
            if (folders.isEmpty()) {
                item(key = "empty_library") {
                    EmptyStateView(
                        icon = Icons.Outlined.MenuBook,
                        title = stringResource(R.string.library_empty_title),
                        description = if (syncState.phase == SyncPhase.OFFLINE) {
                            stringResource(R.string.status_first_run_offline)
                        } else {
                            stringResource(R.string.library_empty_desc)
                        },
                        action = {
                            OutlinedButton(
                                onClick = onRefresh,
                                shape = RoundedCornerShape(22.dp),
                                modifier = Modifier.testTag("library_empty_retry_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.action_retry))
                            }
                        }
                    )
                }
            } else {
                // Years + dynamic season folders
                groupedByYear.first.forEach { (year, yearFolders) ->
                    item(key = "year_$year") {
                        Row(
                            modifier = Modifier
                                .widthIn(max = 680.dp)
                                .fillMaxWidth()
                                .padding(top = 6.dp, start = 4.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = PersianDigits.toPersian(year),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(1.dp)
                                    .background(MaterialTheme.colorScheme.outlineVariant)
                            )
                        }
                    }

                    items(yearFolders, key = { it.key }) { folder ->
                        SeasonFolderCard(
                            folder = folder,
                            onClick = { onOpenFolder(folder) },
                            modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth()
                        )
                    }
                }

                // Special folder ONLY shown when unparsed dates exist
                groupedByYear.second?.let { reviewFolder ->
                    item(key = "needs_review_header") {
                        Spacer(modifier = Modifier.height(4.dp))
                    }
                    item(key = reviewFolder.key) {
                        SeasonFolderCard(
                            folder = reviewFolder,
                            onClick = { onOpenFolder(reviewFolder) },
                            modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth()
                        )
                    }
                }
            }

            // Imam Hadi (AS) Cultural & Educational Complex Footer Logo (theme-adaptive tint)
            item(key = "imam_hadi_footer") {
                val tokens = LocalGlassTokens.current
                Column(
                    modifier = Modifier
                        .widthIn(max = 680.dp)
                        .fillMaxWidth()
                        .padding(top = 20.dp, bottom = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    HorizontalDivider(
                        modifier = Modifier.width(84.dp),
                        thickness = 1.dp,
                        color = tokens.accentGold.copy(alpha = 0.45f)
                    )
                    Spacer(modifier = Modifier.height(18.dp))
                    Image(
                        painter = painterResource(id = R.drawable.logo_imam_hadi),
                        contentDescription = stringResource(R.string.creator_line_3),
                        contentScale = ContentScale.Fit,
                        colorFilter = ColorFilter.tint(
                            if (tokens.isDark) MaterialTheme.colorScheme.primary.copy(alpha = 0.9f)
                            else MaterialTheme.colorScheme.primary.copy(alpha = 0.88f)
                        ),
                        modifier = Modifier
                            .widthIn(max = 220.dp)
                            .fillMaxWidth(0.62f)
                            .aspectRatio(1200f / 566f)
                            .testTag("library_imam_hadi_logo")
                    )
                }
            }
        }
    }
}

@Composable
private fun SyncStatusBanner(
    syncState: SyncUiState,
    archiveCounts: ArchiveCounts,
    onRetry: () -> Unit,
    onRetryFailed: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalGlassTokens.current

    // If archive has saved messages and is offline -> show subtle compact pill
    if (syncState.phase == SyncPhase.OFFLINE && archiveCounts.totalCount > 0) {
        Row(
            modifier = modifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CloudOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.status_offline_reading),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            TextButton(onClick = onRetry) {
                Text(stringResource(R.string.action_retry))
            }
        }
        return
    }

    // Active checking or downloading details progress
    if (syncState.isRunning) {
        val progressText = if (archiveCounts.totalCount > 0 && archiveCounts.pendingCount > 0) {
            stringResource(
                R.string.status_download_progress,
                PersianDigits.toPersian(archiveCounts.savedCount),
                PersianDigits.toPersian(archiveCounts.totalCount)
            )
        } else {
            stringResource(R.string.status_checking_list)
        }

        Surface(
            modifier = modifier,
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.22f))
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = progressText,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                if (archiveCounts.totalCount > 0) {
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = {
                            (archiveCounts.savedCount.toFloat() / archiveCounts.totalCount.toFloat())
                                .coerceIn(0f, 1f)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f)
                    )
                }
            }
        }
        return
    }

    // Error / Rate Limited / Access Denied / Invalid Structure
    if (syncState.phase in setOf(
            SyncPhase.ERROR,
            SyncPhase.RATE_LIMITED,
            SyncPhase.ACCESS_DENIED,
            SyncPhase.INVALID_STRUCTURE
        ) || archiveCounts.failedCount > 0
    ) {
        val message = syncState.lastErrorFa
            ?: "دریافت متن ${PersianDigits.toPersian(archiveCounts.failedCount)} پیام ناموفق بود."
        Surface(
            modifier = modifier,
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.error.copy(alpha = 0.08f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.3f))
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.Top) {
                    Icon(
                        imageVector = if (syncState.phase == SyncPhase.INVALID_STRUCTURE) {
                            Icons.Outlined.WarningAmber
                        } else {
                            Icons.Outlined.ErrorOutline
                        },
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp).padding(top = 2.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = if (archiveCounts.failedCount > 0) onRetryFailed else onRetry,
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.primary)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Sync,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            if (archiveCounts.failedCount > 0) {
                                stringResource(R.string.status_retry_failed)
                            } else {
                                stringResource(R.string.action_retry)
                            }
                        )
                    }
                }
            }
        }
        return
    }

    // First-run offline message when empty
    if (syncState.phase == SyncPhase.OFFLINE && archiveCounts.totalCount == 0) {
        Surface(
            modifier = modifier,
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.CloudOff,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.status_first_run_offline),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        return
    }

    // Quiet up-to-date pill when saved & clean
    if (syncState.phase == SyncPhase.UP_TO_DATE && archiveCounts.totalCount > 0) {
        Row(
            modifier = modifier,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Outlined.CloudDone,
                contentDescription = null,
                tint = tokens.accentGold,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.status_up_to_date),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ContinueReadingCard(
    message: MessageEntity,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalGlassTokens.current
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .clickable(onClick = onClick)
            .testTag("continue_reading_card"),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, tokens.accentGold.copy(alpha = 0.4f))
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.continue_reading),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary
                )
                if (message.dateFormatted.isNotBlank()) {
                    LtrJalaliDateText(
                        dateText = message.dateFormatted,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = message.displayTitle,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (message.readingProgressFraction > 0.01f) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LinearProgressIndicator(
                        progress = { message.readingProgressFraction.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .weight(1f)
                            .height(4.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "${PersianDigits.toPersian((message.readingProgressFraction * 100).toInt())}٪",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                    )
                }
            }
        }
    }
}

@Composable
private fun SeasonFolderCard(
    folder: SeasonFolderUi,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalGlassTokens.current
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .testTag("season_folder_${folder.key}"),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (folder.dateNeedsReview) {
                MaterialTheme.colorScheme.error.copy(alpha = 0.35f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(
                        if (folder.dateNeedsReview) {
                            MaterialTheme.colorScheme.error.copy(alpha = 0.1f)
                        } else {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = seasonIcon(folder.season),
                    contentDescription = null,
                    tint = if (folder.dateNeedsReview) {
                        MaterialTheme.colorScheme.error
                    } else {
                        tokens.accentGold
                    },
                    modifier = Modifier.size(22.dp)
                )
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = folder.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(
                            R.string.count_messages,
                            PersianDigits.toPersian(folder.totalCount)
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (folder.unreadCount > 0) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.count_unread,
                                    PersianDigits.toPersian(folder.unreadCount)
                                ),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    } else {
                        Text(
                            text = stringResource(R.string.all_read),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                        )
                    }
                }
            }

            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

private data class ChecklistSeasonGroup(
    val key: String,
    val title: String,
    val messages: List<MessageEntity>
)

private data class ChecklistYearGroup(
    val key: String,
    val yearTitle: String,
    val seasons: List<ChecklistSeasonGroup>
)

@Composable
private fun AllMessagesChecklistAccordion(
    allMessages: List<MessageEntity>,
    messageNumbers: Map<Long, Int>,
    onOpenMessage: (Long) -> Unit,
    onToggleRead: (MessageEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalGlassTokens.current
    var expanded by rememberSaveable { mutableStateOf(false) }

    val readCount = remember(allMessages) { allMessages.count { it.isRead } }
    val totalCount = allMessages.size
    val progress = if (totalCount > 0) readCount.toFloat() / totalCount.toFloat() else 0f

    val grouped = remember(allMessages) {
        val regular = allMessages.filter { !it.dateNeedsReview && it.jalaliYear != null }
            .groupBy { it.jalaliYear!! }
            .toSortedMap(compareByDescending { it })
            .map { (year, yearMsgs) ->
                val seasonGroups = yearMsgs
                    .groupBy { it.seasonCode ?: PersianSeason.AUTUMN.code }
                    .toSortedMap(compareByDescending { it })
                    .map { (seasonCode, msgs) ->
                        val season = PersianSeason.fromCode(seasonCode)
                        ChecklistSeasonGroup(
                            key = "${year}_${seasonCode}",
                            title = "${season?.labelFa ?: "نامشخص"} ${PersianDigits.toPersian(year)}",
                            messages = msgs.sortedByDescending { it.sortKey }
                        )
                    }
                ChecklistYearGroup(
                    key = "y_$year",
                    yearTitle = PersianDigits.toPersian(year),
                    seasons = seasonGroups
                )
            }

        val reviewMsgs = allMessages.filter { it.dateNeedsReview || it.jalaliYear == null }
        if (reviewMsgs.isNotEmpty()) {
            regular + ChecklistYearGroup(
                key = "y_review",
                yearTitle = "نیازمند بررسی تاریخ",
                seasons = listOf(
                    ChecklistSeasonGroup(
                        key = "s_review",
                        title = "تاریخ نامشخص",
                        messages = reviewMsgs
                    )
                )
            )
        } else regular
    }

    Surface(
        modifier = modifier.testTag("library_checklist_accordion"),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, tokens.accentGold.copy(alpha = 0.45f))
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .testTag("library_checklist_toggle"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.FormatListBulleted,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(21.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.library_checklist_title),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stringResource(
                            R.string.library_checklist_progress,
                            PersianDigits.toPersian(readCount),
                            PersianDigits.toPersian(totalCount)
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = if (expanded) "بستن فهرست" else "باز کردن فهرست",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(26.dp)
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(),
                exit = shrinkVertically()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    grouped.forEach { yearGroup ->
                        Text(
                            text = yearGroup.yearTitle,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 6.dp, start = 4.dp, end = 4.dp)
                        )
                        yearGroup.seasons.forEach { seasonGroup ->
                            val seasonRead = seasonGroup.messages.count { it.isRead }
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = seasonGroup.title,
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "${PersianDigits.toPersian(seasonRead)}/${PersianDigits.toPersian(seasonGroup.messages.size)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    seasonGroup.messages.forEachIndexed { idx, msg ->
                                        if (idx > 0) {
                                            HorizontalDivider(
                                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                                                modifier = Modifier.padding(horizontal = 12.dp)
                                            )
                                        }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { onOpenMessage(msg.id) }
                                                .padding(start = 2.dp, end = 12.dp, top = 4.dp, bottom = 4.dp)
                                                .testTag("checklist_row_${msg.id}"),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            IconButton(
                                                onClick = { onToggleRead(msg) },
                                                modifier = Modifier.testTag("checklist_toggle_${msg.id}")
                                            ) {
                                                Icon(
                                                    imageVector = if (msg.isRead) Icons.Filled.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                                                    contentDescription = stringResource(
                                                        if (msg.isRead) R.string.reader_mark_unread else R.string.reader_mark_read
                                                    ),
                                                    tint = if (msg.isRead) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(22.dp)
                                                )
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                val msgNum = messageNumbers[msg.id]
                                                if (msgNum != null) {
                                                    Text(
                                                        text = stringResource(R.string.message_number_label, PersianDigits.toPersian(msgNum)),
                                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                        color = MaterialTheme.colorScheme.primary
                                                    )
                                                }
                                                Text(
                                                    text = msg.displayTitle,
                                                    style = MaterialTheme.typography.bodySmall.copy(
                                                        fontWeight = if (msg.isRead) FontWeight.Normal else FontWeight.SemiBold
                                                    ),
                                                    color = if (msg.isRead) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                if (msg.dateFormatted.isNotBlank()) {
                                                    LtrJalaliDateText(
                                                        dateText = msg.dateFormatted,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                                                    )
                                                }
                                                if (msg.isRead) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.DoneAll,
                                                        contentDescription = stringResource(R.string.reader_mark_read),
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.padding(top = 1.dp).size(13.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
