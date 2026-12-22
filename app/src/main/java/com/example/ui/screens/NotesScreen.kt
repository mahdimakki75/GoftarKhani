package com.example.ui.screens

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
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.BookmarkRemove
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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

    val hasAnyItem = annotations.isNotEmpty() || bookmarkedMessages.isNotEmpty()
    val isEmptyResult = filteredAnnotations.isEmpty() && filteredBookmarks.isEmpty()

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

        // Primary Content Type Filter Bar (Merged Bookmarks + Highlights + Underlines + Notes)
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
            val notesSection = remember(filteredAnnotations) {
                filteredAnnotations.filter { !it.noteText.isNullOrBlank() || it.kind == AnnotationKind.NOTE.name }
            }
            val highlightsSection = remember(filteredAnnotations) {
                filteredAnnotations.filter { it.noteText.isNullOrBlank() && it.kind == AnnotationKind.HIGHLIGHT.name }
            }
            val underlinesSection = remember(filteredAnnotations) {
                filteredAnnotations.filter { it.noteText.isNullOrBlank() && it.kind == AnnotationKind.UNDERLINE.name }
            }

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
                if (contentFilter == NotesContentFilter.ALL) {
                    if (filteredBookmarks.isNotEmpty()) {
                        item(key = "bookmarks_header") {
                            NotesSectionHeader(
                                icon = Icons.Filled.Bookmark,
                                title = "پیام‌های نشان‌شده",
                                count = filteredBookmarks.size,
                                tint = LocalGlassTokens.current.accentGold
                            )
                        }
                        items(filteredBookmarks, key = { "bm_${it.id}" }) { msg ->
                            BookmarkedMessageMergedCard(
                                message = msg,
                                onOpen = { onOpenBookmarkedMessage(msg) },
                                onRemoveBookmark = { onToggleBookmark(msg) },
                                modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth()
                            )
                        }
                    }

                    if (notesSection.isNotEmpty()) {
                        item(key = "notes_section_header") {
                            NotesSectionHeader(
                                icon = Icons.Outlined.EditNote,
                                title = "یادداشت‌ها",
                                count = notesSection.size,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        items(notesSection, key = { "note_${it.id}" }) { item ->
                            NotebookItemCard(
                                item = item,
                                onClick = { onJumpToAnnotation(item) },
                                onTogglePin = { onTogglePin(item.id, !item.isPinned) },
                                onShare = { onShareAnnotation(item) },
                                onDelete = { onDeleteWithUndo(item.id) },
                                modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth()
                            )
                        }
                    }

                    if (highlightsSection.isNotEmpty()) {
                        item(key = "highlights_section_header") {
                            NotesSectionHeader(
                                icon = Icons.Outlined.Search,
                                title = "هایلایت‌ها",
                                count = highlightsSection.size,
                                tint = highlightSwatchColor(HighlightColor.YELLOW),
                                isColorDot = true
                            )
                        }
                        items(highlightsSection, key = { "hl_${it.id}" }) { item ->
                            NotebookItemCard(
                                item = item,
                                onClick = { onJumpToAnnotation(item) },
                                onTogglePin = { onTogglePin(item.id, !item.isPinned) },
                                onShare = { onShareAnnotation(item) },
                                onDelete = { onDeleteWithUndo(item.id) },
                                modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth()
                            )
                        }
                    }

                    if (underlinesSection.isNotEmpty()) {
                        item(key = "underlines_section_header") {
                            NotesSectionHeader(
                                icon = Icons.Filled.FormatUnderlined,
                                title = "زیرخط‌ها",
                                count = underlinesSection.size,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        items(underlinesSection, key = { "ul_${it.id}" }) { item ->
                            NotebookItemCard(
                                item = item,
                                onClick = { onJumpToAnnotation(item) },
                                onTogglePin = { onTogglePin(item.id, !item.isPinned) },
                                onShare = { onShareAnnotation(item) },
                                onDelete = { onDeleteWithUndo(item.id) },
                                modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth()
                            )
                        }
                    }
                } else {
                    if (filteredBookmarks.isNotEmpty()) {
                        items(filteredBookmarks, key = { "bm_${it.id}" }) { msg ->
                            BookmarkedMessageMergedCard(
                                message = msg,
                                onOpen = { onOpenBookmarkedMessage(msg) },
                                onRemoveBookmark = { onToggleBookmark(msg) },
                                modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth()
                            )
                        }
                    }
                    items(filteredAnnotations, key = { "ann_${it.id}" }) { item ->
                        NotebookItemCard(
                            item = item,
                            onClick = { onJumpToAnnotation(item) },
                            onTogglePin = { onTogglePin(item.id, !item.isPinned) },
                            onShare = { onShareAnnotation(item) },
                            onDelete = { onDeleteWithUndo(item.id) },
                            modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NotesSectionHeader(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    count: Int,
    tint: androidx.compose.ui.graphics.Color,
    isColorDot: Boolean = false
) {
    Row(
        modifier = Modifier
            .widthIn(max = 680.dp)
            .fillMaxWidth()
            .padding(top = 8.dp, start = 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (isColorDot) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(tint)
            )
        } else {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(18.dp)
            )
        }
        Text(
            text = "$title (${PersianDigits.toPersian(count)})",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.primary
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(MaterialTheme.colorScheme.outlineVariant)
        )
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
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onOpen)
            .testTag("bookmark_card_${message.id}"),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, tokens.accentGold.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.Bookmark,
                contentDescription = null,
                tint = tokens.accentGold,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = message.displayTitle,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (message.dateFormatted.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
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
private fun NotebookItemCard(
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
    val needsReview = item.anchorStatus == AnchorStatus.NEEDS_REVIEW.name

    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .testTag("note_card_${item.id}"),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (needsReview) {
                MaterialTheme.colorScheme.error.copy(alpha = 0.55f)
            } else if (colorEnum != HighlightColor.NONE) {
                highlightSwatchColor(colorEnum).copy(alpha = 0.65f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        )
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            // 1. LARGE & COMPLETE highlighted/underlined quote FIRST (no truncation!)
            if (item.selectedQuote.isNotBlank()) {
                val bgTint = if (!isUnderline && colorEnum != HighlightColor.NONE) {
                    highlightFillColor(colorEnum, tokens.isDark).copy(alpha = if (tokens.isDark) 0.35f else 0.55f)
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                }
                val accentColor = if (colorEnum != HighlightColor.NONE) {
                    highlightSwatchColor(colorEnum)
                } else {
                    MaterialTheme.colorScheme.primary
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = bgTint,
                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "«${item.selectedQuote}»",
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontSize = 17.sp,
                            lineHeight = 29.sp,
                            fontWeight = FontWeight.Medium,
                            textDecoration = if (isUnderline) TextDecoration.Underline else TextDecoration.None
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                    )
                }
            }

            // 2. Full Note Text (if attached)
            if (!item.noteText.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = item.noteText,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 15.sp,
                        lineHeight = 25.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            // 3. Tags (if present)
            if (item.tagsCsv.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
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

            Spacer(modifier = Modifier.height(10.dp))

            // 4. SMALL Message Title & Jalali Date footer + Pin & Delete buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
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
                        } else if (colorEnum != HighlightColor.NONE) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(highlightSwatchColor(colorEnum))
                            )
                        }
                        Text(
                            text = item.messageTitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (item.messageDateFormatted.isNotBlank()) {
                            LtrJalaliDateText(
                                dateText = item.messageDateFormatted,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
                            )
                        }
                        if (needsReview) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.error.copy(alpha = 0.12f)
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
