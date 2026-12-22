package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatColorReset
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.db.AnnotationKind
import com.example.data.db.HighlightColor
import com.example.ui.NoteDraftState
import com.example.ui.theme.LocalGlassTokens
import com.example.ui.theme.highlightSwatchColor

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteEditorBottomSheet(
    draft: NoteDraftState,
    onUpdateDraft: ((NoteDraftState) -> NoteDraftState) -> Unit,
    onSaveAndClose: () -> Unit,
    onDismiss: () -> Unit,
    onRemoveColorOnly: () -> Unit,
    onDelete: (() -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        NoteEditorContent(
            draft = draft,
            onUpdateDraft = onUpdateDraft,
            onSaveAndClose = onSaveAndClose,
            onDismiss = onDismiss,
            onRemoveColorOnly = onRemoveColorOnly,
            onDelete = onDelete,
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 8.dp)
        )
    }
}

@Composable
fun NoteEditorContent(
    draft: NoteDraftState,
    onUpdateDraft: ((NoteDraftState) -> NoteDraftState) -> Unit,
    onSaveAndClose: () -> Unit,
    onDismiss: () -> Unit,
    onRemoveColorOnly: () -> Unit,
    onDelete: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val tokens = LocalGlassTokens.current

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(bottom = 20.dp)
    ) {
        // Header Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (draft.selectedQuote.isBlank()) {
                    stringResource(R.string.note_message_level)
                } else {
                    stringResource(R.string.note_editor_title)
                },
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { onUpdateDraft { it.copy(isPinned = !it.isPinned) } },
                    modifier = Modifier.testTag("note_pin_button")
                ) {
                    Icon(
                        imageVector = if (draft.isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                        contentDescription = stringResource(if (draft.isPinned) R.string.note_unpin else R.string.note_pin),
                        tint = if (draft.isPinned) tokens.accentGold else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (onDelete != null && draft.annotationId != null) {
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.testTag("note_delete_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = stringResource(R.string.action_delete),
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.action_close),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Attached quote preview
        if (draft.selectedQuote.isNotBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (draft.color != HighlightColor.NONE) {
                        highlightSwatchColor(draft.color).copy(alpha = 0.8f)
                    } else {
                        MaterialTheme.colorScheme.outline
                    }
                )
            ) {
                Text(
                    text = "«${draft.selectedQuote}»",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                )
            }

            // 5 Color Swatches + Remove Color (without deleting attached note!)
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                for (c in HighlightColor.selectableColors) {
                    val isSelected = draft.color == c
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(highlightSwatchColor(c))
                            .border(
                                width = if (isSelected) 2.5.dp else 1.dp,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.15f),
                                shape = CircleShape
                            )
                            .clickable {
                                onUpdateDraft {
                                    it.copy(
                                        color = c,
                                        kind = if (it.kind == AnnotationKind.NOTE) AnnotationKind.HIGHLIGHT else it.kind
                                    )
                                }
                            }
                            .semantics { contentDescription = c.labelFa }
                    )
                }
                IconButton(
                    onClick = onRemoveColorOnly,
                    modifier = Modifier.testTag("note_remove_color_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.FormatColorReset,
                        contentDescription = stringResource(R.string.sel_remove_color),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Formatting quick helpers (bold / bullet list)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            TextButton(
                onClick = {
                    onUpdateDraft { current ->
                        val next = if (current.noteText.isBlank()) "**متن**" else "${current.noteText} **متن**"
                        current.copy(noteText = next)
                    }
                }
            ) {
                Icon(Icons.Filled.FormatBold, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(stringResource(R.string.note_bold_helper), style = MaterialTheme.typography.labelMedium)
            }
            TextButton(
                onClick = {
                    onUpdateDraft { current ->
                        val prefix = if (current.noteText.isBlank() || current.noteText.endsWith("\n")) "• " else "\n• "
                        current.copy(noteText = current.noteText + prefix)
                    }
                }
            ) {
                Icon(Icons.AutoMirrored.Filled.FormatListBulleted, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(stringResource(R.string.note_bullet_helper), style = MaterialTheme.typography.labelMedium)
            }
            if (draft.annotationId != null) {
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = stringResource(R.string.note_autosaved),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        OutlinedTextField(
            value = draft.noteText,
            onValueChange = { txt -> onUpdateDraft { it.copy(noteText = txt) } },
            placeholder = { Text(stringResource(R.string.note_editor_placeholder)) },
            shape = RoundedCornerShape(18.dp),
            minLines = 4,
            maxLines = 9,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("note_editor_input")
        )

        Spacer(modifier = Modifier.height(10.dp))

        OutlinedTextField(
            value = draft.tagsCsv,
            onValueChange = { tags -> onUpdateDraft { it.copy(tagsCsv = tags) } },
            placeholder = { Text(stringResource(R.string.note_tags_placeholder)) },
            shape = RoundedCornerShape(18.dp),
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("note_tags_input")
        )

        Spacer(modifier = Modifier.height(16.dp))

        Button(
            onClick = onSaveAndClose,
            shape = RoundedCornerShape(22.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("note_save_button")
        ) {
            Text(stringResource(R.string.action_save))
        }
    }
}
