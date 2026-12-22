package com.example.core

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.Voice as GeminiSdkVoice
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import kotlin.coroutines.resume

private const val TAG = "PersianTtsPlayer"
private const val GEMINI_TTS_MODEL = "gemini-3.1-flash-tts-preview"
private const val GEMINI_TTS_TIMEOUT_MS = 30_000L
private const val MAX_CACHED_TTS_FILES = 180
private val SAMPLE_RATE_REGEX = Regex("rate=(\\d+)", RegexOption.IGNORE_CASE)

enum class TtsEngineMode(
    val key: String,
    val labelFa: String
) {
    PIPER_OFFLINE("PIPER_OFFLINE", "آفلاین رایگان"),
    EDGE_ONLINE("EDGE_ONLINE", "آنلاین رایگان"),
    GEMINI_ONLINE("GEMINI_ONLINE", "گویندهٔ جمنای");

    companion object {
        fun fromKey(key: String?): TtsEngineMode =
            entries.firstOrNull { it.key == key } ?: PIPER_OFFLINE
    }
}

enum class GeminiVoiceOption(
    val voiceName: String,
    val labelFa: String,
    val shortLabelFa: String
) {
    CHARON("Charon", "صدای مردانهٔ گرم (چارون)", "مردانهٔ گرم"),
    ORUS("Orus", "صدای مردانهٔ آرام (اوروس)", "مردانهٔ آرام"),
    FENRIR("Fenrir", "صدای مردانهٔ عمیق (فنریر)", "مردانهٔ عمیق");

    companion object {
        fun fromName(name: String?): GeminiVoiceOption =
            entries.firstOrNull { it.voiceName.equals(name, ignoreCase = true) } ?: CHARON
    }
}

enum class TtsTonePreset(
    val key: String,
    val labelFa: String,
    val pitchValue: Float
) {
    MALE_DEEP("MALE_DEEP", "صدای مردانه (بم‌تر)", 0.78f),
    NATURAL("NATURAL", "صدای طبیعی", 1.0f),
    BRIGHT("BRIGHT", "صدای زیرتر", 1.15f);

    companion object {
        fun fromKey(key: String?): TtsTonePreset =
            entries.firstOrNull { it.key == key } ?: MALE_DEEP
    }
}

enum class TtsPlayerStatus {
    IDLE,
    INITIALIZING,
    READY,
    PLAYING,
    PAUSED,
    ERROR
}

data class TtsChunk(
    val index: Int,
    val text: String,
    val startOffset: Int,
    val endOffset: Int
)

data class TtsUiState(
    val status: TtsPlayerStatus = TtsPlayerStatus.IDLE,
    val engineMode: TtsEngineMode = TtsEngineMode.PIPER_OFFLINE,
    val activeEngine: TtsEngineMode = TtsEngineMode.PIPER_OFFLINE,
    val edgeVoice: EdgeVoiceOption = EdgeVoiceOption.FARID,
    val geminiVoice: GeminiVoiceOption = GeminiVoiceOption.CHARON,
    val currentChunkIndex: Int = 0,
    val totalChunks: Int = 0,
    val activeRange: IntRange? = null,
    val speedRate: Float = 1.0f,
    val tonePreset: TtsTonePreset = TtsTonePreset.MALE_DEEP,
    val isOfflineActive: Boolean = false,
    val isSynthesizing: Boolean = false,
    val isCachedChunk: Boolean = false,
    val offlinePackState: OfflineVoicePackState = OfflineVoicePackState(),
    val statusNoteFa: String? = null
) {
    val isPlaying: Boolean get() = status == TtsPlayerStatus.PLAYING
    val isBusy: Boolean get() = status == TtsPlayerStatus.INITIALIZING || isSynthesizing
    val activeVoiceLabelFa: String
        get() = when (activeEngine) {
            TtsEngineMode.PIPER_OFFLINE -> "صدای امیر • آفلاین رایگان"
            TtsEngineMode.EDGE_ONLINE -> edgeVoice.shortLabelFa
            TtsEngineMode.GEMINI_ONLINE -> geminiVoice.shortLabelFa
        }
}

/**
 * Splits Persian message text cleanly into sentence chunks under TTS utterance limits,
 * preserving exact character offsets for live sentence highlighting and smooth seeking.
 */
fun splitTextIntoTtsChunks(fullText: String, maxChunkChars: Int = 280): List<TtsChunk> {
    if (fullText.isBlank()) return emptyList()
    val chunks = mutableListOf<TtsChunk>()
    val len = fullText.length
    var cursor = 0

    while (cursor < len) {
        while (cursor < len && fullText[cursor].isWhitespace()) cursor++
        if (cursor >= len) break

        var end = cursor
        while (end < len) {
            val ch = fullText[end]
            if (ch == '\n' || ch == '\r') break
            if ((ch == '.' || ch == '!' || ch == '؟' || ch == '؛') && end > cursor + 12) {
                end++
                break
            }
            if (end - cursor >= maxChunkChars) {
                val lastSpace = fullText.lastIndexOf(' ', startIndex = end)
                if (lastSpace > cursor + 40) {
                    end = lastSpace
                }
                break
            }
            end++
        }

        var trimmedStart = cursor
        var trimmedEnd = end.coerceAtMost(len)
        while (trimmedStart < trimmedEnd && fullText[trimmedStart].isWhitespace()) trimmedStart++
        while (trimmedEnd > trimmedStart && fullText[trimmedEnd - 1].isWhitespace()) trimmedEnd--

        if (trimmedEnd > trimmedStart) {
            val piece = fullText.substring(trimmedStart, trimmedEnd)
            if (piece.any { it.isLetterOrDigit() }) {
                chunks.add(
                    TtsChunk(
                        index = chunks.size,
                        text = piece,
                        startOffset = trimmedStart,
                        endOffset = trimmedEnd
                    )
                )
            }
        }
        cursor = end.coerceAtLeast(cursor + 1)
    }
    return chunks
}

