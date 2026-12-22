package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.EdgeVoiceOption
import com.example.core.GeminiVoiceOption
import com.example.core.OfflinePackStatus
import com.example.core.PersianDigits
import com.example.core.TtsEngineMode
import com.example.core.TtsPlayerStatus
import com.example.core.TtsUiState
import com.example.ui.theme.LocalGlassTokens
import java.util.Locale

private val TTS_SPEED_OPTIONS = listOf(0.8f, 0.9f, 1.0f, 1.15f, 1.3f, 1.5f, 1.75f, 2.0f)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AudioReaderPlayerBar(
    state: TtsUiState,
    messageTitle: String,
    onPlayPause: () -> Unit,
    onPrevSentence: () -> Unit,
    onNextSentence: () -> Unit,
    onSeekToSentence: (Int) -> Unit,
    onSpeedChanged: (Float) -> Unit,
    onEngineModeSelected: (TtsEngineMode) -> Unit,
    onEdgeVoiceSelected: (EdgeVoiceOption) -> Unit,
    onGeminiVoiceSelected: (GeminiVoiceOption) -> Unit,
    onDownloadOfflinePack: () -> Unit = {},
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalGlassTokens.current
    var expanded by rememberSaveable { mutableStateOf(true) }
    var showVoiceSheet by rememberSaveable { mutableStateOf(false) }

    val progress = if (state.totalChunks > 1) {
        (state.currentChunkIndex.toFloat() / (state.totalChunks - 1).toFloat()).coerceIn(0f, 1f)
    } else 0f

    val pack = state.offlinePackState
    val speedLabel = rememberSpeedLabel(state.speedRate)
    val badgeLabel = when {
        state.activeEngine == TtsEngineMode.PIPER_OFFLINE && pack.status == OfflinePackStatus.READY ->
            "آفلاین رایگان"
        state.activeEngine == TtsEngineMode.PIPER_OFFLINE &&
            (pack.status == OfflinePackStatus.DOWNLOADING || pack.status == OfflinePackStatus.EXTRACTING) ->
            "در حال نصب ${PersianDigits.toPersian(pack.progressPercent)}٪"
        state.activeEngine == TtsEngineMode.PIPER_OFFLINE -> "نیازمند دریافت یک‌باره"
        state.activeEngine == TtsEngineMode.EDGE_ONLINE && state.isCachedChunk -> "آفلاین ذخیره‌شده"
        state.activeEngine == TtsEngineMode.EDGE_ONLINE -> "آنلاین رایگان"
        state.activeEngine == TtsEngineMode.GEMINI_ONLINE && state.isCachedChunk -> "آفلاین ذخیره‌شده"
        else -> "گویندهٔ جمنای"
    }
    val badgeIsOffline = (state.activeEngine == TtsEngineMode.PIPER_OFFLINE && pack.status == OfflinePackStatus.READY) ||
        state.isCachedChunk

    GlassSurface(
        modifier = modifier
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .testTag("audio_reader_player"),
        shape = RoundedCornerShape(26.dp),
        shadowElevation = 18.dp
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (state.isPlaying) {
                    PlayingMiniEqualizer(color = MaterialTheme.colorScheme.primary)
                } else {
                    Icon(
                        imageVector = Icons.Filled.Headphones,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "خوانش صوتی پیام",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (badgeIsOffline) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
                            } else {
                                MaterialTheme.colorScheme.secondaryContainer
                            }
                        ) {
                            Text(
                                text = badgeLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = if (badgeIsOffline) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                },
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                    }
                    if (!expanded) {
                        Text(
                            text = messageTitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (!expanded) {
                    IconButton(
                        onClick = onPlayPause,
                        enabled = state.status != TtsPlayerStatus.INITIALIZING,
                        modifier = Modifier.testTag("audio_mini_play_pause")
                    ) {
                        if (state.isSynthesizing) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(
                                imageVector = if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = if (state.isPlaying) "توقف موقت" else "پخش",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                IconButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier.testTag("audio_expand_toggle")
                ) {
                    Icon(
                        imageVector = if (expanded) Icons.Filled.ExpandMore else Icons.Filled.ExpandLess,
                        contentDescription = if (expanded) "جمع کردن پلیر" else "باز کردن پلیر",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("audio_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "بستن پلیر صوتی",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (!expanded) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(4.dp))
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                ) {
                    if (pack.status == OfflinePackStatus.DOWNLOADING ||
                        pack.status == OfflinePackStatus.EXTRACTING
                    ) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = pack.statusMessageFa ?: "در حال دریافت بستهٔ صوتی آفلاین رایگان…",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.primary
                                )
                                LinearProgressIndicator(
                                    progress = { (pack.progressPercent / 100f).coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(4.dp))
                                )
                            }
                        }
                    }

                    if (state.status == TtsPlayerStatus.ERROR) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.error.copy(alpha = 0.08f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.28f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = state.statusNoteFa ?: "خطا در خوانش صوتی پیام.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = onPlayPause,
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier.weight(1f).testTag("audio_retry_button")
                                    ) {
                                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("تلاش دوباره")
                                    }
                                    OutlinedButton(
                                        onClick = { showVoiceSheet = true },
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier.testTag("audio_switch_engine_button")
                                    ) {
                                        Icon(Icons.Outlined.Tune, contentDescription = null, modifier = Modifier.size(17.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("تنظیم صدا")
                                    }
                                }
                            }
                        }
                    } else {
                        if (state.totalChunks > 1) {
                            Slider(
                                value = state.currentChunkIndex.toFloat(),
                                onValueChange = { onSeekToSentence(it.toInt()) },
                                valueRange = 0f..(state.totalChunks - 1).toFloat(),
                                modifier = Modifier.fillMaxWidth().testTag("audio_seek_slider")
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "جملهٔ ${PersianDigits.toPersian(state.currentChunkIndex + 1)} از ${PersianDigits.toPersian(state.totalChunks)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = state.activeVoiceLabelFa,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        val curIdx = TTS_SPEED_OPTIONS.indexOfFirst { kotlin.math.abs(it - state.speedRate) < 0.03f }
                                        val next = TTS_SPEED_OPTIONS[(curIdx + 1) % TTS_SPEED_OPTIONS.size]
                                        onSpeedChanged(next)
                                    }
                                    .testTag("audio_speed_button")
                            ) {
                                Text(
                                    text = speedLabel,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                IconButton(
                                    onClick = onPrevSentence,
                                    enabled = state.currentChunkIndex > 0,
                                    modifier = Modifier.testTag("audio_prev_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.SkipNext,
                                        contentDescription = "جملهٔ قبلی",
                                        modifier = Modifier.size(28.dp)
                                    )
                                }

                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primary,
                                    shadowElevation = 6.dp,
                                    modifier = Modifier
                                        .size(54.dp)
                                        .clip(CircleShape)
                                        .clickable(enabled = state.status != TtsPlayerStatus.INITIALIZING, onClick = onPlayPause)
                                        .testTag("audio_play_pause_button")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        if (state.isBusy) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(24.dp),
                                                strokeWidth = 2.5.dp,
                                                color = MaterialTheme.colorScheme.onPrimary
                                            )
                                        } else {
                                            Icon(
                                                imageVector = if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                                contentDescription = if (state.isPlaying) "توقف موقت" else "پخش صوتی",
                                                tint = MaterialTheme.colorScheme.onPrimary,
                                                modifier = Modifier.size(30.dp)
                                            )
                                        }
                                    }
                                }

                                IconButton(
                                    onClick = onNextSentence,
                                    enabled = state.currentChunkIndex < (state.totalChunks - 1).coerceAtLeast(0),
                                    modifier = Modifier.testTag("audio_next_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.SkipPrevious,
                                        contentDescription = "جملهٔ بعدی",
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { showVoiceSheet = true }
                                    .testTag("audio_voice_settings_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Tune,
                                        contentDescription = "تنظیم صدا",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "صدا",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }

                        state.statusNoteFa?.let { note ->
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = note,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 3
                            )
                        }
                    }
                }
            }
        }
    }

    if (showVoiceSheet) {
        ModalBottomSheet(
            onDismissRequest = { showVoiceSheet = false },
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Outlined.RecordVoiceOver, contentDescription = null, tint = tokens.accentGold)
                    Text(
                        text = "تنظیم گوینده و سرعت خوانش",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                }

                Text("موتور خوانش", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TtsEngineMode.entries.forEach { mode ->
                        FilterChip(
                            selected = state.engineMode == mode,
                            onClick = { onEngineModeSelected(mode) },
                            label = { Text(mode.labelFa) }
                        )
                    }
                }

                when (state.engineMode) {
                    TtsEngineMode.PIPER_OFFLINE -> {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = pack.voiceLabelFa,
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = pack.statusMessageFa
                                        ?: "یک‌بار دریافت می‌شود و برای همیشه رایگان، نامحدود و کاملاً آفلاین روی گوشی می‌ماند.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (pack.status == OfflinePackStatus.NOT_DOWNLOADED ||
                                    pack.status == OfflinePackStatus.ERROR
                                ) {
                                    Button(
                                        onClick = onDownloadOfflinePack,
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.fillMaxWidth().testTag("audio_download_offline_pack")
                                    ) {
                                        Text("دریافت بستهٔ صوتی آفلاین رایگان (حدود ۶۴ مگابایت)")
                                    }
                                } else if (pack.status == OfflinePackStatus.DOWNLOADING ||
                                    pack.status == OfflinePackStatus.EXTRACTING
                                ) {
                                    LinearProgressIndicator(
                                        progress = { (pack.progressPercent / 100f).coerceIn(0f, 1f) },
                                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(4.dp))
                                    )
                                }
                            }
                        }
                    }
                    TtsEngineMode.EDGE_ONLINE -> {
                        Text("گویندهٔ آنلاین رایگان فارسی", style = MaterialTheme.typography.labelLarge)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            EdgeVoiceOption.entries.forEach { voice ->
                                FilterChip(
                                    selected = state.edgeVoice == voice,
                                    onClick = { onEdgeVoiceSelected(voice) },
                                    label = { Text(voice.labelFa) }
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "موتور عصبی آنلاین رایگان و نامحدود (بدون نیاز به فیلترشکن و بدون سقف استفاده). هر جمله پس از نخستین پخش روی گوشی ذخیره می‌شود تا دفعات بعد آفلاین پخش شود.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                            )
                        }
                    }
                    TtsEngineMode.GEMINI_ONLINE -> {
                        Text("گویندهٔ جمنای (آنلاین)", style = MaterialTheme.typography.labelLarge)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            GeminiVoiceOption.entries.forEach { voice ->
                                FilterChip(
                                    selected = state.geminiVoice == voice,
                                    onClick = { onGeminiVoiceSelected(voice) },
                                    label = { Text(voice.labelFa) }
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "دارای سقف استفادهٔ روزانه؛ برای نخستین پخش هر جمله اینترنت و فیلترشکن مناسب سرویس‌های گوگل لازم است. برای استفادهٔ رایگان و بدون فیلترشکن، «آنلاین رایگان» یا «آفلاین رایگان» را انتخاب کنید.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                            )
                        }
                    }
                }

                Text("سرعت خوانش", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TTS_SPEED_OPTIONS.forEach { rate ->
                        FilterChip(
                            selected = kotlin.math.abs(state.speedRate - rate) < 0.03f,
                            onClick = { onSpeedChanged(rate) },
                            label = { Text(rememberSpeedLabel(rate)) }
                        )
                    }
                }
            }
        }
    }
}

