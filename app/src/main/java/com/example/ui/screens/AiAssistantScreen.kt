package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.PersianDigits
import com.example.data.ai.AiAccuracyLevel
import com.example.data.ai.AiAnswerUiState
import com.example.data.ai.AiModelOption
import com.example.data.ai.GroundedSourceRef
import com.example.data.ai.parseThreeCategoryAiAnswer
import com.example.data.db.SavedAiQaEntity
import com.example.ui.components.LtrJalaliDateText
import com.example.ui.theme.LocalGlassTokens
import org.json.JSONArray

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiAssistantScreen(
    prompt: String,
    selectedModel: AiModelOption,
    selectedLevel: AiAccuracyLevel,
    aiAdvancedUnlocked: Boolean,
    aiState: AiAnswerUiState,
    savedIdForCurrentAnswer: Long?,
    savedArchive: List<SavedAiQaEntity>,
    savedMessagesCount: Int,
    bottomContentPadding: Dp,
    onPromptChanged: (String) -> Unit,
    onModelSelected: (AiModelOption) -> Unit,
    onLevelSelected: (AiAccuracyLevel) -> Unit,
    onTryUnlockAdvanced: (String) -> Boolean,
    onLockAdvanced: () -> Unit,
    onAsk: () -> Unit,
    onQuickPrompt: (String) -> Unit,
    onSaveCurrentToArchive: () -> Unit,
    onDeleteFromArchive: (Long) -> Unit,
    onCopyAnswer: (String) -> Unit = {},
    onOpenSourceMessage: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalGlassTokens.current
    val effectiveLevel = selectedModel.coerceLevel(selectedLevel)

    var showUnlockDialog by rememberSaveable { mutableStateOf(false) }
    var pinInput by rememberSaveable { mutableStateOf("") }
    var pinError by rememberSaveable { mutableStateOf(false) }
    var archiveExpanded by rememberSaveable { mutableStateOf(false) }
    var expandedArchiveId by rememberSaveable { mutableStateOf<Long?>(null) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("ai_assistant_screen"),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 12.dp,
            bottom = bottomContentPadding + 20.dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Header
        item(key = "header") {
            Column(modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.AutoAwesome,
                        contentDescription = null,
                        tint = tokens.accentGold,
                        modifier = Modifier.size(24.dp)
                    )
                    Text(
                        text = stringResource(R.string.ai_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "پاسخ‌ها در ۳ بخش مجزا ارائه می‌شوند: بیانات امام سید مجتبی خامنه ای (فقط از پیام‌های ذخیره‌شده)، بیانات امام شهید و بیانات امام خمینی.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (savedMessagesCount > 0) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "پایگاه پیام‌های ذخیره‌شده روی دستگاه: ${PersianDigits.toPersian(savedMessagesCount)} پیام",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                } else {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "هنوز پیامی روی دستگاه ذخیره نشده؛ بخش اول خالی گزارش می‌شود و بخش‌های دوم و سوم پاسخ می‌دهند.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Model & Accuracy Configuration Card (Default = FLASH_LITE + MINIMAL; others require PIN 8888)
        item(key = "config") {
            Surface(
                modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Psychology,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = stringResource(R.string.ai_model_label),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        if (aiAdvancedUnlocked) {
                            TextButton(
                                onClick = onLockAdvanced,
                                modifier = Modifier.testTag("ai_lock_button")
                            ) {
                                Icon(Icons.Filled.LockOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(stringResource(R.string.ai_lock_again), style = MaterialTheme.typography.labelSmall)
                            }
                        } else {
                            TextButton(
                                onClick = {
                                    pinInput = ""
                                    pinError = false
                                    showUnlockDialog = true
                                },
                                modifier = Modifier.testTag("ai_unlock_button")
                            ) {
                                Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("باز کردن با رمز", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AiModelOption.entries.forEach { option ->
                            val isLocked = !aiAdvancedUnlocked && option != AiModelOption.FLASH_LITE
                            FilterChip(
                                selected = selectedModel == option,
                                onClick = {
                                    if (isLocked) {
                                        pinInput = ""
                                        pinError = false
                                        showUnlockDialog = true
                                    } else {
                                        onModelSelected(option)
                                    }
                                },
                                leadingIcon = if (isLocked) {
                                    {
                                        Icon(
                                            imageVector = Icons.Filled.Lock,
                                            contentDescription = "قفل",
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                } else null,
                                label = { Text(option.displayName, maxLines = 1) },
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.testTag("ai_model_${option.modelId}")
                            )
                        }
                    }
                    Text(
                        text = selectedModel.subtitleFa,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = stringResource(R.string.ai_accuracy_label),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        selectedModel.supportedLevels.forEach { level ->
                            val isLocked = !aiAdvancedUnlocked && level != AiAccuracyLevel.MINIMAL
                            FilterChip(
                                selected = effectiveLevel == level,
                                onClick = {
                                    if (isLocked) {
                                        pinInput = ""
                                        pinError = false
                                        showUnlockDialog = true
                                    } else {
                                        onLevelSelected(level)
                                    }
                                },
                                leadingIcon = if (isLocked) {
                                    {
                                        Icon(
                                            imageVector = Icons.Filled.Lock,
                                            contentDescription = "قفل",
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                } else null,
                                label = { Text(level.labelFa, maxLines = 1) },
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.testTag("ai_level_${level.key}")
                            )
                        }
                    }
                    Text(
                        text = effectiveLevel.descriptionFa,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Question Box
        item(key = "input") {
            Surface(
                modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, tokens.accentGold.copy(alpha = 0.45f))
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    OutlinedTextField(
                        value = prompt,
                        onValueChange = onPromptChanged,
                        placeholder = { Text(stringResource(R.string.ai_prompt_hint)) },
                        trailingIcon = {
                            if (prompt.isNotEmpty()) {
                                IconButton(onClick = { onPromptChanged("") }) {
                                    Icon(
                                        Icons.Filled.Close,
                                        contentDescription = stringResource(R.string.action_close)
                                    )
                                }
                            }
                        },
                        minLines = 2,
                        maxLines = 5,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth().testTag("ai_prompt_input")
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = onAsk,
                        enabled = prompt.trim().length >= 3 && aiState !is AiAnswerUiState.Loading,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("ai_ask_button")
                    ) {
                        if (aiState is AiAnswerUiState.Loading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.ai_ask_button))
                    }
                }
            }
        }

        // Starter prompt suggestions when idle
        if (aiState is AiAnswerUiState.Idle) {
            item(key = "suggestions") {
                Row(
                    modifier = Modifier
                        .widthIn(max = 680.dp)
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val suggestions = listOf(
                        "دربارهٔ امید و جوانان چه توصیه‌ای شده است؟",
                        "وحدت و همدلی مردم چه جایگاهی دارد؟",
                        "وظیفهٔ ما در برابر تهدیدات و پیشرفت کشور چیست؟"
                    )
                    suggestions.forEach { sample ->
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(18.dp))
                                .clickable { onQuickPrompt(sample) }
                        ) {
                            Text(
                                text = sample,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            )
                        }
                    }
                }
            }
        }

        // Answer / Streaming / Error Output
        when (aiState) {
            AiAnswerUiState.Idle -> Unit
            AiAnswerUiState.Loading -> {
                item(key = "loading") {
                    Surface(
                        modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth(),
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text(
                                text = "در حال جست‌وجو در پیام‌ها و آماده‌سازی پاسخ مستند…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
            }

            is AiAnswerUiState.Streaming -> {
                item(key = "streaming") {
                    AiAnswerCard(
                        answerText = aiState.partialText,
                        modelLabel = aiState.usedModelLabel,
                        isStreaming = true,
                        usedFallback = false,
                        isSaved = false,
                        sources = aiState.sources,
                        onCopy = { onCopyAnswer(aiState.partialText) },
                        onToggleSave = {},
                        onOpenSourceMessage = onOpenSourceMessage,
                        modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth()
                    )
                }
            }

            is AiAnswerUiState.Success -> {
                item(key = "success") {
                    AiAnswerCard(
                        answerText = aiState.answerText,
                        modelLabel = aiState.usedModelLabel,
                        isStreaming = false,
                        usedFallback = aiState.usedFallback,
                        isSaved = savedIdForCurrentAnswer != null,
                        sources = aiState.sources,
                        onCopy = { onCopyAnswer(aiState.answerText) },
                        onToggleSave = {
                            if (savedIdForCurrentAnswer != null) {
                                onDeleteFromArchive(savedIdForCurrentAnswer)
                            } else {
                                onSaveCurrentToArchive()
                            }
                        },
                        onOpenSourceMessage = onOpenSourceMessage,
                        modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth()
                    )
                }
            }

            is AiAnswerUiState.Error -> {
                item(key = "error") {
                    Surface(
                        modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth(),
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f))
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.Top) {
                                Icon(
                                    imageVector = Icons.Outlined.ErrorOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = aiState.messageFa,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedButton(
                                onClick = onAsk,
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier.align(Alignment.End)
                            ) {
                                Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.action_retry))
                            }
                        }
                    }
                }
            }
        }

        // Collapsible Saved Q&A Archive Accordion (lists questions only; tap to expand answer & delete)
        item(key = "ai_archive_accordion") {
            Surface(
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxWidth()
                    .testTag("ai_archive_accordion"),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, tokens.accentGold.copy(alpha = 0.4f))
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { archiveExpanded = !archiveExpanded }
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                            .testTag("ai_archive_toggle"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.History,
                            contentDescription = null,
                            tint = tokens.accentGold,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.ai_archive_title),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (savedArchive.isEmpty()) {
                                    stringResource(R.string.ai_archive_empty)
                                } else {
                                    "${PersianDigits.toPersian(savedArchive.size)} پرسش ذخیره‌شده"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = if (archiveExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = if (archiveExpanded) "بستن آرشیو" else "باز کردن آرشیو",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }

                    AnimatedVisibility(
                        visible = archiveExpanded,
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
                            if (savedArchive.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.ai_archive_empty),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp)
                                )
                            } else {
                                savedArchive.forEach { entry ->
                                    val isOpen = expandedArchiveId == entry.id
                                    val sources = remember(entry.sourcesJson) { parseSourcesJson(entry.sourcesJson) }
                                    Surface(
                                        shape = RoundedCornerShape(16.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                        modifier = Modifier.fillMaxWidth().testTag("ai_archive_item_${entry.id}")
                                    ) {
                                        Column(modifier = Modifier.fillMaxWidth()) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable {
                                                        expandedArchiveId = if (isOpen) null else entry.id
                                                    }
                                                    .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = entry.question,
                                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = if (isOpen) 4 else 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                IconButton(
                                                    onClick = { onDeleteFromArchive(entry.id) },
                                                    modifier = Modifier.testTag("ai_archive_delete_${entry.id}")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Filled.DeleteOutline,
                                                        contentDescription = stringResource(R.string.ai_remove_from_archive),
                                                        tint = MaterialTheme.colorScheme.error,
                                                        modifier = Modifier.size(19.dp)
                                                    )
                                                }
                                            }
                                            AnimatedVisibility(visible = isOpen) {
                                                Column(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
                                                ) {
                                                    HorizontalDivider(
                                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                                                        modifier = Modifier.padding(bottom = 8.dp)
                                                    )
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.SpaceBetween
                                                    ) {
                                                        Text(
                                                            text = entry.modelLabel,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.primary
                                                        )
                                                        TextButton(onClick = { onCopyAnswer(entry.answerText) }) {
                                                            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                                                            Spacer(modifier = Modifier.width(4.dp))
                                                            Text("کپی", style = MaterialTheme.typography.labelSmall)
                                                        }
                                                    }
                                                    Spacer(modifier = Modifier.height(6.dp))
                                                    ThreeCategoryAnswerBody(answerText = entry.answerText)
                                                    if (sources.isNotEmpty()) {
                                                        Spacer(modifier = Modifier.height(8.dp))
                                                        sources.forEach { src ->
                                                            Surface(
                                                                shape = RoundedCornerShape(12.dp),
                                                                color = MaterialTheme.colorScheme.surface,
                                                                modifier = Modifier
                                                                    .fillMaxWidth()
                                                                    .padding(vertical = 2.dp)
                                                                    .clip(RoundedCornerShape(12.dp))
                                                                    .clickable { onOpenSourceMessage(src.messageId) }
                                                            ) {
                                                                Row(
                                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                                                    verticalAlignment = Alignment.CenterVertically,
                                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                                ) {
                                                                    Text(
                                                                        text = src.title,
                                                                        style = MaterialTheme.typography.labelSmall,
                                                                        maxLines = 1,
                                                                        overflow = TextOverflow.Ellipsis,
                                                                        modifier = Modifier.weight(1f)
                                                                    )
                                                                    if (src.dateFormatted.isNotBlank()) {
                                                                        Spacer(modifier = Modifier.width(6.dp))
                                                                        LtrJalaliDateText(
                                                                            dateText = src.dateFormatted,
                                                                            style = MaterialTheme.typography.labelSmall,
                                                                            color = MaterialTheme.colorScheme.primary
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
                }
            }
        }
    }

    if (showUnlockDialog) {
        AlertDialog(
            onDismissRequest = { showUnlockDialog = false },
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Filled.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(stringResource(R.string.ai_unlock_title))
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.ai_unlock_desc),
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = {
                            if (it.length <= 4) {
                                pinInput = it
                                pinError = false
                            }
                        },
                        label = { Text(stringResource(R.string.ai_unlock_hint)) },
                        singleLine = true,
                        isError = pinError,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth().testTag("ai_unlock_pin_input")
                    )
                    if (pinError) {
                        Text(
                            text = stringResource(R.string.ai_unlock_error),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (onTryUnlockAdvanced(pinInput)) {
                            showUnlockDialog = false
                            pinInput = ""
                            pinError = false
                        } else {
                            pinError = true
                        }
                    },
                    modifier = Modifier.testTag("ai_unlock_confirm_button")
                ) {
                    Text(stringResource(R.string.action_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showUnlockDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun AiAnswerCard(
    answerText: String,
    modelLabel: String,
    isStreaming: Boolean,
    usedFallback: Boolean,
    isSaved: Boolean,
    sources: List<GroundedSourceRef>,
    onCopy: () -> Unit,
    onToggleSave: () -> Unit,
    onOpenSourceMessage: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalGlassTokens.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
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
                    Icon(
                        imageVector = Icons.Outlined.AutoAwesome,
                        contentDescription = null,
                        tint = tokens.accentGold,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = modelLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (isStreaming) {
                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onCopy,
                            modifier = Modifier.testTag("ai_copy_answer_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ContentCopy,
                                contentDescription = "کپی پاسخ",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                        TextButton(
                            onClick = onToggleSave,
                            modifier = Modifier.testTag("ai_archive_save_button")
                        ) {
                            Icon(
                                imageVector = if (isSaved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkAdd,
                                contentDescription = null,
                                tint = if (isSaved) tokens.accentGold else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = stringResource(if (isSaved) R.string.ai_added_to_archive else R.string.ai_add_to_archive),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = if (isSaved) tokens.accentGold else MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
            if (usedFallback) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "به‌دلیل تأخیر یا محدودیت موقت، پاسخ با مدل سریع جایگزین تولید شد.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            ThreeCategoryAnswerBody(answerText = answerText)

            if (sources.isNotEmpty()) {
                Spacer(modifier = Modifier.height(14.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant)
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.ai_sources_label),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(6.dp))
                sources.forEach { src ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onOpenSourceMessage(src.messageId) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = src.title,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (src.dateFormatted.isNotBlank()) {
                                Spacer(modifier = Modifier.width(8.dp))
                                LtrJalaliDateText(
                                    dateText = src.dateFormatted,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ThreeCategoryAnswerBody(answerText: String) {
    val tokens = LocalGlassTokens.current
    val parsed = remember(answerText) { parseThreeCategoryAiAnswer(answerText) }
    if (parsed == null) {
        Text(
            text = answerText,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onBackground
        )
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (parsed.mojtabaSection.isNotBlank()) {
            CategorySectionCard(
                title = "بر اساس بیانات امام سید مجتبی خامنه ای",
                badge = "نقل‌قول مستقیم از آرشیو پیام‌ها",
                body = parsed.mojtabaSection,
                bgColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.32f),
                titleColor = MaterialTheme.colorScheme.primary
            )
        }
        if (parsed.shahidSection.isNotBlank()) {
            CategorySectionCard(
                title = "بر اساس بیانات امام شهید",
                badge = "فهرست بیانات و نقل‌قول‌ها با منبع",
                body = parsed.shahidSection,
                bgColor = tokens.accentGold.copy(alpha = 0.08f),
                borderColor = tokens.accentGold.copy(alpha = 0.4f),
                titleColor = MaterialTheme.colorScheme.onSurface
            )
        }
        if (parsed.khomeiniSection.isNotBlank()) {
            CategorySectionCard(
                title = "بر اساس بیانات امام خمینی",
                badge = "فهرست بیانات و نقل‌قول‌ها با منبع",
                body = parsed.khomeiniSection,
                bgColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                borderColor = MaterialTheme.colorScheme.outlineVariant,
                titleColor = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun CategorySectionCard(
    title: String,
    badge: String,
    body: String,
    bgColor: androidx.compose.ui.graphics.Color,
    borderColor: androidx.compose.ui.graphics.Color,
    titleColor: androidx.compose.ui.graphics.Color
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = titleColor
            )
            Text(
                text = badge,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
        }
    }
}

private fun parseSourcesJson(json: String): List<GroundedSourceRef> = runCatching {
    val arr = JSONArray(json)
    buildList {
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            add(
                GroundedSourceRef(
                    messageId = obj.optLong("messageId"),
                    title = obj.optString("title"),
                    dateFormatted = obj.optString("dateFormatted"),
                    excerpt = obj.optString("excerpt")
                )
            )
        }
    }
}.getOrDefault(emptyList())