private val MALE_VOICE_HINTS = listOf(
    "male", "-m-", "_m_", "fam", "fad", "man", "dariush", "kian", "homayoun", "reza", "ali", "farhad", "parsa"
)
private val FEMALE_VOICE_HINTS = listOf(
    "female", "-f-", "_f_", "woman", "sara", "mina", "maryam", "zahra", "faf", "fae"
)

internal fun scorePersianVoicePreference(name: String, isOffline: Boolean): Int {
    val low = name.lowercase(Locale.US)
    var score = 0
    if (isOffline) score += 100
    if (MALE_VOICE_HINTS.any { low.contains(it) } && FEMALE_VOICE_HINTS.none { low.contains(it) }) {
        score += 40
    } else if (FEMALE_VOICE_HINTS.any { low.contains(it) }) {
        score -= 20
    }
    if (low.contains("ir")) score += 10
    return score
}

internal fun parsePcmSampleRate(mimeType: String): Int {
    val parsed = SAMPLE_RATE_REGEX.find(mimeType)?.groupValues?.getOrNull(1)?.toIntOrNull()
    return if (parsed != null && parsed in 8000..96000) parsed else 24_000
}

internal fun formatTtsError(error: Throwable, isEdgeEngine: Boolean = false): String {
    val raw = error.message.orEmpty()
    val low = raw.lowercase(Locale.US)
    if (isEdgeEngine) {
        return when {
            error is TimeoutCancellationException || "timeout" in low || "timed out" in low ->
                "اتصال به سرویس خوانش آنلاین رایگان بیش از حد طول کشید. اینترنت را بررسی کرده و دوباره تلاش کنید."
            "unknownhost" in low || "network" in low || "unable to resolve host" in low || "connect" in low ->
                "اتصال اینترنت در دسترس نیست. برای نخستین پخش هر جمله باید آنلاین باشید؛ جملات پخش‌شده آفلاین ذخیره می‌شوند."
            "403" in low || "forbidden" in low ->
                "سرویس خوانش آنلاین رایگان موقتاً پاسخ نداد. ساعت گوشی را روی تنظیم خودکار بگذارید یا از «آفلاین رایگان» استفاده کنید."
            else ->
                "خطا در دریافت صدای آنلاین رایگان. اتصال اینترنت را بررسی کنید یا «آفلاین رایگان» را برگزینید."
        }
    }
    return when {
        error is TimeoutCancellationException || "timeout" in low || "timed out" in low ->
            "دریافت صدای آنلاین بیش از حد طول کشید. اینترنت و فیلترشکن سرویس‌های گوگل را بررسی کرده و دوباره تلاش کنید."
        "app check" in low || "appcheck" in low ->
            "خطای اعتبارسنجی App Check برای گویندهٔ جمنای. روی نسخهٔ انتشاریافته امتحان کنید یا «آنلاین رایگان» / «آفلاین رایگان» را برگزینید."
        "<!doctype html" in low || "<html" in low || "403" in low || "forbidden" in low ||
            "verifyassertion" in low || "permission" in low || "unavailable" in low ->
            "برای استفاده از گویندهٔ جمنای، اینترنت و فیلترشکن مناسب سرویس‌های گوگل را فعال کنید؛ یا بدون فیلترشکن از «آنلاین رایگان» استفاده کنید."
        "quota" in low || "429" in low || "resource_exhausted" in low ->
            "سقف موقت درخواست‌های گویندهٔ جمنای پر شده است. از «آنلاین رایگان» یا «آفلاین رایگان» استفاده کنید."
        "unknownhost" in low || "network" in low || "unable to resolve host" in low || "connect" in low ->
            "اتصال اینترنت در دسترس نیست. برای نخستین پخش هر جمله باید آنلاین باشید؛ جملات پخش‌شده آفلاین ذخیره می‌شوند."
        else ->
            "خطا در دریافت صدای آنلاین. اتصال اینترنت و فیلترشکن خود را بررسی کنید یا «آنلاین رایگان» را انتخاب نمایید."
    }
}

private data class CachedAudio(val bytes: ByteArray, val mimeType: String)

