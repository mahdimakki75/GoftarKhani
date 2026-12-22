package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.Article
import androidx.compose.material.icons.outlined.BookmarkRemove
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.PersianDigits
import com.example.core.PersianSeason
import com.example.core.PersianTextNormalizer
import com.example.data.db.AnchorStatus
import com.example.data.db.AnnotationKind
import com.example.data.db.AnnotationWithMessage
import com.example.data.db.HighlightColor
import com.example.data.db.MessageEntity
import com.example.ui.NotesContentFilter
import com.example.ui.components.EmptyStateView
import com.example.ui.components.LtrJalaliDateText
import com.example.ui.theme.LocalGlassTokens
import com.example.ui.theme.highlightFillColor
import com.example.ui.theme.highlightSwatchColor

private data class MessageAnnotationsGroup(
    val messageId: Long,
    val messageTitle: String,
    val messageDateFormatted: String,
    val items: List<AnnotationWithMessage>,
    val latestUpdatedAt: Long,
    val hasPinned: Boolean,
    val needsReviewCount: Int,
    val notesCount: Int,
    val highlightsCount: Int,
    val underlinesCount: Int
)

@Composable
fun NotesScreen(
    annotations: List<AnnotationWithMessage>,
    bookmarkedMessages: List<MessageEntity>,
    contentFilter: NotesContentFilter,
    query: String,
    yearFilter: Int?,
    seasonFilter: PersianSeason?,
    colorFilter: HighlightColor?,
    tagFilter: String?,
    onlyNeedsReview: Boolean,
    bottomContentPadding: androidx.compose.ui.unit.Dp,
    onContentFilterChanged: (NotesContentFilter) -> Unit,
    onQueryChanged: (String) -> Unit,
    onYearFilterChanged: (Int?) -> Unit,
    onSeasonFilterChanged: (PersianSeason?) -> Unit,
    onColorFilterChanged: (HighlightColor?) -> Unit,
    onTagFilterChanged: (String?) -> Unit,
    onNeedsReviewFilterChanged: (Boolean) -> Unit,
    onJumpToAnnotation: (AnnotationWithMessage) -> Unit,
    onOpenBookmarkedMessage: (MessageEntity) -> Unit,
    onToggleBookmark: (MessageEntity) -> Unit,
    onTogglePin: (Long, Boolean) -> Unit,
    onShareAnnotation: (AnnotationWithMessage) -> Unit,
    onDeleteWithUndo: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val availableYears = remember(annotations, bookmarkedMessages) {
        (annotations.mapNotNull { it.messageYear } + bookmarkedMessages.mapNotNull { it.jalaliYear })
            .distinct()
            .sortedDescending()
    }
    val availableTags = remember(annotations) {
        annotations.flatMap { ann ->
            ann.tagsCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        }.distinct().sorted()
    }
    val hasNeedsReview = remember(annotations) {
        annotations.any { it.anchorStatus == AnchorStatus.NEEDS_REVIEW.name }
    }

    val filteredAnnotations = remember(
        annotations, contentFilter, query, yearFilter, seasonFilter, colorFilter, tagFilter, onlyNeedsReview
    ) {
        if (contentFilter == NotesContentFilter.BOOKMARKS) return@remember emptyList()
        val normQuery = PersianTextNormalizer.normalizeForSearch(query)
        annotations.filter { item ->
            when (contentFilter) {
                NotesContentFilter.HIGHLIGHTS ->
                    if (item.kind != AnnotationKind.HIGHLIGHT.name) return@filter false
                NotesContentFilter.UNDERLINES ->
                    if (item.kind != AnnotationKind.UNDERLINE.name) return@filter false
                NotesContentFilter.NOTES ->
                    if (item.noteText.isNullOrBlank() && item.kind != AnnotationKind.NOTE.name) return@filter false
                NotesContentFilter.ALL -> Unit
                NotesContentFilter.BOOKMARKS -> return@filter false
            }
            if (yearFilter != null && item.messageYear != yearFilter) return@filter false
            if (seasonFilter != null && item.messageSeasonCode != seasonFilter.code) return@filter false
            if (colorFilter != null && item.colorKey != colorFilter.key) return@filter false
            if (onlyNeedsReview && item.anchorStatus != AnchorStatus.NEEDS_REVIEW.name) return@filter false
            if (!tagFilter.isNullOrBlank()) {
                val itemTags = item.tagsCsv.split(",").map { it.trim() }
                if (tagFilter !in itemTags) return@filter false
            }
            if (normQuery.isNotBlank()) {
                val blob = PersianTextNormalizer.normalizeForSearch(
                    "${item.messageTitle} ${item.selectedQuote} ${item.noteText.orEmpty()} ${item.tagsCsv}"
                )
                if (!blob.contains(normQuery)) return@filter false
            }
            true
        }
    }

    val groupedByMessage = remember(filteredAnnotations) {
        filteredAnnotations
            .groupBy { it.messageId }
            .map { (msgId, rawItems) ->
                val sortedItems = rawItems.sortedWith(
                    compareByDescending<AnnotationWithMessage> { it.isPinned }
                        .thenBy { it.startOffset }
                        .thenByDescending { it.updatedAt }
                )
                val first = sortedItems.first()
                MessageAnnotationsGroup(
                    messageId = msgId,
                    messageTitle = first.messageTitle,
                    messageDateFormatted = first.messageDateFormatted,
                    items = sortedItems,
                    latestUpdatedAt = sortedItems.maxOfOrNull { it.updatedAt } ?: 0L,
                    hasPinned = sortedItems.any { it.isPinned },
                    needsReviewCount = sortedItems.count { it.anchorStatus == AnchorStatus.NEEDS_REVIEW.name },
                    notesCount = sortedItems.count { !it.noteText.isNullOrBlank() || it.kind == AnnotationKind.NOTE.name },
                    highlightsCount = sortedItems.count { it.noteText.isNullOrBlank() && it.kind == AnnotationKind.HIGHLIGHT.name },
                    underlinesCount = sortedItems.count { it.noteText.isNullOrBlank() && it.kind == AnnotationKind.UNDERLINE.name }
                )
            }
            .sortedWith(
                compareByDescending<MessageAnnotationsGroup> { it.hasPinned }
                    .thenByDescending { it.latestUpdatedAt }
            )
    }

    val filteredBookmarks = remember(
        bookmarkedMessages, contentFilter, query, yearFilter, seasonFilter, colorFilter, tagFilter, onlyNeedsReview
    ) {
        val showBookmarks = contentFilter == NotesContentFilter.ALL || contentFilter == NotesContentFilter.BOOKMARKS
        if (!showBookmarks || colorFilter != null || !tagFilter.isNullOrBlank() || onlyNeedsReview) {
            return@remember emptyList()
        }
        val normQuery = PersianTextNormalizer.normalizeForSearch(query)
        bookmarkedMessages.filter { msg ->
            if (yearFilter != null && msg.jalaliYear != yearFilter) return@filter false
            if (seasonFilter != null && msg.seasonCode != seasonFilter.code) return@filter false
            if (normQuery.isNotBlank()) {
                val blob = PersianTextNormalizer.normalizeForSearch("${msg.title} ${msg.lead.orEmpty()} ${msg.dateFormatted}")
                if (!blob.contains(normQuery)) return@filter false
            }
            true
        }
    }

    // Collapsible state per source message (all collapsed by default for clean browsing; auto-expanded while searching)
    val expandedMessageIds = remember { mutableStateMapOf<Long, Boolean>() }
    var bookmarksExpanded by rememberSaveable { mutableStateOf(false) }

    val hasAnyItem = annotations.isNotEmpty() || bookmarkedMessages.isNotEmpty()
    val isEmptyResult = groupedByMessage.isEmpty() && filteredBookmarks.isEmpty()
    val autoExpandOnSearch = query.trim().length >= 2

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(top = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            Text(
                text = stringResource(R.string.notes_title),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChanged,
                placeholder = { Text(stringResource(R.string.notes_search_hint)) },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { onQueryChanged("") }) {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_close))
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth().testTag("notes_search_input")
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Primary Content Type Filter Bar
        Row(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            NotesContentFilter.entries.forEach { tab ->
                val badgeCount = when (tab) {
                    NotesContentFilter.ALL -> annotations.size + bookmarkedMessages.size
                    NotesContentFilter.BOOKMARKS -> bookmarkedMessages.size
                    NotesContentFilter.HIGHLIGHTS -> annotations.count { it.kind == AnnotationKind.HIGHLIGHT.name }
                    NotesContentFilter.UNDERLINES -> annotations.count { it.kind == AnnotationKind.UNDERLINE.name }
                    NotesContentFilter.NOTES -> annotations.count { !it.noteText.isNullOrBlank() || it.kind == AnnotationKind.NOTE.name }
                }
                FilterChip(
                    selected = contentFilter == tab,
                    onClick = { onContentFilterChanged(tab) },
                    label = {
                        Text(
                            if (badgeCount > 0) "${tab.labelFa} (${PersianDigits.toPersian(badgeCount)})" else tab.labelFa
                        )
                    },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.testTag("notes_filter_${tab.name.lowercase()}")
                )
            }
        }

        // Secondary Dimension Filters (Year, Season, Color, Needs Review, Tags)
        if (hasAnyItem) {
            Row(
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (hasNeedsReview) {
                    FilterChip(
                        selected = onlyNeedsReview,
                        onClick = { onNeedsReviewFilterChanged(!onlyNeedsReview) },
                        label = { Text(stringResource(R.string.note_needs_review_badge)) },
                        shape = RoundedCornerShape(16.dp)
                    )
                }
                for (year in availableYears) {
                    FilterChip(
                        selected = yearFilter == year,
                        onClick = { onYearFilterChanged(if (yearFilter == year) null else year) },
                        label = { Text(PersianDigits.toPersian(year)) },
                        shape = RoundedCornerShape(16.dp)
                    )
                }
                for (season in PersianSeason.entries) {
                    FilterChip(
                        selected = seasonFilter == season,
                        onClick = { onSeasonFilterChanged(if (seasonFilter == season) null else season) },
                        label = { Text(season.labelFa) },
                        shape = RoundedCornerShape(16.dp)
                    )
                }
                if (contentFilter != NotesContentFilter.BOOKMARKS) {
                    for (color in HighlightColor.selectableColors) {
                        FilterChip(
                            selected = colorFilter == color,
                            onClick = { onColorFilterChanged(if (colorFilter == color) null else color) },
                            leadingIcon = {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(highlightSwatchColor(color))
                                )
                            },
                            label = { Text(color.labelFa) },
                            shape = RoundedCornerShape(16.dp)
                        )
                    }
                    for (tag in availableTags) {
                        FilterChip(
                            selected = tagFilter == tag,
                            onClick = { onTagFilterChanged(if (tagFilter == tag) null else tag) },
                            label = { Text("#$tag") },
                            shape = RoundedCornerShape(16.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        if (isEmptyResult) {
            EmptyStateView(
                icon = if (contentFilter == NotesContentFilter.BOOKMARKS) Icons.Filled.Bookmark else Icons.Outlined.EditNote,
                title = stringResource(R.string.notes_empty_title),
                description = stringResource(R.string.notes_empty_desc)
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().testTag("notes_list"),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 4.dp,
                    bottom = bottomContentPadding + 16.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Bookmarks section (collapsible when mixed with ALL, directly open on BOOKMARKS tab)
                if (filteredBookmarks.isNotEmpty()) {
                    if (contentFilter == NotesContentFilter.ALL) {
                        item(key = "bookmarks_accordion") {
                            val isBmOpen = bookmarksExpanded || autoExpandOnSearch
                            Surface(
                                modifier = Modifier
                                    .widthIn(max = 680.dp)
                                    .fillMaxWidth()
                                    .testTag("notes_bookmarks_group"),
                                shape = RoundedCornerShape(22.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, LocalGlassTokens.current.accentGold.copy(alpha = 0.45f))
                            ) {
                                Column {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { bookmarksExpanded = !bookmarksExpanded }
                                            .padding(horizontal = 16.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Bookmark,
                                            contentDescription = null,
                                            tint = LocalGlassTokens.current.accentGold,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Text(
                                            text = "پیام‌های نشان‌شده (${PersianDigits.toPersian(filteredBookmarks.size)})",
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Icon(
                                            imageVector = if (isBmOpen) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                            contentDescription = if (isBmOpen) "بستن" else "باز کردن",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    AnimatedVisibility(visible = isBmOpen) {
                                        Column(
                                            modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                                            Spacer(modifier = Modifier.height(2.dp))
                                            filteredBookmarks.forEach { msg ->
                                                BookmarkedMessageMergedCard(
                                                    message = msg,
                                                    onOpen = { onOpenBookmarkedMessage(msg) },
                                                    onRemoveBookmark = { onToggleBookmark(msg) },
                                                    modifier = Modifier.fillMaxWidth()
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        items(filteredBookmarks, key = { "bm_${it.id}" }) { msg ->
                            BookmarkedMessageMergedCard(
                                message = msg,
                                onOpen = { onOpenBookmarkedMessage(msg) },
                                onRemoveBookmark = { onToggleBookmark(msg) },
                                modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth()
                            )
                        }
                    }
                }

                // Annotations grouped by source message (collapsible accordion card per message!)
                items(groupedByMessage, key = { "msg_group_${it.messageId}" }) { group ->
                    val isExpanded = autoExpandOnSearch || (expandedMessageIds[group.messageId] == true)
                    MessageAnnotationsAccordionCard(
                        group = group,
                        expanded = isExpanded,
                        onToggleExpanded = {
                            expandedMessageIds[group.messageId] = !isExpanded
                        },
                        onJumpToAnnotation = onJumpToAnnotation,
                        onTogglePin = onTogglePin,
                        onShareAnnotation = onShareAnnotation,
                        onDeleteWithUndo = onDeleteWithUndo,
                        modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun MessageAnnotationsAccordionCard(
    group: MessageAnnotationsGroup,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onJumpToAnnotation: (AnnotationWithMessage) -> Unit,
    onTogglePin: (Long, Boolean) -> Unit,
    onShareAnnotation: (AnnotationWithMessage) -> Unit,
    onDeleteWithUndo: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalGlassTokens.current
    val summaryParts = remember(group) {
        buildList {
            if (group.highlightsCount > 0) add("${PersianDigits.toPersian(group.highlightsCount)} هایلایت")
            if (group.underlinesCount > 0) add("${PersianDigits.toPersian(group.underlinesCount)} زیرخط")
            if (group.notesCount > 0) add("${PersianDigits.toPersian(group.notesCount)} یادداشت")
        }
    }

    Surface(
        modifier = modifier.testTag("notes_message_group_${group.messageId}"),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (group.needsReviewCount > 0) {
                MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
            } else if (expanded) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        )
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Collapsible Source Message Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpanded)
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .testTag("notes_message_group_header_${group.messageId}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f),
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Article,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = group.messageTitle,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            lineHeight = 22.sp
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (group.messageDateFormatted.isNotBlank()) {
                            LtrJalaliDateText(
                                dateText = group.messageDateFormatted,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (summaryParts.isNotEmpty()) {
                            Text(
                                text = summaryParts.joinToString(" • "),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (group.hasPinned) {
                            Icon(
                                imageVector = Icons.Filled.PushPin,
                                contentDescription = null,
                                tint = tokens.accentGold,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                ) {
                    Text(
                        text = PersianDigits.toPersian(group.items.size),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }

                Icon(
                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = if (expanded) "جمع کردن حاشیه‌های پیام" else "نمایش حاشیه‌های پیام",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Expanded items belonging to this message
            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                    group.items.forEach { item ->
                        GroupedAnnotationItemCard(
                            item = item,
                            onClick = { onJumpToAnnotation(item) },
                            onTogglePin = { onTogglePin(item.id, !item.isPinned) },
                            onShare = { onShareAnnotation(item) },
                            onDelete = { onDeleteWithUndo(item.id) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BookmarkedMessageMergedCard(
    message: MessageEntity,
    onOpen: () -> Unit,
    onRemoveBookmark: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalGlassTokens.current
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onOpen)
            .testTag("bookmark_card_${message.id}"),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        border = BorderStroke(1.dp, tokens.accentGold.copy(alpha = 0.4f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.Bookmark,
                contentDescription = null,
                tint = tokens.accentGold,
                modifier = Modifier.size(19.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = message.displayTitle,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (message.dateFormatted.isNotBlank()) {
                    Spacer(modifier = Modifier.height(3.dp))
                    LtrJalaliDateText(
                        dateText = message.dateFormatted,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (message.isRead) {
                    Icon(
                        imageVector = Icons.Rounded.DoneAll,
                        contentDescription = stringResource(R.string.reader_mark_read),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 2.dp).size(13.dp)
                    )
                }
            }
            IconButton(
                onClick = onRemoveBookmark,
                modifier = Modifier.testTag("bookmark_remove_${message.id}")
            ) {
                Icon(
                    imageVector = Icons.Outlined.BookmarkRemove,
                    contentDescription = stringResource(R.string.reader_bookmark_remove),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun GroupedAnnotationItemCard(
    item: AnnotationWithMessage,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalGlassTokens.current
    val colorEnum = HighlightColor.fromKey(item.colorKey)
    val isUnderline = item.kind == AnnotationKind.UNDERLINE.name
    val hasNote = !item.noteText.isNullOrBlank() || item.kind == AnnotationKind.NOTE.name
    val needsReview = item.anchorStatus == AnchorStatus.NEEDS_REVIEW.name

    val kindLabel = when {
        hasNote && item.selectedQuote.isNotBlank() && isUnderline -> "زیرخط و یادداشت"
        hasNote && item.selectedQuote.isNotBlank() -> "هایلایت و یادداشت"
        hasNote -> "یادداشت"
        isUnderline -> "زیرخط"
        else -> "هایلایت"
    }

    val accentColor = if (needsReview) {
        MaterialTheme.colorScheme.error
    } else if (colorEnum != HighlightColor.NONE) {
        highlightSwatchColor(colorEnum)
    } else {
        MaterialTheme.colorScheme.primary
    }

    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("note_card_${item.id}"),
        shape = RoundedCornerShape(18.dp),
        color = if (!isUnderline && colorEnum != HighlightColor.NONE) {
            highlightFillColor(colorEnum, tokens.isDark).copy(alpha = if (tokens.isDark) 0.25f else 0.42f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
        },
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.4f))
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            if (item.selectedQuote.isNotBlank()) {
                Text(
                    text = "«${item.selectedQuote}»",
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 16.sp,
                        lineHeight = 27.sp,
                        fontWeight = FontWeight.Medium,
                        textDecoration = if (isUnderline) TextDecoration.Underline else TextDecoration.None
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            if (!item.noteText.isNullOrBlank()) {
                if (item.selectedQuote.isNotBlank()) Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = item.noteText,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 14.5.sp,
                            lineHeight = 24.sp
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
            }

            if (item.tagsCsv.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item.tagsCsv.split(",")
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                        .forEach { tag ->
                            Text(
                                text = "#$tag",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (isUnderline) {
                        Icon(
                            imageVector = Icons.Filled.FormatUnderlined,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                    } else if (hasNote && item.selectedQuote.isBlank()) {
                        Icon(
                            imageVector = Icons.Outlined.EditNote,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                    } else if (colorEnum != HighlightColor.NONE) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(highlightSwatchColor(colorEnum))
                        )
                    }
                    Text(
                        text = kindLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (needsReview) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = stringResource(R.string.note_needs_review_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onShare,
                        modifier = Modifier.testTag("note_share_${item.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Share,
                            contentDescription = stringResource(R.string.sel_share),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onTogglePin,
                        modifier = Modifier.testTag("note_pin_${item.id}")
                    ) {
                        Icon(
                            imageVector = if (item.isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                            contentDescription = stringResource(if (item.isPinned) R.string.note_unpin else R.string.note_pin),
                            tint = if (item.isPinned) tokens.accentGold else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.testTag("note_delete_${item.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = stringResource(R.string.action_delete),
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}
