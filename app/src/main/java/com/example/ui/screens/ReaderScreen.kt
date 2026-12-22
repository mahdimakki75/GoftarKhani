package com.example.ui.screens

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.os.Build
import android.text.Selection
import android.text.Spannable
import android.text.SpannableString
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.util.TypedValue
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.TextView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.MarkEmailRead
import androidx.compose.material.icons.outlined.MarkEmailUnread
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path as ComposePath
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.res.ResourcesCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.AnnotationAnchorEngine
import com.example.core.PersianDigits
import com.example.core.PersianTextNormalizer
import com.example.core.PersianTtsPlayerManager
import com.example.core.TtsTonePreset
import com.example.data.db.AnchorStatus
import com.example.data.db.AnnotationEntity
import com.example.data.db.AnnotationKind
import com.example.data.db.AnnotationSection
import com.example.data.db.HighlightColor
import com.example.data.db.MessageEntity
import com.example.data.db.MessageRevisionEntity
import com.example.data.prefs.AppThemeMode
import com.example.data.prefs.ReaderSettings
import com.example.ui.HighlightsDigestUiState
import com.example.ui.NoteDraftState
import com.example.ui.ReaderJumpTarget
import com.example.ui.components.AudioReaderPlayerBar
import com.example.ui.components.EmptyStateView
import com.example.ui.components.GlassSurface
import com.example.ui.components.LtrJalaliDateText
import com.example.ui.components.NoteEditorContent
import com.example.ui.theme.LocalGlassTokens
import com.example.ui.theme.highlightFillColor
import com.example.ui.theme.highlightSwatchColor
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.abs

private data class ActiveTextSelection(
    val startOffset: Int,
    val endOffset: Int,
    val selectedText: String
)