/**
 * Clean 3-engine Persian Audio Reader (no system device TTS):
 * 1. PIPER_OFFLINE — Free, unlimited, 100% offline Sherpa-ONNX / Piper Persian voice (one-time ~64MB download).
 * 2. EDGE_ONLINE   — Free, unlimited natural Microsoft Edge Persian neural voices (`fa-IR-FaridNeural` /
 *                    `fa-IR-DilaraNeural`), accessible without VPN, with local MP3 disk cache.
 * 3. GEMINI_ONLINE — Optional Gemini online voices (`Firebase.ai`), requires VPN & subject to daily quota.
 */
class PersianTtsPlayerManager(private val appContext: Context) {
    private val _state = MutableStateFlow(TtsUiState())
    val state: StateFlow<TtsUiState> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cacheDir = File(appContext.cacheDir, "tts_cache").apply { mkdirs() }
    private val piperEngine = PiperOfflineTtsEngine(appContext)
    private val edgeEngine = EdgeOnlineTtsEngine(appContext)

    private var chunks: List<TtsChunk> = emptyList()
    private var currentTextKey: String = ""
    private var pendingPiperAutoPlay = false
    private var userPausedOrStopped = true

    private var playbackJob: Job? = null
    private var prefetchJob: Job? = null
    private val piperCache = HashMap<String, SynthesizedPcmAudio>()
    private var activeAudioTrack: AudioTrack? = null
    private var activeMediaPlayer: MediaPlayer? = null

    init {
        scope.launch {
            piperEngine.packState.collect { pack ->
                val cur = _state.value
                _state.value = cur.copy(
                    offlinePackState = pack,
                    isOfflineActive = if (cur.activeEngine == TtsEngineMode.PIPER_OFFLINE) {
                        pack.status == OfflinePackStatus.READY
                    } else {
                        cur.isOfflineActive
                    }
                )
            }
        }
    }

    fun prepareText(textKey: String, fullText: String, initialSpeed: Float, initialTone: TtsTonePreset) {
        if (currentTextKey != textKey) {
            stopInternal(resetPosition = true)
            currentTextKey = textKey
            chunks = splitTextIntoTtsChunks(fullText)
            val firstText = chunks.firstOrNull()?.text
            _state.value = _state.value.copy(
                status = TtsPlayerStatus.READY,
                currentChunkIndex = 0,
                totalChunks = chunks.size,
                activeRange = null,
                speedRate = initialSpeed.coerceIn(0.75f, 2.0f),
                tonePreset = initialTone,
                isCachedChunk = isCurrentEngineChunkCached(firstText)
            )
        } else if (chunks.isEmpty() && fullText.isNotBlank()) {
            chunks = splitTextIntoTtsChunks(fullText)
            _state.value = _state.value.copy(totalChunks = chunks.size)
        }
    }

    fun ensureInitialized() {
        piperEngine.autoEnsureDownloadedIfOnline()
    }

    fun triggerOfflinePackDownload(autoPlayAfter: Boolean = false) {
        if (autoPlayAfter) pendingPiperAutoPlay = true
        piperEngine.startDownload {
            if (pendingPiperAutoPlay && chunks.isNotEmpty()) {
                pendingPiperAutoPlay = false
                startSpeakingPiperFrom(_state.value.currentChunkIndex)
            }
        }
    }

    fun playOrPause() {
        val current = _state.value
        if (current.isPlaying || current.isSynthesizing) {
            pause()
            return
        }
        if (chunks.isEmpty()) return

        when (current.engineMode) {
            TtsEngineMode.PIPER_OFFLINE -> {
                if (piperEngine.isModelReadyOnDisk()) {
                    startSpeakingPiperFrom(current.currentChunkIndex)
                } else {
                    pendingPiperAutoPlay = true
                    _state.value = current.copy(
                        activeEngine = TtsEngineMode.PIPER_OFFLINE,
                        status = TtsPlayerStatus.READY,
                        statusNoteFa = "در حال دریافت یک‌بارهٔ بستهٔ صوتی آفلاین رایگان… پس از نصب، پخش خودکار آغاز می‌شود."
                    )
                    triggerOfflinePackDownload(autoPlayAfter = true)
                }
            }
            TtsEngineMode.EDGE_ONLINE -> {
                startSpeakingEdgeFrom(current.currentChunkIndex)
            }
            TtsEngineMode.GEMINI_ONLINE -> {
                startSpeakingGeminiFrom(current.currentChunkIndex)
            }
        }
    }

    fun setEngineMode(mode: TtsEngineMode) {
        val wasPlaying = _state.value.isPlaying || _state.value.isSynthesizing
        val curIdx = _state.value.currentChunkIndex
        stopInternal(resetPosition = false)

        val curText = chunks.getOrNull(curIdx)?.text
        val cached = isChunkCachedFor(mode, curText)
        val note = when (mode) {
            TtsEngineMode.PIPER_OFFLINE ->
                if (piperEngine.isModelReadyOnDisk()) {
                    "صدای رایگان، نامحدود و کاملاً آفلاین فارسی آماده است."
                } else {
                    "بستهٔ صوتی آفلاین رایگان (یک‌باره، حدود ۶۴ مگابایت) آمادهٔ دریافت است."
                }
            TtsEngineMode.EDGE_ONLINE ->
                "خوانش آنلاین رایگان و نامحدود فارسی آماده است (بدون نیاز به فیلترشکن؛ جملات پخش‌شده آفلاین ذخیره می‌شوند)."
            TtsEngineMode.GEMINI_ONLINE ->
                "گویندهٔ جمنای انتخاب شد (دارای سقف روزانه؛ نیازمند اینترنت و فیلترشکن)."
        }

        _state.value = _state.value.copy(
            engineMode = mode,
            activeEngine = mode,
            status = TtsPlayerStatus.READY,
            isOfflineActive = when (mode) {
                TtsEngineMode.PIPER_OFFLINE -> piperEngine.isModelReadyOnDisk()
                TtsEngineMode.EDGE_ONLINE, TtsEngineMode.GEMINI_ONLINE -> cached
            },
            isCachedChunk = cached,
            statusNoteFa = note
        )

        if (wasPlaying) {
            playOrPause()
        }
    }