private fun rememberSpeedLabel(rate: Float): String {
    val formatted = String.format(Locale.US, "%.2f", rate).trimEnd('0').trimEnd('.')
    return "${PersianDigits.toPersian(formatted)}×"
}

@Composable
private fun PlayingMiniEqualizer(color: androidx.compose.ui.graphics.Color) {
    val infinite = rememberInfiniteTransition(label = "eq")
    val h1 by infinite.animateFloat(
        initialValue = 0.35f, targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(420, easing = LinearEasing), RepeatMode.Reverse),
        label = "b1"
    )
    val h2 by infinite.animateFloat(
        initialValue = 0.9f, targetValue = 0.3f,
        animationSpec = infiniteRepeatable(tween(340, easing = LinearEasing), RepeatMode.Reverse),
        label = "b2"
    )
    val h3 by infinite.animateFloat(
        initialValue = 0.45f, targetValue = 0.95f,
        animationSpec = infiniteRepeatable(tween(500, easing = LinearEasing), RepeatMode.Reverse),
        label = "b3"
    )
    Row(
        modifier = Modifier.size(20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        listOf(h1, h2, h3).forEach { frac ->
            Box(
                modifier = Modifier
                    .width(3.5.dp)
                    .height((16f * frac).dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(color)
            )
        }
    }
}
