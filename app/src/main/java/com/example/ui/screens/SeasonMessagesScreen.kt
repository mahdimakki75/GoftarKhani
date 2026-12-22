package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.PersianDigits
import com.example.data.db.ContentStatus
import com.example.data.db.MessageEntity
import com.example.ui.SeasonFilter
import com.example.ui.SeasonFolderUi
import com.example.ui.components.EmptyStateView
import com.example.ui.components.LtrJalaliDateText
import com.example.ui.theme.LocalGlassTokens

@Composable
fun SeasonMessagesScreen(
    folder: SeasonFolderUi,
    messages: List<MessageEntity>,
    filter: SeasonFilter,
    selectedMessageId: Long?,
    messageNumbers: Map<Long, Int>,
    bottomContentPadding: androidx.compose.ui.unit.Dp,
    onFilterChanged: (SeasonFilter) -> Unit,
    onBack: () -> Unit,
    onOpenMessage: (MessageEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val filteredMessages = remember(messages, filter) {
        when (filter) {
            SeasonFilter.ALL -> messages
            SeasonFilter.UNREAD -> messages.filter { !it.isRead }
            SeasonFilter.BOOKMARKED -> messages.filter { it.isBookmarked }
        }
    }

    Column(
        modifier = modifier.fillMaxSize()
    ) {
        // Header + Back + Title + Count
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("season_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = stringResource(R.string.action_back),
                    tint = MaterialTheme.colorScheme.onBackground
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = folder.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(
                        R.string.count_messages,
                        PersianDigits.toPersian(messages.size)
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Filter Chips: همه / خوانده‌نشده / نشان‌شده
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SeasonFilterChip(
                label = stringResource(R.string.filter_all),
                selected = filter == SeasonFilter.ALL,
                onClick = { onFilterChanged(SeasonFilter.ALL) },
                testTag = "filter_all"
            )
            SeasonFilterChip(
                label = stringResource(R.string.filter_unread),
                selected = filter == SeasonFilter.UNREAD,
                onClick = { onFilterChanged(SeasonFilter.UNREAD) },
                testTag = "filter_unread"
            )
            SeasonFilterChip(
                label = stringResource(R.string.filter_bookmarked),
                selected = filter == SeasonFilter.BOOKMARKED,
                onClick = { onFilterChanged(SeasonFilter.BOOKMARKED) },
                testTag = "filter_bookmarked"
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        if (filteredMessages.isEmpty()) {
            EmptyStateView(
                icon = Icons.Outlined.FilterList,
                title = stringResource(R.string.season_empty_filtered),
                description = ""
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("season_messages_list"),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 4.dp,
                    bottom = bottomContentPadding + 16.dp
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                items(filteredMessages, key = { it.id }) { msg ->
                    MessageListRow(
                        message = msg,
                        messageNumber = messageNumbers[msg.id],
                        isSelected = selectedMessageId == msg.id,
                        onClick = { onOpenMessage(msg) },
                        modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun SeasonFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium
            )
        },
        shape = RoundedCornerShape(18.dp),
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.primary
        ),
        modifier = Modifier.testTag(testTag)
    )
}

/**
 * Strictly follows prompt layout rules:
 * - From right: FIRST the LTR-formatted Jalali date, beside it the bold title.
 * - Directly below title: ONLY existing description (no blank gap, no dash, no "بدون توضیح").
 * - If BOTH preTitle and lead exist -> show preTitle + expandable lead without duplication.
 * - If ONLY one exists -> show that one.
 * - If NEITHER exists -> keep row compact!
 */
@Composable
fun MessageListRow(
    message: MessageEntity,
    messageNumber: Int? = null,
    isSelected: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalGlassTokens.current
    var leadExpanded by rememberSaveable(message.id) { mutableStateOf(false) }

    val preTitle = message.preTitle?.trim()?.takeIf { it.isNotEmpty() && it != message.title.trim() }
    val lead = message.lead?.trim()?.takeIf { it.isNotEmpty() && it != preTitle && it != message.title.trim() }
    val hasBoth = preTitle != null && lead != null
    val hasAnyDesc = preTitle != null || lead != null

    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .testTag("message_row_${message.sourceKey}"),
        shape = RoundedCornerShape(20.dp),
        color = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            // Top row: Date FIRST (right side in RTL), Title beside it (wraps neatly beneath itself!)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                // First element: Message number ABOVE Jalali date + subtle read checkmark BELOW date
                Column(
                    horizontalAlignment = Alignment.Start,
                    modifier = Modifier.padding(top = 1.dp, end = 10.dp)
                ) {
                    if (messageNumber != null) {
                        Text(
                            text = stringResource(R.string.message_number_label, PersianDigits.toPersian(messageNumber)),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(1.dp))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (!message.isRead) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                        }
                        if (message.dateFormatted.isNotBlank()) {
                            LtrJalaliDateText(
                                dateText = message.dateFormatted,
                                color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                            )
                        } else {
                            Text(
                                text = stringResource(R.string.status_needs_review),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    if (message.isRead) {
                        Icon(
                            imageVector = Icons.Rounded.DoneAll,
                            contentDescription = stringResource(R.string.reader_mark_read),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .padding(top = 3.dp)
                                .size(14.dp)
                        )
                    }
                }

                // Title & optional existing description stacked together so wraps stay aligned under title!
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = message.displayTitle,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = if (message.isRead) FontWeight.Medium else FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    if (hasAnyDesc) {
                        Spacer(modifier = Modifier.height(4.dp))
                        if (hasBoth) {
                            Text(
                                text = preTitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            AnimatedVisibility(visible = leadExpanded) {
                                Text(
                                    text = lead,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { leadExpanded = !leadExpanded }
                                    .padding(vertical = 4.dp, horizontal = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (leadExpanded) {
                                        stringResource(R.string.action_hide_lead)
                                    } else {
                                        stringResource(R.string.action_show_lead)
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Icon(
                                    imageVector = if (leadExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        } else {
                            Text(
                                text = preTitle ?: lead.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Trailing compact status indicators (bookmark / pending / error)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(start = 6.dp)
                ) {
                    if (message.isBookmarked) {
                        Icon(
                            imageVector = Icons.Filled.Bookmark,
                            contentDescription = stringResource(R.string.filter_bookmarked),
                            tint = tokens.accentGold,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    when (message.contentStatus) {
                        ContentStatus.PENDING.name, ContentStatus.FETCHING.name -> Icon(
                            imageVector = Icons.Outlined.CloudDownload,
                            contentDescription = stringResource(R.string.status_pending),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                            modifier = Modifier.size(16.dp)
                        )
                        ContentStatus.FAILED.name, ContentStatus.NEEDS_REVIEW.name -> Icon(
                            imageVector = Icons.Outlined.ErrorOutline,
                            contentDescription = stringResource(R.string.status_failed),
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}