    fun setEdgeVoice(voice: EdgeVoiceOption) {
        val wasPlaying = _state.value.isPlaying || _state.value.isSynthesizing
        val curIdx = _state.value.currentChunkIndex
        val cached = edgeEngine.isCached(chunks.getOrNull(curIdx)?.text, voice)
        _state.value = _state.value.copy(
            edgeVoice = voice,
            isCachedChunk = cached,
            isOfflineActive = if (_state.value.activeEngine == TtsEngineMode.EDGE_ONLINE) cached else _state.value.isOfflineActive
        )
        if (wasPlaying && _state.value.activeEngine == TtsEngineMode.EDGE_ONLINE) {
            startSpeakingEdgeFrom(curIdx)
        }
    }

    fun setGeminiVoice(voice: GeminiVoiceOption) {
        val wasPlaying = _state.value.isPlaying || _state.value.isSynthesizing
        val curIdx = _state.value.currentChunkIndex
        val cached = isGeminiChunkCached(chunks.getOrNull(curIdx)?.text, voice)
        _state.value = _state.value.copy(
            geminiVoice = voice,
            isCachedChunk = cached,
            isOfflineActive = if (_state.value.activeEngine == TtsEngineMode.GEMINI_ONLINE) cached else _state.value.isOfflineActive
        )
        if (wasPlaying && _state.value.activeEngine == TtsEngineMode.GEMINI_ONLINE) {
            startSpeakingGeminiFrom(curIdx)
        }
    }

    private fun startSpeakingPiperFrom(index: Int) {
        if (chunks.isEmpty()) return
        cancelJobsAndAudio()

        val safeStart = index.coerceIn(0, chunks.lastIndex)
        userPausedOrStopped = false

        playbackJob = scope.launch {
            var idx = safeStart
            while (isActive && !userPausedOrStopped && idx < chunks.size) {
                val chunk = chunks[idx]
                val speed = _state.value.speedRate.coerceIn(0.75f, 2.0f)
                val cacheKey = "${chunk.text}|${"%.2f".format(speed)}"
                val cached = piperCache[cacheKey]

                _state.value = _state.value.copy(
                    status = if (cached != null) TtsPlayerStatus.PLAYING else TtsPlayerStatus.READY,
                    activeEngine = TtsEngineMode.PIPER_OFFLINE,
                    currentChunkIndex = idx,
                    activeRange = chunk.startOffset until chunk.endOffset,
                    isSynthesizing = cached == null,
                    isOfflineActive = true,
                    statusNoteFa = if (cached != null) {
                        "پخش رایگان و آفلاین • صدای امیر"
                    } else {
                        "در حال تولید صدا روی دستگاه (آفلاین رایگان)…"
                    }
                )

                val synth = cached ?: piperEngine.synthesize(chunk.text, speed).getOrElse { err ->
                    Log.e(TAG, "Piper offline TTS failed on chunk $idx", err)
                    if (!userPausedOrStopped) {
                        userPausedOrStopped = true
                        _state.value = _state.value.copy(
                            status = TtsPlayerStatus.ERROR,
                            isSynthesizing = false,
                            statusNoteFa = err.localizedMessage ?: "خطا در خوانش آفلاین فارسی."
                        )
                    }
                    return@launch
                }

                if (userPausedOrStopped || !isActive) return@launch
                piperCache[cacheKey] = synth
                if (piperCache.size > 16) {
                    val firstKey = piperCache.keys.firstOrNull()
                    if (firstKey != null && firstKey != cacheKey) piperCache.remove(firstKey)
                }

                val nextChunk = chunks.getOrNull(idx + 1)
                if (nextChunk != null) {
                    val nextKey = "${nextChunk.text}|${"%.2f".format(speed)}"
                    if (!piperCache.containsKey(nextKey)) {
                        prefetchJob?.cancel()
                        prefetchJob = scope.launch {
                            piperEngine.synthesize(nextChunk.text, speed).onSuccess { pcm ->
                                piperCache[nextKey] = pcm
                            }
                        }
                    }
                }

                _state.value = _state.value.copy(
                    status = TtsPlayerStatus.PLAYING,
                    activeEngine = TtsEngineMode.PIPER_OFFLINE,
                    currentChunkIndex = idx,
                    activeRange = chunk.startOffset until chunk.endOffset,
                    isSynthesizing = false,
                    isOfflineActive = true,
                    statusNoteFa = "پخش آفلاین رایگان و نامحدود • صدای امیر"
                )

                val ok = playPcm16Mono(synth.pcm16Bytes, synth.sampleRate, speed = 1.0f)
                if (!ok) {
                    if (!userPausedOrStopped) {
                        userPausedOrStopped = true
                        _state.value = _state.value.copy(
                            status = TtsPlayerStatus.ERROR,
                            isSynthesizing = false,
                            statusNoteFa = "خطا در پخش صدای آفلاین روی دستگاه."
                        )
                    }
                    return@launch
                }
                idx++
            }

            if (!userPausedOrStopped && isActive) {
                userPausedOrStopped = true
                _state.value = _state.value.copy(
                    status = TtsPlayerStatus.READY,
                    currentChunkIndex = 0,
                    activeRange = null,
                    isSynthesizing = false,
                    statusNoteFa = "خوانش کامل پیام به پایان رسید."
                )
            }
        }
    }