@OptIn(ExperimentalMaterial3Api::class, FlowPreview::class)
@Composable
fun ReaderScreen(
    message: MessageEntity,
    messageNumber: Int?,
    revision: MessageRevisionEntity?,
    annotations: List<AnnotationEntity>,
    prevNewerMessage: MessageEntity?,
    nextOlderMessage: MessageEntity?,
    settings: ReaderSettings,
    jumpTarget: ReaderJumpTarget?,
    showInlineSideNotesPanel: Boolean,
    activeNoteDraft: NoteDraftState?,
    highlightsDigestState: HighlightsDigestUiState,
    canUndoAnnotation: Boolean,
    annotationUndoCount: Int = if (canUndoAnnotation) 1 else 0,
    onJumpTargetConsumed: () -> Unit,
    onBack: () -> Unit,
    onUndoAnnotation: () -> Unit,
    onToggleBookmark: () -> Unit,
    onToggleRead: () -> Unit,
    onUpdateCustomTitle: (String?) -> Unit,
    onOpenMessage: (Long) -> Unit,
    onPrioritizeDownload: () -> Unit,
    onSaveReadingPosition: (paragraphIndex: Int, charOffset: Int, progressFraction: Float) -> Unit,
    onCreateQuickHighlight: (AnnotationKind, HighlightColor, Int, Int, String, String) -> Unit,
    onChangeAnnotationColor: (Long, HighlightColor) -> Unit,
    onOpenNewNote: (AnnotationSection, Int, Int, String, String) -> Unit,
    onOpenExistingNote: (AnnotationEntity) -> Unit,
    onUpdateNoteDraft: ((NoteDraftState) -> NoteDraftState) -> Unit,
    onSaveAndCloseNoteDraft: () -> Unit,
    onDismissNoteDraft: () -> Unit,
    onRemoveColorOnly: (Long) -> Unit,
    onDeleteAnnotation: (Long) -> Unit,
    onManuallyReattach: (Long, Int, Int, String) -> Unit,
    onGenerateHighlightsDigest: () -> Unit,
    onDismissHighlightsDigest: () -> Unit,
    onCopyRaw: (String) -> Unit,
    onShareRaw: (String) -> Unit,
    onCopy: (String, Boolean) -> Unit,
    onShare: (String) -> Unit,
    onOpenSource: (String) -> Unit,
    onChangeThemeMode: (AppThemeMode) -> Unit,
    onChangeFontSize: (Float) -> Unit,
    onChangeLineHeight: (Float) -> Unit,
    onChangeMargin: (Int) -> Unit,
    initialTtsSpeed: Float = 1.0f,
    initialTtsToneKey: String = "MALE_DEEP",
    onTtsSpeedChanged: (Float) -> Unit = {},
    onTtsToneChanged: (String) -> Unit = {},
    messageChatTurns: List<com.example.data.ai.MessageChatTurn> = emptyList(),
    messageChatGenerating: Boolean = false,
    messageChatStreamingText: String = "",
    messageChatError: String? = null,
    onSendMessageAiPrompt: (bodyText: String, prompt: String) -> Unit = { _, _ -> },
    onArchiveMessageChatTurn: (com.example.data.ai.MessageChatTurn) -> Unit = {},
    onClearMessageAiChat: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val tokens = LocalGlassTokens.current
    val context = LocalContext.current
    val viewConfig = LocalViewConfiguration.current
    val scrollState = rememberScrollState()

    var focusMode by rememberSaveable(message.id) { mutableStateOf(false) }
    var showTypographySheet by rememberSaveable { mutableStateOf(false) }
    var showEditTitleDialog by rememberSaveable(message.id) { mutableStateOf(false) }
    var editTitleInput by rememberSaveable(message.id) { mutableStateOf(message.displayTitle) }
    var sidePanelOpen by rememberSaveable { mutableStateOf(true) }
    var showMessageAiSheet by rememberSaveable(message.id) { mutableStateOf(false) }

    // Stylus / Marker highlight mode state + explicit Highlight vs Scroll sub-mode
    var stylusModeEnabled by rememberSaveable { mutableStateOf(false) }
    var stylusSubModeHighlight by rememberSaveable { mutableStateOf(true) }
    var stylusColor by rememberSaveable { mutableStateOf(HighlightColor.YELLOW) }
    var stylusAsUnderline by rememberSaveable { mutableStateOf(false) }
    var liveStrokePoints by remember(message.id) { mutableStateOf<List<Offset>>(emptyList()) }

    // Offline-first Persian Audio Reader (Text-to-Speech)
    val ttsManager = remember(context) { PersianTtsPlayerManager(context.applicationContext) }
    val ttsState by ttsManager.state.collectAsStateWithLifecycle()
    var showAudioPlayer by rememberSaveable(message.id) { mutableStateOf(false) }
    DisposableEffect(ttsManager) {
        onDispose { ttsManager.release() }
    }

    var activeSelection by remember(message.id) { mutableStateOf<ActiveTextSelection?>(null) }
    var tappedAnnotation by remember(message.id) { mutableStateOf<AnnotationEntity?>(null) }
    var pulsingAnnotationId by remember(message.id) { mutableStateOf<Long?>(null) }
    var searchSpotlightRange by remember(message.id) { mutableStateOf<IntRange?>(null) }
    var reattachingAnnotationId by remember(message.id) { mutableStateOf<Long?>(null) }
    var bodyTextViewRef by remember(message.id) { mutableStateOf<AnnotatedReaderTextView?>(null) }
    var bodyTopPx by remember(message.id) { mutableIntStateOf(-1) }
    var viewportHeightPx by remember(message.id) { mutableIntStateOf(0) }
    var restoredForMessageId by rememberSaveable { mutableStateOf(-1L) }

    // Sync tapped annotation with live list (closes bar if deleted)
    LaunchedEffect(annotations) {
        val current = tappedAnnotation ?: return@LaunchedEffect
        tappedAnnotation = annotations.firstOrNull { it.id == current.id }
    }

    val bodyText = revision?.bodyText.orEmpty()
    val preTitle = (revision?.preTitle ?: message.preTitle)?.trim()?.takeIf { it.isNotEmpty() && it != message.title.trim() }
    val lead = (revision?.lead ?: message.lead)?.trim()?.takeIf { it.isNotEmpty() && it != preTitle && it != message.title.trim() }

    val highlightQuotesCount = remember(annotations) {
        annotations.count { it.selectedQuote.isNotBlank() }
    }

    // Prepare TTS chunks whenever message text changes
    LaunchedEffect(message.id, bodyText) {
        if (bodyText.isNotBlank()) {
            ttsManager.prepareText(
                textKey = "${message.id}_${bodyText.hashCode()}",
                fullText = bodyText,
                initialSpeed = initialTtsSpeed,
                initialTone = TtsTonePreset.fromKey(initialTtsToneKey)
            )
        } else {
            ttsManager.stop()
        }
    }

    // Keep the currently spoken sentence gently scrolled into view during audio playback
    LaunchedEffect(ttsState.activeRange, ttsState.isPlaying) {
        val range = ttsState.activeRange ?: return@LaunchedEffect
        if (!ttsState.isPlaying) return@LaunchedEffect
        val tv = bodyTextViewRef ?: return@LaunchedEffect
        val layout = tv.layout ?: return@LaunchedEffect
        if (bodyTopPx < 0 || viewportHeightPx <= 0) return@LaunchedEffect
        val line = layout.getLineForOffset(range.first.coerceIn(0, bodyText.length))
        val lineTop = bodyTopPx + tv.totalPaddingTop + layout.getLineTop(line)
        val lineBottom = bodyTopPx + tv.totalPaddingTop + layout.getLineBottom(line)
        val visibleTop = scrollState.value + 48
        val visibleBottom = scrollState.value + viewportHeightPx - 180
        if (lineTop < visibleTop || lineBottom > visibleBottom) {
            val targetY = (lineTop - viewportHeightPx / 4).coerceIn(0, scrollState.maxValue.coerceAtLeast(0))
            scrollState.animateScrollTo(targetY)
        }
    }

    // Restore reading position or jump directly to exact highlight/underline or search keyword spotlight
    LaunchedEffect(message.id, bodyText, jumpTarget?.nonce) {
        if (bodyText.isEmpty()) return@LaunchedEffect
        val target = jumpTarget?.takeIf { it.messageId == message.id }
        if (target != null) {
            var tv: AnnotatedReaderTextView? = null
            repeat(24) {
                tv = bodyTextViewRef
                if (tv?.layout != null && bodyTopPx >= 0) return@repeat
                delay(50)
            }
            val matchedAnn = annotations.firstOrNull { it.id == target.highlightAnnotationId }
            val queryRange = target.highlightQuery?.let { q ->
                PersianTextNormalizer.findFirstMatchRange(bodyText, q)
            }
            val resolvedOffset = when {
                matchedAnn != null && matchedAnn.sectionType == AnnotationSection.BODY.name -> matchedAnn.startOffset
                queryRange != null -> queryRange.first
                target.offsetInBody != null -> target.offsetInBody
                else -> null
            }
            val readyTv = tv
            if (readyTv != null && readyTv.layout != null && bodyTopPx >= 0 && resolvedOffset != null) {
                val safe = resolvedOffset.coerceIn(0, bodyText.length)
                val line = readyTv.layout.getLineForOffset(safe)
                val lineTopInBody = readyTv.layout.getLineTop(line)
                val anchorPadding = if (viewportHeightPx > 0) (viewportHeightPx / 3) else 220
                val destY = (bodyTopPx + readyTv.totalPaddingTop + lineTopInBody - anchorPadding)
                    .coerceIn(0, scrollState.maxValue.coerceAtLeast(0))
                scrollState.animateScrollTo(destY)
            }

            if (target.highlightAnnotationId != null) {
                pulsingAnnotationId = target.highlightAnnotationId
                delay(3200)
                pulsingAnnotationId = null
            } else if (queryRange != null) {
                searchSpotlightRange = queryRange
                delay(3600)
                searchSpotlightRange = null
            }
            onJumpTargetConsumed()
            restoredForMessageId = message.id
        } else if (restoredForMessageId != message.id && message.readingParagraphIndex > 0) {
            var tv: AnnotatedReaderTextView? = null
            repeat(12) {
                tv = bodyTextViewRef
                if (tv?.layout != null && bodyTopPx >= 0) return@repeat
                delay(50)
            }
            val readyTv = tv
            if (readyTv != null && readyTv.layout != null && bodyTopPx >= 0) {
                val offset = AnnotationAnchorEngine.paragraphPositionToOffset(
                    bodyText = bodyText,
                    paragraphIndex = message.readingParagraphIndex,
                    offsetInParagraph = message.readingCharOffset
                )
                val line = readyTv.layout.getLineForOffset(offset.coerceIn(0, bodyText.length))
                val destY = (bodyTopPx + readyTv.totalPaddingTop + readyTv.layout.getLineTop(line) - 40)
                    .coerceIn(0, scrollState.maxValue.coerceAtLeast(0))
                scrollState.scrollTo(destY)
            }
            restoredForMessageId = message.id
        } else {
            restoredForMessageId = message.id
        }
    }

    // Save reading progress debounced as paragraph + char offset
    LaunchedEffect(message.id, bodyText) {
        if (bodyText.isEmpty()) return@LaunchedEffect
        snapshotFlow { scrollState.value to scrollState.maxValue }
            .distinctUntilChanged()
            .debounce(550)
            .collect { (scrollY, maxY) ->
                if (maxY <= 0) return@collect
                val fraction = (scrollY.toFloat() / maxY.toFloat()).coerceIn(0f, 1f)
                val tv = bodyTextViewRef
                val approxOffset = if (tv != null && tv.layout != null) {
                    val localY = (scrollY - bodyTopPx).coerceAtLeast(0)
                    val line = tv.layout.getLineForVertical(localY)
                    tv.layout.getLineStart(line).coerceIn(0, bodyText.length)
                } else {
                    (bodyText.length * fraction).toInt().coerceIn(0, bodyText.length)
                }
                val (paraIdx, charInPara) = AnnotationAnchorEngine.offsetToParagraphPosition(bodyText, approxOffset)
                onSaveReadingPosition(paraIdx, charInPara, fraction)
            }
    }

    val latestAnnotations by rememberUpdatedState(annotations)
    val latestBodyText by rememberUpdatedState(bodyText)
    val latestStylusColor by rememberUpdatedState(stylusColor)
    val latestStylusAsUnderline by rememberUpdatedState(stylusAsUnderline)
    val latestStylusMode by rememberUpdatedState(stylusModeEnabled)
    val latestStylusSubModeHighlight by rememberUpdatedState(stylusSubModeHighlight)
    val latestOnCreateQuickHighlight by rememberUpdatedState(onCreateQuickHighlight)

    Row(modifier = modifier.fillMaxSize()) {
        // Main Reading Surface
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .background(MaterialTheme.colorScheme.background)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Top Reader Bar (hidden during Focus Mode)
                AnimatedVisibility(visible = !focusMode, enter = fadeIn(), exit = fadeOut()) {
                    Column {
                        Surface(
                            color = MaterialTheme.colorScheme.surface.copy(alpha = if (tokens.reduceTransparency) 1f else 0.94f),
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = onBack,
                                    modifier = Modifier.testTag("reader_back_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                        contentDescription = stringResource(R.string.action_back),
                                        tint = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                Text(
                                    text = message.displayTitle,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = onUndoAnnotation,
                                    enabled = canUndoAnnotation,
                                    modifier = Modifier.testTag("reader_undo_annotation_button")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.Undo,
                                            contentDescription = stringResource(R.string.reader_undo_annotation),
                                            tint = if (canUndoAnnotation) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                            }
                                        )
                                        if (annotationUndoCount > 1) {
                                            Surface(
                                                shape = CircleShape,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(top = 1.dp)
                                            ) {
                                                Text(
                                                    text = PersianDigits.toPersian(annotationUndoCount.coerceAtMost(99)),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onPrimary,
                                                    modifier = Modifier.padding(horizontal = 3.5.dp, vertical = 0.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                                IconButton(
                                    onClick = {
                                        showAudioPlayer = !showAudioPlayer
                                        if (showAudioPlayer) {
                                            activeSelection = null
                                            tappedAnnotation = null
                                            ttsManager.ensureInitialized()
                                        }
                                    },
                                    modifier = Modifier.testTag("reader_audio_toggle")
                                ) {
                                    Icon(
                                        imageVector = if (showAudioPlayer || ttsState.isPlaying) Icons.Filled.Headphones else Icons.Outlined.Headphones,
                                        contentDescription = "خوانش صوتی پیام",
                                        tint = if (showAudioPlayer || ttsState.isPlaying) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        stylusModeEnabled = !stylusModeEnabled
                                        liveStrokePoints = emptyList()
                                        if (stylusModeEnabled) {
                                            tappedAnnotation = null
                                            stylusSubModeHighlight = true
                                        }
                                    },
                                    modifier = Modifier.testTag("reader_stylus_mode_toggle")
                                ) {
                                    Icon(
                                        imageVector = if (stylusModeEnabled) Icons.Filled.Draw else Icons.Outlined.Draw,
                                        contentDescription = stringResource(R.string.reader_stylus_mode),
                                        tint = if (stylusModeEnabled) tokens.accentGold else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = onToggleRead,
                                    modifier = Modifier.testTag("reader_read_toggle")
                                ) {
                                    Icon(
                                        imageVector = if (message.isRead) Icons.Outlined.MarkEmailRead else Icons.Outlined.MarkEmailUnread,
                                        contentDescription = stringResource(
                                            if (message.isRead) R.string.reader_mark_unread else R.string.reader_mark_read
                                        ),
                                        tint = if (message.isRead) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = onToggleBookmark,
                                    modifier = Modifier.testTag("reader_bookmark_button")
                                ) {
                                    Icon(
                                        imageVector = if (message.isBookmarked) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                                        contentDescription = stringResource(
                                            if (message.isBookmarked) R.string.reader_bookmark_remove else R.string.reader_bookmark_add
                                        ),
                                        tint = if (message.isBookmarked) tokens.accentGold else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = { showTypographySheet = true },
                                    modifier = Modifier.testTag("reader_typography_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.TextFields,
                                        contentDescription = stringResource(R.string.reader_typography),
                                        tint = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                if (showInlineSideNotesPanel) {
                                    IconButton(
                                        onClick = { sidePanelOpen = !sidePanelOpen },
                                        modifier = Modifier.testTag("reader_toggle_notes_panel")
                                    ) {
                                        Icon(
                                            imageVector = if (sidePanelOpen) Icons.Filled.EditNote else Icons.Outlined.EditNote,
                                            contentDescription = stringResource(R.string.reader_notes_panel),
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }

                        // Compact Stylus Marker Palette Strip when Highlight Pen Mode is active
                        AnimatedVisibility(visible = stylusModeEnabled) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState())
                                            .padding(horizontal = 12.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        // Explicit Highlight / Scroll toggle for finger use on phones & tablets
                                        FilterChip(
                                            selected = stylusSubModeHighlight,
                                            onClick = {
                                                stylusSubModeHighlight = true
                                                liveStrokePoints = emptyList()
                                            },
                                            label = { Text("هایلایت", style = MaterialTheme.typography.labelSmall) },
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier.testTag("stylus_submode_highlight")
                                        )
                                        FilterChip(
                                            selected = !stylusSubModeHighlight,
                                            onClick = {
                                                stylusSubModeHighlight = false
                                                liveStrokePoints = emptyList()
                                            },
                                            label = { Text("اسکرول", style = MaterialTheme.typography.labelSmall) },
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier.testTag("stylus_submode_scroll")
                                        )
                                        for (color in HighlightColor.selectableColors) {
                                            val selected = stylusColor == color
                                            Box(
                                                modifier = Modifier
                                                    .minimumInteractiveComponentSize()
                                                    .size(28.dp)
                                                    .clip(CircleShape)
                                                    .background(highlightSwatchColor(color))
                                                    .border(
                                                        width = if (selected) 2.5.dp else 1.dp,
                                                        color = if (selected) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.15f),
                                                        shape = CircleShape
                                                    )
                                                    .clickable { stylusColor = color }
                                            )
                                        }
                                        FilterChip(
                                            selected = stylusAsUnderline,
                                            onClick = { stylusAsUnderline = !stylusAsUnderline },
                                            leadingIcon = {
                                                Icon(Icons.Filled.FormatUnderlined, contentDescription = null, modifier = Modifier.size(15.dp))
                                            },
                                            label = { Text("زیرخط", style = MaterialTheme.typography.labelSmall) },
                                            shape = RoundedCornerShape(14.dp)
                                        )
                                        IconButton(
                                            onClick = onUndoAnnotation,
                                            enabled = canUndoAnnotation,
                                            modifier = Modifier.testTag("stylus_undo_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.Undo,
                                                contentDescription = stringResource(R.string.reader_undo_annotation),
                                                tint = if (canUndoAnnotation) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                                },
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = if (stylusSubModeHighlight) {
                                            "با انگشت بالا و پایین اسکرول کنید و افقی روی متن بکشید تا هایلایت شود؛ با قلم در هر جهت هایلایت می‌شود."
                                        } else {
                                            "حالت اسکرول آزاد فعال است: با انگشت راحت حرکت کنید و هر زمان خواستید روی «هایلایت» بزنید."
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                                        modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Re-attach banner when user taps "اتصال دستی" for an ambiguous note
                if (reattachingAnnotationId != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "عبارت جدید را در متن انتخاب کنید و سپس «تأیید اتصال» را بزنید.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { reattachingAnnotationId = null }) {
                                Text(stringResource(R.string.action_cancel))
                            }
                        }
                    }
                }

                // Scrollable High-Contrast Reading Content
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .onSizeChanged { viewportHeightPx = it.height },
                    contentAlignment = Alignment.TopCenter
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 760.dp)
                            .fillMaxWidth()
                            .verticalScroll(scrollState)
                            .clickable(
                                indication = null,
                                interactionSource = null
                            ) {
                                if (tappedAnnotation != null) {
                                    tappedAnnotation = null
                                } else if (activeSelection == null && !stylusModeEnabled) {
                                    focusMode = !focusMode
                                }
                            }
                            .padding(
                                horizontal = settings.horizontalMarginDp.dp,
                                vertical = 20.dp
                            )
                            .windowInsetsPadding(WindowInsets.navigationBars)
                    ) {
                        // Message Number ABOVE Date + subtle Read Checkmark BELOW Date
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(horizontalAlignment = Alignment.Start) {
                                if (messageNumber != null) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.message_number_label, PersianDigits.toPersian(messageNumber)),
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                }
                                if (message.dateFormatted.isNotBlank()) {
                                    LtrJalaliDateText(
                                        dateText = message.dateFormatted,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                } else {
                                    Text(
                                        text = stringResource(R.string.folder_date_needs_review),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                                if (message.isRead) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                                        modifier = Modifier.padding(top = 2.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.DoneAll,
                                            contentDescription = stringResource(R.string.reader_mark_read),
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = "خوانده‌شده",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                            Column(
                                horizontalAlignment = Alignment.End,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (bodyText.isNotBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = if (showAudioPlayer || ttsState.isPlaying) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f)
                                        },
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(14.dp))
                                            .clickable {
                                                showAudioPlayer = true
                                                activeSelection = null
                                                tappedAnnotation = null
                                                ttsManager.ensureInitialized()
                                            }
                                            .testTag("reader_listen_pill")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Headphones,
                                                contentDescription = null,
                                                tint = if (showAudioPlayer || ttsState.isPlaying) {
                                                    MaterialTheme.colorScheme.onPrimary
                                                } else {
                                                    MaterialTheme.colorScheme.primary
                                                },
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Text(
                                                text = if (ttsState.isPlaying) "در حال پخش" else "شنیدن پیام",
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                color = if (showAudioPlayer || ttsState.isPlaying) {
                                                    MaterialTheme.colorScheme.onPrimary
                                                } else {
                                                    MaterialTheme.colorScheme.primary
                                                }
                                            )
                                        }
                                    }
                                }
                                if (annotations.isNotEmpty() && !showInlineSideNotesPanel) {
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                                        modifier = Modifier.clickable {
                                            onOpenExistingNote(annotations.first())
                                        }
                                    ) {
                                        Text(
                                            text = "${PersianDigits.toPersian(annotations.size)} یادداشت/هایلایت",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }

                        if (!message.dateConflictNote.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.error.copy(alpha = 0.08f))
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.WarningAmber,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = message.dateConflictNote,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        if (preTitle != null) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = preTitle,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        // Title Row + Edit Title Button
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = message.displayTitle,
                                style = MaterialTheme.typography.headlineMedium.copy(
                                    fontSize = TextUnit(
                                        (settings.fontSizeSp + 5f).coerceAtMost(32f),
                                        TextUnitType.Sp
                                    ),
                                    lineHeight = TextUnit(
                                        ((settings.fontSizeSp + 5f) * 1.48f).coerceAtMost(48f),
                                        TextUnitType.Sp
                                    )
                                ),
                                color = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = {
                                    editTitleInput = message.displayTitle
                                    showEditTitleDialog = true
                                },
                                modifier = Modifier.testTag("reader_edit_title_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Edit,
                                    contentDescription = stringResource(R.string.reader_edit_title),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        if (lead != null) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                                border = BorderStroke(1.dp, tokens.accentGold.copy(alpha = 0.3f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = lead,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = TextUnit(
                                            (settings.fontSizeSp - 1f).coerceAtLeast(13f),
                                            TextUnitType.Sp
                                        ),
                                        lineHeight = TextUnit(
                                            (settings.fontSizeSp - 1f) * settings.lineHeightMultiplier,
                                            TextUnitType.Sp
                                        )
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f),
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(18.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Spacer(modifier = Modifier.height(18.dp))

                        if (bodyText.isBlank()) {
                            EmptyStateView(
                                icon = Icons.Outlined.CloudDownload,
                                title = stringResource(R.string.reader_not_downloaded_title),
                                description = message.lastError ?: stringResource(R.string.reader_not_downloaded_desc),
                                action = {
                                    Button(
                                        onClick = onPrioritizeDownload,
                                        shape = RoundedCornerShape(22.dp)
                                    ) {
                                        Text(stringResource(R.string.reader_prioritize_download))
                                    }
                                }
                            )
                        } else {
                            val textColorArgb = MaterialTheme.colorScheme.onBackground.toArgb()
                            val highlightPulseColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f).toArgb()
                            val searchSpotlightColor = AndroidColor.argb(185, 255, 204, 51)
                            val bodyAnnotations = remember(annotations, bodyText) {
                                annotations.filter {
                                    it.sectionType == AnnotationSection.BODY.name &&
                                        it.anchorStatus != AnchorStatus.NEEDS_REVIEW.name
                                }
                            }
                            val underlineRanges = remember(bodyAnnotations, bodyText, tokens.isDark, pulsingAnnotationId) {
                                bodyAnnotations.filter { it.kind == AnnotationKind.UNDERLINE.name }.mapNotNull { ann ->
                                    val s = ann.startOffset.coerceIn(0, bodyText.length)
                                    val e = ann.endOffset.coerceIn(s, bodyText.length)
                                    if (s >= e) null else {
                                        val colorEnum = HighlightColor.fromKey(ann.colorKey)
                                        val strokeColor = if (ann.id == pulsingAnnotationId) {
                                            highlightPulseColor
                                        } else if (colorEnum != HighlightColor.NONE) {
                                            highlightSwatchColor(colorEnum).toArgb()
                                        } else {
                                            AndroidColor.rgb(18, 86, 75)
                                        }
                                        UnderlineRange(s, e, strokeColor)
                                    }
                                }
                            }
                            val ttsActiveSentenceColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f).toArgb()
                            val activeTtsRange = ttsState.activeRange?.takeIf { showAudioPlayer || ttsState.isPlaying }
                            val bgSpanSpecs = remember(bodyText, bodyAnnotations, tokens.isDark, pulsingAnnotationId, searchSpotlightRange, activeTtsRange) {
                                val specs = ArrayList<Triple<Int, Int, Int>>(bodyAnnotations.size + 2)
                                for (ann in bodyAnnotations) {
                                    val s = ann.startOffset.coerceIn(0, bodyText.length)
                                    val e = ann.endOffset.coerceIn(s, bodyText.length)
                                    if (s >= e) continue
                                    val colorEnum = HighlightColor.fromKey(ann.colorKey)
                                    val isPulsing = ann.id == pulsingAnnotationId
                                    if (isPulsing) {
                                        specs.add(Triple(s, e, highlightPulseColor))
                                    } else if (colorEnum != HighlightColor.NONE && ann.kind != AnnotationKind.UNDERLINE.name) {
                                        specs.add(Triple(s, e, highlightFillColor(colorEnum, tokens.isDark).toArgb()))
                                    }
                                }
                                activeTtsRange?.let { range ->
                                    val s = range.first.coerceIn(0, bodyText.length)
                                    val e = (range.last + 1).coerceIn(s, bodyText.length)
                                    if (e > s) {
                                        specs.add(Triple(s, e, ttsActiveSentenceColor))
                                    }
                                }
                                searchSpotlightRange?.let { range ->
                                    val s = range.first.coerceIn(0, bodyText.length)
                                    val e = (range.last + 1).coerceIn(s, bodyText.length)
                                    if (e > s) {
                                        specs.add(Triple(s, e, searchSpotlightColor))
                                    }
                                }
                                specs
                            }

                            val touchSlopPx = viewConfig.touchSlop
                            val liveStrokeComposeColor = highlightFillColor(stylusColor, tokens.isDark).copy(alpha = 0.55f)

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .onGloballyPositioned { coords ->
                                        bodyTopPx = coords.positionInParent().y.toInt()
                                    }
                                    .pointerInput(message.id, touchSlopPx) {
                                        awaitEachGesture {
                                            val down = awaitFirstDown(
                                                requireUnconsumed = false,
                                                pass = PointerEventPass.Main
                                            )
                                            val isStylus = down.type == PointerType.Stylus || down.type == PointerType.Eraser
                                            val fingerHighlightActive = !isStylus && latestStylusMode && latestStylusSubModeHighlight
                                            if (!isStylus && !fingerHighlightActive) {
                                                // Scroll sub-mode or normal reading mode: leave 100% untouched for Compose verticalScroll / TextView selection!
                                                return@awaitEachGesture
                                            }
                                            val tv = bodyTextViewRef ?: return@awaitEachGesture
                                            val startPos = down.position
                                            val startOffset = tv.offsetAt(startPos.x, startPos.y)
                                            if (startOffset < 0) return@awaitEachGesture

                                            var currentPos = startPos
                                            var currentOffset = startOffset
                                            // 0 = undecided, 1 = vertical scroll (yield!), 2 = highlighting
                                            var gestureMode = if (isStylus) 2 else 0
                                            if (isStylus) {
                                                down.consume()
                                                liveStrokePoints = listOf(startPos)
                                            }

                                            var released = false
                                            while (!released) {
                                                val event = awaitPointerEvent(PointerEventPass.Main)
                                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                                if (!change.pressed) {
                                                    released = true
                                                    if (gestureMode == 2) {
                                                        change.consume()
                                                    }
                                                    currentPos = change.position
                                                    val endOff = tv.offsetAt(currentPos.x, currentPos.y)
                                                    if (endOff >= 0) currentOffset = endOff
                                                    break
                                                }
                                                currentPos = change.position
                                                val dx = abs(currentPos.x - startPos.x)
                                                val dy = abs(currentPos.y - startPos.y)
                                                when (gestureMode) {
                                                    0 -> {
                                                        if (dx >= touchSlopPx || dy >= touchSlopPx) {
                                                            if (dy >= dx * 0.65f) {
                                                                // Clear vertical intent: DO NOT consume so Compose verticalScroll scrolls & flings natively!
                                                                gestureMode = 1
                                                                liveStrokePoints = emptyList()
                                                                break
                                                            } else if (dx > dy * 1.45f) {
                                                                // Clear horizontal swipe across text: lock & highlight!
                                                                gestureMode = 2
                                                                change.consume()
                                                                val off = tv.offsetAt(currentPos.x, currentPos.y)
                                                                if (off >= 0) currentOffset = off
                                                                liveStrokePoints = listOf(startPos, currentPos)
                                                            }
                                                        }
                                                    }
                                                    2 -> {
                                                        if (change.positionChange() != Offset.Zero) {
                                                            change.consume()
                                                            val off = tv.offsetAt(currentPos.x, currentPos.y)
                                                            if (off >= 0) currentOffset = off
                                                            liveStrokePoints = liveStrokePoints + currentPos
                                                        }
                                                    }
                                                }
                                            }

                                            liveStrokePoints = emptyList()
                                            if (released && gestureMode != 1) {
                                                val totalMoved = abs(currentPos.x - startPos.x) + abs(currentPos.y - startPos.y)
                                                if (gestureMode == 2 && totalMoved > touchSlopPx && startOffset != currentOffset) {
                                                    val b = latestBodyText
                                                    if (b.isNotEmpty()) {
                                                        val (s, e) = snapRangeToWords(
                                                            b,
                                                            minOf(startOffset, currentOffset),
                                                            maxOf(startOffset, currentOffset)
                                                        )
                                                        if (e > s) {
                                                            val quote = b.substring(s, e).trim()
                                                            if (quote.isNotEmpty()) {
                                                                val kind = if (latestStylusAsUnderline) AnnotationKind.UNDERLINE else AnnotationKind.HIGHLIGHT
                                                                latestOnCreateQuickHighlight(
                                                                    kind,
                                                                    latestStylusColor,
                                                                    s, e, quote, b
                                                                )
                                                            }
                                                        }
                                                    }
                                                } else if (totalMoved <= touchSlopPx * 1.4f) {
                                                    val hitAnn = latestAnnotations.firstOrNull {
                                                        it.sectionType == AnnotationSection.BODY.name &&
                                                            it.anchorStatus != AnchorStatus.NEEDS_REVIEW.name &&
                                                            startOffset in it.startOffset..it.endOffset
                                                    }
                                                    if (hitAnn != null) {
                                                        activeSelection = null
                                                        tappedAnnotation = hitAnn
                                                    } else {
                                                        tappedAnnotation = null
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    .testTag("reader_body_container")
                            ) {
                                AndroidView(
                                    factory = { ctx ->
                                        AnnotatedReaderTextView(ctx).apply {
                                            layoutDirection = View.LAYOUT_DIRECTION_RTL
                                            textDirection = View.TEXT_DIRECTION_RTL
                                            setTextIsSelectable(true)
                                            includeFontPadding = true
                                            typeface = ResourcesCompat.getFont(ctx, R.font.vazirmatn_regular)
                                            setHighlightColor(AndroidColor.argb(105, 18, 86, 75))
                                            onSelectionRangeChanged = { lo, hi ->
                                                if (hi > lo && hi <= text.length) {
                                                    tappedAnnotation = null
                                                    activeSelection = ActiveTextSelection(
                                                        startOffset = lo,
                                                        endOffset = hi,
                                                        selectedText = text.subSequence(lo, hi).toString()
                                                    )
                                                }
                                            }
                                            onTapOffset = { off ->
                                                val hitAnn = latestAnnotations.firstOrNull {
                                                    it.sectionType == AnnotationSection.BODY.name &&
                                                        it.anchorStatus != AnchorStatus.NEEDS_REVIEW.name &&
                                                        off in it.startOffset..it.endOffset
                                                }
                                                if (hitAnn != null) {
                                                    activeSelection = null
                                                    tappedAnnotation = hitAnn
                                                } else {
                                                    tappedAnnotation = null
                                                }
                                            }
                                            customSelectionActionModeCallback = object : ActionMode.Callback2() {
                                                override fun onCreateActionMode(mode: ActionMode?, menu: Menu?): Boolean {
                                                    menu?.clear()
                                                    return true
                                                }
                                                override fun onPrepareActionMode(mode: ActionMode?, menu: Menu?): Boolean {
                                                    menu?.clear()
                                                    val s = selectionStart.coerceIn(0, text.length)
                                                    val e = selectionEnd.coerceIn(0, text.length)
                                                    val lo = minOf(s, e)
                                                    val hi = maxOf(s, e)
                                                    if (hi > lo) {
                                                        tappedAnnotation = null
                                                        activeSelection = ActiveTextSelection(
                                                            startOffset = lo,
                                                            endOffset = hi,
                                                            selectedText = text.subSequence(lo, hi).toString()
                                                        )
                                                    }
                                                    return false
                                                }
                                                override fun onActionItemClicked(mode: ActionMode?, item: MenuItem?): Boolean = false
                                                override fun onDestroyActionMode(mode: ActionMode?) {
                                                    // Keep floating toolbar until user acts or dismisses
                                                }
                                                override fun onGetContentRect(mode: ActionMode?, view: View?, outRect: Rect?) {
                                                    // Push any empty system floating capsule off-screen so our custom Liquid Glass bar stays clean
                                                    outRect?.set(-10000, -10000, -10000, -10000)
                                                }
                                            }
                                            bodyTextViewRef = this
                                        }
                                    },
                                    update = { tv ->
                                        bodyTextViewRef = tv
                                        tv.setTextColor(textColorArgb)
                                        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, settings.fontSizeSp)
                                        tv.setLineSpacing(0f, settings.lineHeightMultiplier)
                                        tv.stylusHighlightModeEnabled = latestStylusMode
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                            tv.justificationMode = android.text.Layout.JUSTIFICATION_MODE_NONE
                                        }
                                        // Mutate highlight spans in place when bodyText is unchanged so scroll & selection never jump to top!
                                        tv.applyBodyAndHighlights(bodyText, bgSpanSpecs)
                                        tv.setUnderlineRanges(underlineRanges)
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )

                                // Live translucent marker stroke overlay driven by Compose pointerInput
                                if (liveStrokePoints.size >= 2) {
                                    ComposeCanvas(modifier = Modifier.matchParentSize()) {
                                        val path = ComposePath().apply {
                                            moveTo(liveStrokePoints.first().x, liveStrokePoints.first().y)
                                            for (i in 1 until liveStrokePoints.size) {
                                                lineTo(liveStrokePoints[i].x, liveStrokePoints[i].y)
                                            }
                                        }
                                        drawPath(
                                            path = path,
                                            color = liveStrokeComposeColor,
                                            style = Stroke(
                                                width = 22.dp.toPx(),
                                                cap = StrokeCap.Round,
                                                join = StrokeJoin.Round
                                            )
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(20.dp))

                            // Action row at end of message: Add Message Note + AI Send All Highlights!
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (highlightQuotesCount > 0 || bodyText.isNotBlank()) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (highlightQuotesCount > 0) {
                                            Button(
                                                onClick = onGenerateHighlightsDigest,
                                                enabled = highlightsDigestState !is HighlightsDigestUiState.Loading,
                                                shape = RoundedCornerShape(22.dp),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(50.dp)
                                                    .testTag("reader_send_highlights_button")
                                            ) {
                                                if (highlightsDigestState is HighlightsDigestUiState.Loading) {
                                                    CircularProgressIndicator(
                                                        modifier = Modifier.size(18.dp),
                                                        strokeWidth = 2.dp,
                                                        color = MaterialTheme.colorScheme.onPrimary
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text(
                                                        stringResource(R.string.reader_send_highlights_loading),
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                } else {
                                                    Icon(
                                                        imageVector = Icons.Filled.AutoAwesome,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text(
                                                        "${stringResource(R.string.reader_send_highlights)} (${PersianDigits.toPersian(highlightQuotesCount)})",
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }
                                        if (bodyText.isNotBlank()) {
                                            OutlinedButton(
                                                onClick = { showMessageAiSheet = true },
                                                shape = RoundedCornerShape(22.dp),
                                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)),
                                                modifier = Modifier
                                                    .then(if (highlightQuotesCount > 0) Modifier else Modifier.fillMaxWidth())
                                                    .height(50.dp)
                                                    .testTag("reader_message_ai_button")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.Psychology,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(19.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = "هوش مصنوعی",
                                                    color = MaterialTheme.colorScheme.primary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            onOpenNewNote(AnnotationSection.MESSAGE, 0, 0, "", "")
                                        },
                                        shape = RoundedCornerShape(20.dp),
                                        modifier = Modifier.weight(1f).testTag("reader_add_message_note_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.EditNote,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(stringResource(R.string.reader_add_message_note), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }

                                    // Manual-only read status toggle right at the bottom of the message
                                    OutlinedButton(
                                        onClick = onToggleRead,
                                        shape = RoundedCornerShape(20.dp),
                                        border = BorderStroke(
                                            1.dp,
                                            if (message.isRead) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                                        ),
                                        modifier = Modifier.testTag("reader_bottom_read_toggle")
                                    ) {
                                        Icon(
                                            imageVector = if (message.isRead) Icons.Rounded.DoneAll else Icons.Outlined.MarkEmailRead,
                                            contentDescription = null,
                                            tint = if (message.isRead) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = if (message.isRead) "خوانده شد" else "ثبت مطالعه",
                                            color = if (message.isRead) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }

                        // Inline list of message annotations on compact/landscape fullscreen screens
                        if (!showInlineSideNotesPanel && annotations.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(22.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = stringResource(R.string.reader_notes_panel),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            annotations.forEach { ann ->
                                ReaderAnnotationCompactCard(
                                    annotation = ann,
                                    onEdit = { onOpenExistingNote(ann) },
                                    onShare = {
                                        val shareText = buildString {
                                            if (ann.selectedQuote.isNotBlank()) append("«${ann.selectedQuote}»")
                                            if (!ann.noteText.isNullOrBlank()) {
                                                if (isNotEmpty()) append("\n\n")
                                                append(ann.noteText)
                                            }
                                        }
                                        if (shareText.isNotBlank()) onShare(shareText)
                                    },
                                    onDelete = { onDeleteAnnotation(ann.id) },
                                    onRequestReattach = { reattachingAnnotationId = ann.id },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(24.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Spacer(modifier = Modifier.height(16.dp))

                        // End of Message: View at Source
                        OutlinedButton(
                            onClick = { onOpenSource(message.canonicalUrl) },
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("reader_view_source_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.reader_view_source))
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // Previous / Next Message Navigation
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            if (prevNewerMessage != null) {
                                TextButton(onClick = { onOpenMessage(prevNewerMessage.id) }) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(stringResource(R.string.reader_prev_message))
                                }
                            } else {
                                Spacer(modifier = Modifier.width(1.dp))
                            }
                            if (nextOlderMessage != null) {
                                TextButton(onClick = { onOpenMessage(nextOlderMessage.id) }) {
                                    Text(stringResource(R.string.reader_next_message))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(104.dp))
                    }
                }
            }

            // Floating Action Bar when tapping an EXISTING highlight/underline (instant Delete / Share / Edit!)
            val tapped = tappedAnnotation
            if (tapped != null && activeSelection == null) {
                TappedAnnotationActionBar(
                    annotation = tapped,
                    onChangeColor = { color -> onChangeAnnotationColor(tapped.id, color) },
                    onEdit = {
                        val target = tapped
                        tappedAnnotation = null
                        onOpenExistingNote(target)
                    },
                    onCopy = {
                        val text = tapped.selectedQuote.ifBlank { tapped.noteText.orEmpty() }
                        if (text.isNotBlank()) onCopy(text, true)
                        tappedAnnotation = null
                    },
                    onShare = {
                        val text = tapped.selectedQuote.ifBlank { tapped.noteText.orEmpty() }
                        if (text.isNotBlank()) onShare(text)
                        tappedAnnotation = null
                    },
                    onDelete = {
                        val id = tapped.id
                        tappedAnnotation = null
                        onDeleteAnnotation(id)
                    },
                    onDismiss = { tappedAnnotation = null },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                )
            }

            // Floating Liquid Glass Selection Toolbar for NEW selection
            val sel = activeSelection
            fun clearTextSelection() {
                bodyTextViewRef?.let { tv ->
                    (tv.text as? Spannable)?.let { Selection.removeSelection(it) }
                    tv.clearFocus()
                }
                activeSelection = null
            }
            fun applySelectionRange(newStart: Int, newEnd: Int) {
                val safeS = newStart.coerceIn(0, bodyText.length)
                val safeE = newEnd.coerceIn(safeS, bodyText.length)
                if (safeE <= safeS) return
                bodyTextViewRef?.let { tv ->
                    (tv.text as? Spannable)?.let { Selection.setSelection(it, safeS, safeE) }
                }
                activeSelection = ActiveTextSelection(
                    startOffset = safeS,
                    endOffset = safeE,
                    selectedText = bodyText.substring(safeS, safeE)
                )
            }
            if (sel != null) {
                SelectionGlassToolbar(
                    selection = sel,
                    isReattaching = reattachingAnnotationId != null,
                    onConfirmReattach = {
                        val annId = reattachingAnnotationId ?: return@SelectionGlassToolbar
                        onManuallyReattach(annId, sel.startOffset, sel.endOffset, bodyText)
                        reattachingAnnotationId = null
                        clearTextSelection()
                    },
                    onExpandSentence = {
                        val (s, e) = expandRangeToSentence(bodyText, sel.startOffset, sel.endOffset)
                        applySelectionRange(s, e)
                    },
                    onExpandParagraph = {
                        val (s, e) = expandRangeToParagraph(bodyText, sel.startOffset, sel.endOffset)
                        applySelectionRange(s, e)
                    },
                    onHighlight = { color ->
                        onCreateQuickHighlight(
                            AnnotationKind.HIGHLIGHT,
                            color,
                            sel.startOffset,
                            sel.endOffset,
                            sel.selectedText,
                            bodyText
                        )
                        clearTextSelection()
                    },
                    onUnderline = {
                        onCreateQuickHighlight(
                            AnnotationKind.UNDERLINE,
                            HighlightColor.YELLOW,
                            sel.startOffset,
                            sel.endOffset,
                            sel.selectedText,
                            bodyText
                        )
                        clearTextSelection()
                    },
                    onAddNote = {
                        onOpenNewNote(
                            AnnotationSection.BODY,
                            sel.startOffset,
                            sel.endOffset,
                            sel.selectedText,
                            bodyText
                        )
                        clearTextSelection()
                    },
                    onCopyPlain = {
                        onCopy(sel.selectedText, false)
                        clearTextSelection()
                    },
                    onCopyWithSource = {
                        onCopy(sel.selectedText, true)
                        clearTextSelection()
                    },
                    onShare = {
                        onShare(sel.selectedText)
                        clearTextSelection()
                    },
                    onDismiss = { clearTextSelection() },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                )
            }

            // Floating Offline-First / Gemini Online Persian Audio Reader (TTS Player)
            if (showAudioPlayer && activeSelection == null && tappedAnnotation == null) {
                AudioReaderPlayerBar(
                    state = ttsState,
                    messageTitle = message.displayTitle,
                    onPlayPause = { ttsManager.playOrPause() },
                    onPrevSentence = { ttsManager.previousChunk() },
                    onNextSentence = { ttsManager.nextChunk() },
                    onSeekToSentence = { idx -> ttsManager.seekToChunk(idx) },
                    onSpeedChanged = { rate ->
                        ttsManager.setSpeedRate(rate)
                        onTtsSpeedChanged(rate)
                    },
                    onToneChanged = { preset ->
                        ttsManager.setTonePreset(preset)
                        onTtsToneChanged(preset.key)
                    },
                    onEngineModeSelected = { mode -> ttsManager.setEngineMode(mode) },
                    onGeminiVoiceSelected = { voice -> ttsManager.setGeminiVoice(voice) },
                    onVoiceSelected = { name -> ttsManager.selectVoice(name) },
                    onOpenDeviceTtsSettings = { PersianTtsPlayerManager.launchInstallPersianVoice(context) },
                    onDownloadOfflinePack = { ttsManager.triggerOfflinePackDownload(autoPlayAfter = false) },
                    onClose = {
                        ttsManager.stop()
                        showAudioPlayer = false
                    },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                )
            }

            // Always-accessible floating step-by-step Undo pill whenever there is an annotation action to revert
            val anyBottomOverlayVisible = activeSelection != null || tappedAnnotation != null || showAudioPlayer
            androidx.compose.animation.AnimatedVisibility(
                visible = annotationUndoCount > 0,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(
                        start = 14.dp,
                        end = 14.dp,
                        bottom = if (anyBottomOverlayVisible) 186.dp else 18.dp
                    )
            ) {
                GlassSurface(
                    shape = RoundedCornerShape(22.dp),
                    shadowElevation = 10.dp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(22.dp))
                        .clickable(onClick = onUndoAnnotation)
                        .testTag("reader_floating_undo_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Undo,
                            contentDescription = stringResource(R.string.reader_undo_annotation),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (annotationUndoCount > 1) {
                                "بازگردانی (${PersianDigits.toPersian(annotationUndoCount)})"
                            } else {
                                "بازگردانی"
                            },
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        // Optional Wide Tablet Side Annotation Panel (left side in RTL)
        if (showInlineSideNotesPanel && sidePanelOpen) {
            VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Surface(
                modifier = Modifier
                    .width(320.dp)
                    .fillMaxHeight(),
                color = MaterialTheme.colorScheme.surface
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.reader_notes_panel),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        TextButton(
                            onClick = { onOpenNewNote(AnnotationSection.MESSAGE, 0, 0, "", "") }
                        ) {
                            Text("یادداشت جدید")
                        }
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                    if (activeNoteDraft != null && activeNoteDraft.messageId == message.id) {
                        NoteEditorContent(
                            draft = activeNoteDraft,
                            onUpdateDraft = onUpdateNoteDraft,
                            onSaveAndClose = onSaveAndCloseNoteDraft,
                            onDismiss = onDismissNoteDraft,
                            onRemoveColorOnly = {
                                activeNoteDraft.annotationId?.let { onRemoveColorOnly(it) }
                            },
                            onDelete = activeNoteDraft.annotationId?.let { id -> { onDeleteAnnotation(id) } },
                            modifier = Modifier.weight(1f)
                        )
                    } else if (annotations.isEmpty()) {
                        EmptyStateView(
                            icon = Icons.Outlined.EditNote,
                            title = "حاشیه‌ای ثبت نشده",
                            description = stringResource(R.string.reader_select_range_hint)
                        )
                    } else {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            annotations.forEach { ann ->
                                ReaderAnnotationCompactCard(
                                    annotation = ann,
                                    onEdit = { onOpenExistingNote(ann) },
                                    onShare = {
                                        val shareText = buildString {
                                            if (ann.selectedQuote.isNotBlank()) append("«${ann.selectedQuote}»")
                                            if (!ann.noteText.isNullOrBlank()) {
                                                if (isNotEmpty()) append("\n\n")
                                                append(ann.noteText)
                                            }
                                        }
                                        if (shareText.isNotBlank()) onShare(shareText)
                                    },
                                    onDelete = { onDeleteAnnotation(ann.id) },
                                    onRequestReattach = { reattachingAnnotationId = ann.id },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Edit Message Title Dialog
    if (showEditTitleDialog) {
        AlertDialog(
            onDismissRequest = { showEditTitleDialog = false },
            title = { Text(stringResource(R.string.reader_edit_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = editTitleInput,
                        onValueChange = { editTitleInput = it },
                        placeholder = { Text(stringResource(R.string.reader_edit_title_hint)) },
                        minLines = 2,
                        maxLines = 4,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth().testTag("edit_title_input")
                    )
                    if (!message.customTitle.isNullOrBlank()) {
                        TextButton(
                            onClick = {
                                onUpdateCustomTitle(null)
                                showEditTitleDialog = false
                            }
                        ) {
                            Text(stringResource(R.string.reader_restore_original_title))
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateCustomTitle(editTitleInput)
                        showEditTitleDialog = false
                    },
                    enabled = editTitleInput.trim().isNotEmpty(),
                    modifier = Modifier.testTag("edit_title_save_button")
                ) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditTitleDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    // Ready Highlights Digest Preview Dialog (already copied to clipboard!)
    if (highlightsDigestState is HighlightsDigestUiState.Ready) {
        AlertDialog(
            onDismissRequest = onDismissHighlightsDigest,
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = tokens.accentGold)
                    Text(stringResource(R.string.reader_send_highlights_title))
                }
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    highlightsDigestState.noteFa?.let { note ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                        ) {
                            Text(
                                text = note,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, tokens.accentGold.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = highlightsDigestState.formattedText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onShareRaw(highlightsDigestState.formattedText)
                        onDismissHighlightsDigest()
                    },
                    modifier = Modifier.testTag("digest_share_button")
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.sel_share))
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = { onCopyRaw(highlightsDigestState.formattedText) },
                        modifier = Modifier.testTag("digest_copy_again_button")
                    ) {
                        Text(stringResource(R.string.reader_copy_again))
                    }
                    TextButton(onClick = onDismissHighlightsDigest) {
                        Text(stringResource(R.string.action_close))
                    }
                }
            }
        )
    }

    if (showMessageAiSheet) {
        com.example.ui.components.MessageAiChatSheet(
            messageTitle = message.displayTitle,
            turns = messageChatTurns,
            isGenerating = messageChatGenerating,
            streamingText = messageChatStreamingText,
            errorFa = messageChatError,
            onSendPrompt = { promptText -> onSendMessageAiPrompt(bodyText, promptText) },
            onCopyText = onCopyRaw,
            onArchiveTurn = onArchiveMessageChatTurn,
            onDismissAndDiscard = {
                showMessageAiSheet = false
                onClearMessageAiChat()
            }
        )
    }

    // Typography & Theme Settings Bottom Sheet
    if (showTypographySheet) {
        ModalBottomSheet(
            onDismissRequest = { showTypographySheet = false },
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.reader_typography),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
                Text(text = stringResource(R.string.settings_theme_mode), style = MaterialTheme.typography.labelLarge)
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
                Text(
                    text = "${stringResource(R.string.settings_font_size)}: ${PersianDigits.toPersian(settings.fontSizeSp.toInt())}",
                    style = MaterialTheme.typography.labelLarge
                )
                Slider(value = settings.fontSizeSp, onValueChange = onChangeFontSize, valueRange = 13f..26f)
                Text(
                    text = "${stringResource(R.string.settings_line_height)}: ${PersianDigits.toPersian(String.format(java.util.Locale.US, "%.1f", settings.lineHeightMultiplier))}",
                    style = MaterialTheme.typography.labelLarge
                )
                Slider(value = settings.lineHeightMultiplier, onValueChange = onChangeLineHeight, valueRange = 1.4f..2.2f)
                Text(
                    text = "${stringResource(R.string.settings_margin)}: ${PersianDigits.toPersian(settings.horizontalMarginDp)}",
                    style = MaterialTheme.typography.labelLarge
                )
                Slider(value = settings.horizontalMarginDp.toFloat(), onValueChange = { onChangeMargin(it.toInt()) }, valueRange = 12f..36f)
            }
        }
    }
}

@Composable
private fun TappedAnnotationActionBar(
    annotation: AnnotationEntity,
    onChangeColor: (HighlightColor) -> Unit,
    onEdit: () -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    GlassSurface(
        modifier = modifier.widthIn(max = 520.dp).fillMaxWidth().testTag("tapped_annotation_bar"),
        shape = RoundedCornerShape(26.dp),
        shadowElevation = 16.dp
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    for (color in HighlightColor.selectableColors) {
                        val isCurrent = annotation.colorKey.equals(color.key, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(highlightSwatchColor(color))
                                .border(
                                    width = if (isCurrent) 2.5.dp else 1.dp,
                                    color = if (isCurrent) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.14f),
                                    shape = CircleShape
                                )
                                .clickable { onChangeColor(color) }
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_close), modifier = Modifier.size(18.dp))
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Prominent Delete option directly on tap!
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(onClick = onDelete)
                        .testTag("tapped_ann_delete_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.action_delete),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
                SelectionActionPill(Icons.Filled.EditNote, stringResource(R.string.sel_note), onEdit)
                SelectionActionPill(Icons.Filled.Share, stringResource(R.string.sel_share), onShare)
                SelectionActionPill(Icons.Filled.ContentCopy, stringResource(R.string.sel_copy), onCopy)
            }
        }
    }
}

@Composable
private fun SelectionGlassToolbar(
    selection: ActiveTextSelection,
    isReattaching: Boolean,
    onConfirmReattach: () -> Unit,
    onExpandSentence: () -> Unit,
    onExpandParagraph: () -> Unit,
    onHighlight: (HighlightColor) -> Unit,
    onUnderline: () -> Unit,
    onAddNote: () -> Unit,
    onCopyPlain: () -> Unit,
    onCopyWithSource: () -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    GlassSurface(
        modifier = modifier.widthIn(max = 540.dp).fillMaxWidth().testTag("selection_glass_toolbar"),
        shape = RoundedCornerShape(26.dp),
        shadowElevation = 16.dp
    ) {
        if (isReattaching) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "«${selection.selectedText.take(36)}…»",
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Button(onClick = onConfirmReattach) {
                    Text("تأیید اتصال")
                }
            }
            return@GlassSurface
        }

        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            // Selected quote preview + one-tap smart range expanders
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "«${selection.selectedText.replace('\n', ' ').trim()}»",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 6.dp)
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_close), modifier = Modifier.size(18.dp))
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClick = onExpandSentence)
                        .testTag("sel_expand_sentence_button")
                ) {
                    Text(
                        text = stringResource(R.string.sel_expand_sentence),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClick = onExpandParagraph)
                        .testTag("sel_expand_paragraph_button")
                ) {
                    Text(
                        text = stringResource(R.string.sel_expand_paragraph),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Generous easy-to-tap highlight color swatches
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = stringResource(R.string.sel_highlight),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 4.dp)
                )
                for (color in HighlightColor.selectableColors) {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(highlightSwatchColor(color))
                            .border(1.2.dp, Color.Black.copy(alpha = 0.16f), CircleShape)
                            .clickable { onHighlight(color) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SelectionActionPill(Icons.Filled.FormatUnderlined, stringResource(R.string.sel_underline), onUnderline)
                SelectionActionPill(Icons.Filled.EditNote, stringResource(R.string.sel_note), onAddNote)
                SelectionActionPill(Icons.Filled.ContentCopy, stringResource(R.string.sel_copy), onCopyPlain)
                SelectionActionPill(Icons.Filled.ContentCopy, stringResource(R.string.sel_copy_source), onCopyWithSource)
                SelectionActionPill(Icons.Filled.Share, stringResource(R.string.sel_share), onShare)
            }
        }
    }
}

@Composable
private fun SelectionActionPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

private data class UnderlineRange(
    val startOffset: Int,
    val endOffset: Int,
    val colorArgb: Int
)

/**
 * Custom RTL-safe TextView with:
 * 1. Thick rounded RTL underlines via Layout.getSelectionPath
 * 2. Instant onSelectionChanged callback for smooth floating toolbar activation
 * 3. Direct Stylus (pen) drag-to-highlight stroke detection + live translucent marker preview!
 */
private class AnnotatedReaderTextView(context: Context) : TextView(context) {
    var stylusHighlightModeEnabled: Boolean = false
    var onSelectionRangeChanged: ((Int, Int) -> Unit)? = null
    var onTapOffset: ((Int) -> Unit)? = null

    private var underlineRanges: List<UnderlineRange> = emptyList()
    private val underlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val selectionPath = Path()
    private val rectF = RectF()
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private var downX = 0f
    private var downY = 0f
    private var appliedBodyText: String? = null
    private var lastBgSpecs: List<Triple<Int, Int, Int>> = emptyList()
    private val managedBgSpans = mutableListOf<BackgroundColorSpan>()

    /**
     * Replaces TextView text ONLY when the underlying message body changes.
     * Highlight, underline, pulse, search spotlight, and TTS sentence updates mutate tracked
     * BackgroundColorSpans in place so the outer ScrollView never resets or jumps to the top!
     */
    fun applyBodyAndHighlights(bodyText: String, bgSpecs: List<Triple<Int, Int, Int>>) {
        val textChanged = appliedBodyText != bodyText || text.length != bodyText.length
        if (textChanged) {
            managedBgSpans.clear()
            setText(bodyText, BufferType.SPANNABLE)
            appliedBodyText = bodyText
            lastBgSpecs = emptyList()
        }
        if (!textChanged && lastBgSpecs == bgSpecs) return
        val sp = text as? Spannable ?: return
        val len = sp.length
        for (old in managedBgSpans) {
            sp.removeSpan(old)
        }
        managedBgSpans.clear()
        for ((rawS, rawE, argb) in bgSpecs) {
            val s = rawS.coerceIn(0, len)
            val e = rawE.coerceIn(s, len)
            if (e > s) {
                val span = BackgroundColorSpan(argb)
                sp.setSpan(span, s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                managedBgSpans.add(span)
            }
        }
        lastBgSpecs = bgSpecs.toList()
        invalidate()
    }

    fun setUnderlineRanges(ranges: List<UnderlineRange>) {
        if (underlineRanges != ranges) {
            underlineRanges = ranges
            invalidate()
        }
    }

    override fun onSelectionChanged(selStart: Int, selEnd: Int) {
        super.onSelectionChanged(selStart, selEnd)
        val len = text?.length ?: 0
        if (len == 0) return
        val lo = minOf(selStart, selEnd).coerceIn(0, len)
        val hi = maxOf(selStart, selEnd).coerceIn(lo, len)
        if (hi > lo) {
            post { onSelectionRangeChanged?.invoke(lo, hi) }
        }
    }

    internal fun offsetAt(x: Float, y: Float): Int {
        val hitLayout = layout ?: return -1
        val localY = (y - totalPaddingTop).toInt().coerceAtLeast(0)
        val localX = (x - totalPaddingLeft).coerceAtLeast(0f)
        val line = hitLayout.getLineForVertical(localY)
        return hitLayout.getOffsetForHorizontal(line, localX)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val toolType = event.getToolType(0)
        val isStylus = toolType == MotionEvent.TOOL_TYPE_STYLUS || toolType == MotionEvent.TOOL_TYPE_ERASER

        // Yield completely when stylus or Pen Highlight Mode is active so Compose pointerInput
        // handles horizontal highlighting and outer Compose verticalScroll scrolls/flings 100% natively!
        if (isStylus || stylusHighlightModeEnabled) {
            return false
        }

        // Normal reading mode: crisp selection handles + single tap on existing highlight/underline
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            downX = event.x
            downY = event.y
        }
        val handled = super.onTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_UP) {
            val moved = abs(event.x - downX) + abs(event.y - downY)
            if (moved < touchSlop * 1.5f) {
                val s = selectionStart.coerceIn(0, text.length)
                val e = selectionEnd.coerceIn(0, text.length)
                if (s == e) {
                    val off = offsetAt(event.x, event.y)
                    if (off >= 0) {
                        post { onTapOffset?.invoke(off) }
                    }
                }
            }
        }
        return handled
    }

    override fun onDraw(canvas: Canvas) {
        val layout = layout
        if (layout != null && underlineRanges.isNotEmpty() && !text.isNullOrEmpty()) {
            val density = resources.displayMetrics.density
            val thickness = 2.6f * density
            val cornerRadius = thickness / 2f
            val tx = totalPaddingLeft.toFloat()
            val ty = totalPaddingTop.toFloat()
            val maxLen = text.length

            canvas.save()
            canvas.translate(tx, ty)

            for (range in underlineRanges) {
                val start = range.startOffset.coerceIn(0, maxLen)
                val end = range.endOffset.coerceIn(start, maxLen)
                if (start >= end) continue

                underlinePaint.color = range.colorArgb
                val startLine = layout.getLineForOffset(start)
                val endLine = layout.getLineForOffset(end)
                for (line in startLine..endLine) {
                    val segStart = if (line == startLine) start else layout.getLineStart(line)
                    val segEnd = if (line == endLine) end else layout.getLineEnd(line)
                    if (segStart >= segEnd) continue

                    selectionPath.reset()
                    layout.getSelectionPath(segStart, segEnd, selectionPath)
                    selectionPath.computeBounds(rectF, true)
                    if (rectF.width() > 0f) {
                        val baseline = layout.getLineBaseline(line).toFloat()
                        val lineBottom = layout.getLineBottom(line).toFloat()
                        val barTop = (baseline + 4f * density).coerceAtMost(lineBottom - thickness)
                        canvas.drawRoundRect(
                            rectF.left,
                            barTop,
                            rectF.right,
                            barTop + thickness,
                            cornerRadius,
                            cornerRadius,
                            underlinePaint
                        )
                    }
                }
            }
            canvas.restore()
        }

        super.onDraw(canvas)
    }
}

private fun snapRangeToWords(text: String, rawStart: Int, rawEnd: Int): Pair<Int, Int> {
    if (text.isEmpty()) return 0 to 0
    var s = rawStart.coerceIn(0, text.length)
    var e = rawEnd.coerceIn(s, text.length)
    while (s > 0 && !text[s - 1].isWhitespace() && text[s - 1] !in "\n\r،؛.!؟«»()") {
        s--
    }
    while (e < text.length && !text[e].isWhitespace() && text[e] !in "\n\r،؛.!؟«»()") {
        e++
    }
    while (s < e && text[s].isWhitespace()) s++
    while (e > s && text[e - 1].isWhitespace()) e--
    return s to e
}

internal fun expandRangeToSentence(text: String, rawStart: Int, rawEnd: Int): Pair<Int, Int> {
    if (text.isEmpty()) return 0 to 0
    val terminators = ".!؟\n\r"
    var s = rawStart.coerceIn(0, text.length)
    var e = rawEnd.coerceIn(s, text.length)
    while (s > 0 && text[s - 1] !in terminators) {
        s--
    }
    while (e < text.length && text[e] !in terminators) {
        e++
    }
    if (e < text.length && text[e] in ".!؟") {
        e++
    }
    while (s < e && text[s].isWhitespace()) s++
    while (e > s && text[e - 1].isWhitespace()) e--
    return s to e
}

internal fun expandRangeToParagraph(text: String, rawStart: Int, rawEnd: Int): Pair<Int, Int> {
    if (text.isEmpty()) return 0 to 0
    var s = rawStart.coerceIn(0, text.length)
    var e = rawEnd.coerceIn(s, text.length)
    while (s > 0 && text[s - 1] != '\n' && text[s - 1] != '\r') {
        s--
    }
    while (e < text.length && text[e] != '\n' && text[e] != '\r') {
        e++
    }
    while (s < e && text[s].isWhitespace()) s++
    while (e > s && text[e - 1].isWhitespace()) e--
    return s to e
}

@Composable
private fun ReaderAnnotationCompactCard(
    annotation: AnnotationEntity,
    onEdit: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onRequestReattach: () -> Unit,
    modifier: Modifier = Modifier
) {
    val color = HighlightColor.fromKey(annotation.colorKey)
    val isUnderline = annotation.kind == AnnotationKind.UNDERLINE.name
    val needsReview = annotation.anchorStatus == AnchorStatus.NEEDS_REVIEW.name

    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onEdit),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(
            width = 1.dp,
            color = if (needsReview) {
                MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
            } else if (color != HighlightColor.NONE) {
                highlightSwatchColor(color).copy(alpha = 0.8f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        )
    ) {
        Column(modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    if (isUnderline) {
                        Icon(
                            imageVector = Icons.Filled.FormatUnderlined,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                    } else if (color != HighlightColor.NONE) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(highlightSwatchColor(color))
                        )
                    }
                    Text(
                        text = when {
                            needsReview -> stringResource(R.string.note_needs_review_badge)
                            isUnderline -> "زیرخط"
                            !annotation.noteText.isNullOrBlank() -> "یادداشت"
                            else -> "هایلایت"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (needsReview) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                    )
                    if (needsReview) {
                        TextButton(onClick = onRequestReattach) {
                            Text(stringResource(R.string.note_reattach_manual), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onShare,
                        modifier = Modifier.testTag("reader_ann_share_${annotation.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Share,
                            contentDescription = stringResource(R.string.sel_share),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.testTag("reader_ann_delete_${annotation.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = stringResource(R.string.action_delete),
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
            if (annotation.selectedQuote.isNotBlank()) {
                Text(
                    text = "«${annotation.selectedQuote}»",
                    style = MaterialTheme.typography.bodyMedium.copy(
                        textDecoration = if (isUnderline) TextDecoration.Underline else TextDecoration.None
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(end = 8.dp)
                )
            }
            if (!annotation.noteText.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = annotation.noteText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 8.dp)
                )
            }
        }
    }
}
