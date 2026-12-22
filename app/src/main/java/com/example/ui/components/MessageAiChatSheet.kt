package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ai.MessageChatTurn
import com.example.data.ai.verifyAiPin
import com.example.ui.theme.LocalGlassTokens

private val QUICK_MESSAGE_AI_PROMPTS = listOf(
    "این پیام را خلاصه و منظم کن",
    "به زبان نوجوانان یک جزوهٔ کوتاه و جذاب از این پیام بساز",
    "نکات کلیدی و عملی این پیام را فهرست کن",
    "۵ پرسش و پاسخ آموزشی برای مرور این پیام طرح کن"
)

/**
 * Interactive per-message AI chat sheet inside ReaderScreen.
 * - Protected by 4-digit PIN (8888 in Persian/Arabic/Latin digits).
 * - Supports copying answers and saving individual Q&As to the permanent archive (synced to Gmail).
 * - Closing the sheet clears any unarchived conversation automatically.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MessageAiChatSheet(
    messageTitle: String,
    turns: List<MessageChatTurn>,
    isGenerating: Boolean,
    streamingText: String,
    errorFa: String?,
    onSendPrompt: (String) -> Unit,
    onCopyText: (String) -> Unit,
    onArchiveTurn: (MessageChatTurn) -> Unit,
    onDismissAndDiscard: () -> Unit
) {
    val tokens = LocalGlassTokens.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var unlocked by remember { mutableStateOf(false) }
    var pinInput by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf(false) }
    var inputText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(turns.size, streamingText.length) {
        val lastIdx = turns.size + (if (streamingText.isNotBlank() || isGenerating) 1 else 0) - 1
        if (lastIdx >= 0) {
            runCatching { listState.animateScrollToItem(lastIdx) }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismissAndDiscard,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        modifier = Modifier.testTag("message_ai_chat_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(if (unlocked) 0.86f else 0.48f)
                .imePadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.AutoAwesome,
                        contentDescription = null,
                        tint = tokens.accentGold,
                        modifier = Modifier.size(22.dp)
                    )
                    Column {
                        Text(
                            text = "هوش مصنوعی دربارهٔ این پیام",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1
                        )
                        Text(
                            text = messageTitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(
                    onClick = onDismissAndDiscard,
                    modifier = Modifier.testTag("message_ai_close_button")
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "بستن و پاک‌کردن گفت‌وگوی آرشیونشده")
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

            if (!unlocked) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(34.dp)
                    )
                    Text(
                        text = "برای استفاده از هوش مصنوعی این پیام، رمز ۴ رقمی را وارد کنید.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = {
                            if (it.length <= 4) {
                                pinInput = it
                                pinError = false
                            }
                        },
                        label = { Text("رمز ۴ رقمی (فارسی یا انگلیسی)") },
                        singleLine = true,
                        isError = pinError,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.NumberPassword,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                if (verifyAiPin(pinInput)) {
                                    unlocked = true
                                    pinError = false
                                } else {
                                    pinError = true
                                }
                            }
                        ),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth().testTag("message_ai_pin_input")
                    )
                    if (pinError) {
                        Text(
                            text = "رمز واردشده نادرست است.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Button(
                        onClick = {
                            if (verifyAiPin(pinInput)) {
                                unlocked = true
                                pinError = false
                            } else {
                                pinError = true
                            }
                        },
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("message_ai_pin_confirm")
                    ) {
                        Text("ورود به گفت‌وگوی هوش مصنوعی")
                    }
                }
            } else {
                Text(
                    text = "پاسخ‌هایی که به آرشیو اضافه نشوند با بستن این پنجره خودکار پاک می‌شوند.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 6.dp)
                )

                // Quick action chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QUICK_MESSAGE_AI_PROMPTS.forEach { sample ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .clickable(enabled = !isGenerating) { onSendPrompt(sample) }
                        ) {
                            Text(
                                text = sample,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                }

                // Conversation list
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (turns.isEmpty() && !isGenerating && streamingText.isBlank()) {
                        item(key = "empty_chat") {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "هر درخواستی دربارهٔ همین پیام دارید بنویسید یا از دکمه‌های سریع بالا استفاده کنید؛ مثلاً «جزوه به زبان نوجوانان بساز» یا «نکات کلیدی را استخراج کن».",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                        }
                    }

                    items(turns, key = { it.id }) { turn ->
                        ChatTurnBubble(
                            turn = turn,
                            onCopy = { onCopyText(turn.text) },
                            onArchive = { onArchiveTurn(turn) }
                        )
                    }

                    if (isGenerating || streamingText.isNotBlank()) {
                        item(key = "streaming_turn") {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                        Text(
                                            text = "در حال نوشتن پاسخ…",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    if (streamingText.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = streamingText,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (!errorFa.isNullOrBlank()) {
                        item(key = "chat_error") {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.error.copy(alpha = 0.08f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.3f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = errorFa,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Input row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        placeholder = { Text("سؤال یا درخواست دربارهٔ این پیام…") },
                        maxLines = 3,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.weight(1f).testTag("message_ai_prompt_input")
                    )
                    Button(
                        onClick = {
                            val trimmed = inputText.trim()
                            if (trimmed.isNotEmpty() && !isGenerating) {
                                inputText = ""
                                onSendPrompt(trimmed)
                            }
                        },
                        enabled = inputText.isNotBlank() && !isGenerating,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.height(52.dp).testTag("message_ai_send_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "ارسال")
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatTurnBubble(
    turn: MessageChatTurn,
    onCopy: () -> Unit,
    onArchive: () -> Unit
) {
    val tokens = LocalGlassTokens.current
    if (turn.isUser) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.8f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = turn.text,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
            )
        }
    } else {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text(
                    text = turn.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onCopy,
                        modifier = Modifier.testTag("message_ai_copy_${turn.id}")
                    ) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("کپی", style = MaterialTheme.typography.labelSmall)
                    }
                    TextButton(
                        onClick = onArchive,
                        enabled = turn.savedArchiveId == null,
                        modifier = Modifier.testTag("message_ai_archive_${turn.id}")
                    ) {
                        Icon(
                            imageVector = if (turn.savedArchiveId != null) Icons.Filled.Bookmark else Icons.Outlined.BookmarkAdd,
                            contentDescription = null,
                            tint = if (turn.savedArchiveId != null) tokens.accentGold else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (turn.savedArchiveId != null) "آرشیو شد" else "افزودن به آرشیو",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (turn.savedArchiveId != null) tokens.accentGold else MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}