    private fun startSpeakingEdgeFrom(index: Int) {
        if (chunks.isEmpty()) return
        cancelJobsAndAudio()

        val safeStart = index.coerceIn(0, chunks.lastIndex)
        userPausedOrStopped = false

        playbackJob = scope.launch {
            var idx = safeStart
            while (isActive && !userPausedOrStopped && idx < chunks.size) {
                val chunk = chunks[idx]
                val voice = _state.value.edgeVoice
                val cached = edgeEngine.readCached(chunk.text, voice)

                _state.value = _state.value.copy(
                    status = if (cached != null) TtsPlayerStatus.PLAYING else TtsPlayerStatus.READY,
                    activeEngine = TtsEngineMode.EDGE_ONLINE,
                    currentChunkIndex = idx,
                    activeRange = chunk.startOffset until chunk.endOffset,
                    isSynthesizing = cached == null,
                    isCachedChunk = cached != null,
                    isOfflineActive = cached != null,
                    statusNoteFa = if (cached != null) {
                        "در حال پخش از حافظهٔ آفلاین دستگاه"
                    } else {
                        "در حال دریافت صدای آنلاین رایگان (بدون فیلترشکن)…"
                    }
                )

                val mp3Bytes = cached ?: edgeEngine.synthesizeMp3(chunk.text, voice).getOrElse { err ->
                    Log.e(TAG, "Edge online TTS failed on chunk $idx", err)
                    if (!userPausedOrStopped) {
                        userPausedOrStopped = true
                        _state.value = _state.value.copy(
                            status = TtsPlayerStatus.ERROR,
                            isSynthesizing = false,
                            isOfflineActive = false,
                            statusNoteFa = formatTtsError(err, isEdgeEngine = true)
                        )
                    }
                    return@launch
                }

                if (userPausedOrStopped || !isActive) return@launch

                val nextChunk = chunks.getOrNull(idx + 1)
                if (nextChunk != null && !edgeEngine.isCached(nextChunk.text, voice)) {
                    prefetchJob?.cancel()
                    prefetchJob = scope.launch {
                        edgeEngine.synthesizeMp3(nextChunk.text, voice)
                    }
                }

                _state.value = _state.value.copy(
                    status = TtsPlayerStatus.PLAYING,
                    activeEngine = TtsEngineMode.EDGE_ONLINE,
                    currentChunkIndex = idx,
                    activeRange = chunk.startOffset until chunk.endOffset,
                    isSynthesizing = false,
                    isCachedChunk = cached != null,
                    isOfflineActive = cached != null,
                    statusNoteFa = if (cached != null) {
                        "پخش از حافظهٔ آفلاین • ${voice.shortLabelFa}"
                    } else {
                        "پخش آنلاین رایگان • ذخیره شد برای دفعات بعد"
                    }
                )

                val ok = playEncodedMedia(mp3Bytes, "audio/mpeg", _state.value.speedRate)
                if (!ok) {
                    if (!userPausedOrStopped) {
                        userPausedOrStopped = true
                        _state.value = _state.value.copy(
                            status = TtsPlayerStatus.ERROR,
                            isSynthesizing = false,
                            statusNoteFa = "خطا در پخش فایل صوتی دریافت‌شده."
                        )
                    }
                    return@launch
                }
                idx++
            }

            if (!userPausedOrStopped && isActive) {
                userPausedOrStopped = true
                _state.value = _state.value.copy(
                    status = TtsPlayerStatus.READY,
                    currentChunkIndex = 0,
                    activeRange = null,
                    isSynthesizing = false,
                    statusNoteFa = "خوانش کامل پیام به پایان رسید."
                )
            }
        }
    }

    private fun startSpeakingGeminiFrom(index: Int) {
        if (chunks.isEmpty()) return
        cancelJobsAndAudio()

        val safeStart = index.coerceIn(0, chunks.lastIndex)
        userPausedOrStopped = false

        playbackJob = scope.launch {
            var idx = safeStart
            while (isActive && !userPausedOrStopped && idx < chunks.size) {
                val chunk = chunks[idx]
                val voice = _state.value.geminiVoice
                val cached = readCachedAudio(chunk.text, voice)

                _state.value = _state.value.copy(
                    status = if (cached != null) TtsPlayerStatus.PLAYING else TtsPlayerStatus.READY,
                    activeEngine = TtsEngineMode.GEMINI_ONLINE,
                    currentChunkIndex = idx,
                    activeRange = chunk.startOffset until chunk.endOffset,
                    isSynthesizing = cached == null,
                    isCachedChunk = cached != null,
                    isOfflineActive = cached != null,
                    statusNoteFa = if (cached != null) {
                        "در حال پخش از حافظهٔ آفلاین دستگاه"
                    } else {
                        "در حال تولید صدای جمنای…"
                    }
                )

                val audio = cached ?: try {
                    fetchGeminiAudio(chunk.text, voice)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Gemini TTS failed on chunk $idx", e)
                    if (!userPausedOrStopped) {
                        userPausedOrStopped = true
                        _state.value = _state.value.copy(
                            status = TtsPlayerStatus.ERROR,
                            isSynthesizing = false,
                            isOfflineActive = false,
                            statusNoteFa = formatTtsError(e, isEdgeEngine = false)
                        )
                    }
                    return@launch
                }

                if (userPausedOrStopped || !isActive) return@launch

                val nextChunk = chunks.getOrNull(idx + 1)
                if (nextChunk != null && !isGeminiChunkCached(nextChunk.text, voice)) {
                    prefetchJob?.cancel()
                    prefetchJob = scope.launch {
                        runCatching { fetchGeminiAudio(nextChunk.text, voice) }
                    }
                }

                _state.value = _state.value.copy(
                    status = TtsPlayerStatus.PLAYING,
                    activeEngine = TtsEngineMode.GEMINI_ONLINE,
                    currentChunkIndex = idx,
                    activeRange = chunk.startOffset until chunk.endOffset,
                    isSynthesizing = false,
                    isCachedChunk = cached != null,
                    isOfflineActive = cached != null,
                    statusNoteFa = if (cached != null) {
                        "پخش از حافظهٔ آفلاین • ${voice.shortLabelFa}"
                    } else {
                        "پخش آنلاین جمنای • ذخیره شد برای پخش آفلاین"
                    }
                )

                val ok = playAudioBytes(audio, _state.value.speedRate)
                if (!ok) {
                    if (!userPausedOrStopped) {
                        userPausedOrStopped = true
                        _state.value = _state.value.copy(
                            status = TtsPlayerStatus.ERROR,
                            isSynthesizing = false,
                            statusNoteFa = "خطا در پخش فایل صوتی تولیدشده."
                        )
                    }
                    return@launch
                }
                idx++
            }

            if (!userPausedOrStopped && isActive) {
                userPausedOrStopped = true
                _state.value = _state.value.copy(
                    status = TtsPlayerStatus.READY,
                    currentChunkIndex = 0,
                    activeRange = null,
                    isSynthesizing = false,
                    statusNoteFa = "خوانش کامل پیام به پایان رسید."
                )
            }
        }
    }

    @OptIn(PublicPreviewAPI::class)
    private suspend fun fetchGeminiAudio(text: String, voice: GeminiVoiceOption): CachedAudio {
        readCachedAudio(text, voice)?.let { return it }
        val prompt = "با لحن فارسی فصیح، باوقار، آرام و شمرده دقیقاً این متن را بدون هیچ توضیح اضافه بخوان:\n$text"
        val model = Firebase.ai.generativeModel(
            modelName = GEMINI_TTS_MODEL,
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.AUDIO)
                speechConfig = SpeechConfig(GeminiSdkVoice(voice.voiceName), "fa-IR")
            }
        )
        val response = withTimeout(GEMINI_TTS_TIMEOUT_MS) {
            model.generateContent(prompt)
        }
        val audioPart = response.inlineDataParts.firstOrNull { it.inlineData.isNotEmpty() }
            ?: throw IllegalStateException("مدل صوتی پاسخی با فایل صوتی برنگرداند.")
        val result = CachedAudio(audioPart.inlineData, audioPart.mimeType)
        writeCachedAudio(text, voice, result)
        return result
    }

    private suspend fun playAudioBytes(audio: CachedAudio, speed: Float): Boolean {
        val bytes = audio.bytes
        if (bytes.isEmpty()) return false
        val lowMime = audio.mimeType.lowercase(Locale.US)
        val looksLikeContainer = isEncodedContainer(bytes, lowMime)
        return if (looksLikeContainer) {
            playEncodedMedia(bytes, audio.mimeType, speed)
        } else {
            val sampleRate = parsePcmSampleRate(audio.mimeType)
            playPcm16Mono(bytes, sampleRate, speed)
        }
    }

    private fun isEncodedContainer(bytes: ByteArray, lowMime: String): Boolean {
        if (lowMime.contains("wav") || lowMime.contains("mpeg") || lowMime.contains("mp3") ||
            lowMime.contains("mp4") || lowMime.contains("aac") || lowMime.contains("ogg") ||
            lowMime.contains("webm")
        ) {
            return true
        }
        if (bytes.size >= 4) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            val b2 = bytes[2].toInt() and 0xFF
            val b3 = bytes[3].toInt() and 0xFF
            if (b0 == 'R'.code && b1 == 'I'.code && b2 == 'F'.code && b3 == 'F'.code) return true
            if (b0 == 'O'.code && b1 == 'g'.code && b2 == 'g'.code && b3 == 'S'.code) return true
            if (b0 == 'I'.code && b1 == 'D'.code && b2 == '3'.code) return true
        }
        return false
    }

    private suspend fun playPcm16Mono(bytes: ByteArray, sampleRate: Int, speed: Float): Boolean {
        val evenLen = bytes.size - (bytes.size % 2)
        if (evenLen <= 0) return false
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)
        val track = try {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minBuf * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to create AudioTrack", e)
            return false
        }

        activeAudioTrack = track
        return try {
            val safeSpeed = speed.coerceIn(0.75f, 2.0f)
            runCatching { track.playbackParams = PlaybackParams().setSpeed(safeSpeed) }
            track.play()

            val chunkSize = 4096
            var offset = 0
            while (offset < evenLen && !userPausedOrStopped) {
                val count = minOf(chunkSize, evenLen - offset)
                val written = track.write(bytes, offset, count, AudioTrack.WRITE_BLOCKING)
                if (written < 0) break
                offset += written
            }

            if (!userPausedOrStopped) {
                val totalFrames = evenLen / 2L
                val maxWaitMs = ((totalFrames * 1000L) / sampleRate / safeSpeed).toLong().coerceAtLeast(400L) + 1200L
                val startedDrain = System.currentTimeMillis()
                while (!userPausedOrStopped &&
                    track.playbackHeadPosition.toLong() < totalFrames &&
                    System.currentTimeMillis() - startedDrain < maxWaitMs
                ) {
                    delay(45)
                }
            }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AudioTrack playback error", e)
            false
        } finally {
            if (activeAudioTrack === track) activeAudioTrack = null
            runCatching {
                track.pause()
                track.flush()
                track.release()
            }
        }
    }

    private suspend fun playEncodedMedia(bytes: ByteArray, mimeType: String, speed: Float): Boolean {
        val ext = when {
            mimeType.contains("wav", ignoreCase = true) -> ".wav"
            mimeType.contains("ogg", ignoreCase = true) -> ".ogg"
            mimeType.contains("mp4", ignoreCase = true) || mimeType.contains("aac", ignoreCase = true) -> ".m4a"
            else -> ".mp3"
        }
        val tmp = File(cacheDir, "tmp_play_${System.nanoTime()}$ext")
        return try {
            tmp.writeBytes(bytes)
            suspendCancellableCoroutine { cont ->
                val mp = MediaPlayer()
                activeMediaPlayer = mp
                mp.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                mp.setOnCompletionListener {
                    if (activeMediaPlayer === mp) activeMediaPlayer = null
                    runCatching { mp.release() }
                    if (cont.isActive) cont.resume(true)
                }
                mp.setOnErrorListener { _, _, _ ->
                    if (activeMediaPlayer === mp) activeMediaPlayer = null
                    runCatching { mp.release() }
                    if (cont.isActive) cont.resume(false)
                    true
                }
                cont.invokeOnCancellation {
                    if (activeMediaPlayer === mp) activeMediaPlayer = null
                    runCatching {
                        if (mp.isPlaying) mp.stop()
                        mp.release()
                    }
                }
                runCatching {
                    mp.setDataSource(tmp.absolutePath)
                    mp.prepare()
                    runCatching {
                        mp.playbackParams = PlaybackParams().setSpeed(speed.coerceIn(0.75f, 2.0f))
                    }
                    mp.start()
                }.onFailure { err ->
                    Log.e(TAG, "MediaPlayer start failed", err)
                    if (activeMediaPlayer === mp) activeMediaPlayer = null
                    runCatching { mp.release() }
                    if (cont.isActive) cont.resume(false)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } finally {
            runCatching { tmp.delete() }
        }
    }

    private fun geminiCacheKey(text: String, voice: GeminiVoiceOption): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$GEMINI_TTS_MODEL|${voice.voiceName}|$text".toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun isGeminiChunkCached(text: String?, voice: GeminiVoiceOption = _state.value.geminiVoice): Boolean {
        if (text.isNullOrBlank()) return false
        return File(cacheDir, "${geminiCacheKey(text, voice)}.bin").exists()
    }

    private fun isCurrentEngineChunkCached(text: String?): Boolean =
        isChunkCachedFor(_state.value.activeEngine, text)

    private fun isChunkCachedFor(mode: TtsEngineMode, text: String?): Boolean = when (mode) {
        TtsEngineMode.PIPER_OFFLINE -> piperEngine.isModelReadyOnDisk()
        TtsEngineMode.EDGE_ONLINE -> edgeEngine.isCached(text, _state.value.edgeVoice)
        TtsEngineMode.GEMINI_ONLINE -> isGeminiChunkCached(text, _state.value.geminiVoice)
    }

    private fun readCachedAudio(text: String, voice: GeminiVoiceOption): CachedAudio? {
        val key = geminiCacheKey(text, voice)
        val bin = File(cacheDir, "$key.bin")
        val mime = File(cacheDir, "$key.mime")
        if (!bin.exists()) return null
        return runCatching {
            val bytes = bin.readBytes()
            if (bytes.isEmpty()) return null
            val mimeType = if (mime.exists()) mime.readText().trim() else "audio/L16;codec=pcm;rate=24000"
            CachedAudio(bytes, mimeType)
        }.getOrNull()
    }

    private fun writeCachedAudio(text: String, voice: GeminiVoiceOption, audio: CachedAudio) {
        runCatching {
            if (!cacheDir.exists()) cacheDir.mkdirs()
            val key = geminiCacheKey(text, voice)
            File(cacheDir, "$key.bin").writeBytes(audio.bytes)
            File(cacheDir, "$key.mime").writeText(audio.mimeType)
            pruneCacheIfNeeded()
        }
    }

    private fun pruneCacheIfNeeded() {
        val files = cacheDir.listFiles()?.filter { it.name.endsWith(".bin") }.orEmpty()
        if (files.size <= MAX_CACHED_TTS_FILES) return
        files.sortedBy { it.lastModified() }
            .take(files.size - MAX_CACHED_TTS_FILES)
            .forEach { bin ->
                val mime = File(cacheDir, bin.name.removeSuffix(".bin") + ".mime")
                bin.delete()
                mime.delete()
            }
    }

    private fun cancelJobsAndAudio() {
        prefetchJob?.cancel()
        prefetchJob = null
        playbackJob?.cancel()
        playbackJob = null
        activeAudioTrack?.let { tr ->
            activeAudioTrack = null
            runCatching {
                tr.pause()
                tr.flush()
                tr.release()
            }
        }
        activeMediaPlayer?.let { mp ->
            activeMediaPlayer = null
            runCatching {
                if (mp.isPlaying) mp.stop()
                mp.release()
            }
        }
    }

    fun pause() {
        userPausedOrStopped = true
        cancelJobsAndAudio()
        val prev = _state.value
        _state.value = prev.copy(
            status = if (prev.status == TtsPlayerStatus.PLAYING) TtsPlayerStatus.PAUSED else TtsPlayerStatus.READY,
            isSynthesizing = false
        )
    }

    fun stop() {
        stopInternal(resetPosition = true)
    }

    private fun stopInternal(resetPosition: Boolean) {
        userPausedOrStopped = true
        cancelJobsAndAudio()
        val prev = _state.value
        val nextStatus = when (prev.status) {
            TtsPlayerStatus.PLAYING, TtsPlayerStatus.PAUSED -> TtsPlayerStatus.READY
            else -> prev.status
        }
        _state.value = prev.copy(
            status = nextStatus,
            isSynthesizing = false,
            currentChunkIndex = if (resetPosition) 0 else prev.currentChunkIndex,
            activeRange = if (resetPosition) null else prev.activeRange
        )
    }

    fun seekToChunk(index: Int) {
        if (chunks.isEmpty()) return
        val safe = index.coerceIn(0, chunks.lastIndex)
        val chunk = chunks[safe]
        val wasPlaying = _state.value.isPlaying || _state.value.isSynthesizing
        val cached = isCurrentEngineChunkCached(chunk.text)
        _state.value = _state.value.copy(
            currentChunkIndex = safe,
            activeRange = chunk.startOffset until chunk.endOffset,
            isCachedChunk = cached,
            isOfflineActive = if (_state.value.activeEngine != TtsEngineMode.PIPER_OFFLINE) cached else _state.value.isOfflineActive
        )
        if (wasPlaying) {
            when (_state.value.activeEngine) {
                TtsEngineMode.PIPER_OFFLINE -> startSpeakingPiperFrom(safe)
                TtsEngineMode.EDGE_ONLINE -> startSpeakingEdgeFrom(safe)
                TtsEngineMode.GEMINI_ONLINE -> startSpeakingGeminiFrom(safe)
            }
        }
    }

    fun nextChunk() {
        if (chunks.isEmpty()) return
        seekToChunk((_state.value.currentChunkIndex + 1).coerceAtMost(chunks.lastIndex))
    }

    fun previousChunk() {
        if (chunks.isEmpty()) return
        seekToChunk((_state.value.currentChunkIndex - 1).coerceAtLeast(0))
    }

    fun setSpeedRate(rate: Float) {
        val safe = rate.coerceIn(0.75f, 2.0f)
        _state.value = _state.value.copy(speedRate = safe)
        when (_state.value.activeEngine) {
            TtsEngineMode.EDGE_ONLINE, TtsEngineMode.GEMINI_ONLINE -> {
                runCatching { activeAudioTrack?.playbackParams = PlaybackParams().setSpeed(safe) }
                runCatching { activeMediaPlayer?.playbackParams = PlaybackParams().setSpeed(safe) }
            }
            TtsEngineMode.PIPER_OFFLINE -> {
                if (_state.value.isPlaying) {
                    startSpeakingPiperFrom(_state.value.currentChunkIndex)
                }
            }
        }
    }

    fun setTonePreset(preset: TtsTonePreset) {
        _state.value = _state.value.copy(tonePreset = preset)
    }

    fun release() {
        userPausedOrStopped = true
        pendingPiperAutoPlay = false
        cancelJobsAndAudio()
        piperCache.clear()
        piperEngine.release()
        scope.cancel()
    }
}
