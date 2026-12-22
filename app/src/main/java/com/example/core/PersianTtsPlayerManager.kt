package com.example.core

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice as AndroidTtsVoice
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
    AUTO("AUTO", "خودکار (رایگان)"),
    PIPER_OFFLINE("PIPER_OFFLINE", "آفلاین رایگان"),
    GEMINI_ONLINE("GEMINI_ONLINE", "گویندهٔ آنلاین"),
    DEVICE_TTS("DEVICE_TTS", "صدای دستگاه");

    companion object {
        fun fromKey(key: String?): TtsEngineMode =
            entries.firstOrNull { it.key == key } ?: AUTO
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

data class TtsVoiceInfo(
    val name: String,
    val displayLabelFa: String,
    val isOffline: Boolean,
    val isMaleHint: Boolean,
    val localeTag: String
)

data class TtsUiState(
    val status: TtsPlayerStatus = TtsPlayerStatus.IDLE,
    val engineMode: TtsEngineMode = TtsEngineMode.AUTO,
    val activeEngine: TtsEngineMode = TtsEngineMode.PIPER_OFFLINE,
    val geminiVoice: GeminiVoiceOption = GeminiVoiceOption.CHARON,
    val currentChunkIndex: Int = 0,
    val totalChunks: Int = 0,
    val activeRange: IntRange? = null,
    val speedRate: Float = 1.0f,
    val tonePreset: TtsTonePreset = TtsTonePreset.MALE_DEEP,
    val availableVoices: List<TtsVoiceInfo> = emptyList(),
    val selectedVoiceName: String? = null,
    val isOfflineActive: Boolean = true,
    val isSynthesizing: Boolean = false,
    val isCachedChunk: Boolean = false,
    val deviceHasPersianVoice: Boolean = false,
    val offlinePackState: OfflineVoicePackState = OfflineVoicePackState(),
    val statusNoteFa: String? = null
) {
    val isPlaying: Boolean get() = status == TtsPlayerStatus.PLAYING
    val isBusy: Boolean get() = status == TtsPlayerStatus.INITIALIZING || isSynthesizing
    val activeVoiceLabelFa: String
        get() = when (activeEngine) {
            TtsEngineMode.PIPER_OFFLINE -> "صدای امیر • رایگان و آفلاین"
            TtsEngineMode.GEMINI_ONLINE -> geminiVoice.shortLabelFa
            else -> availableVoices.firstOrNull { it.name == selectedVoiceName }?.displayLabelFa
                ?: tonePreset.labelFa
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

/**
 * Parses PCM sample rate from Gemini TTS mimeType (e.g. "audio/L16;codec=pcm;rate=24000").
 */
internal fun parsePcmSampleRate(mimeType: String): Int {
    val parsed = SAMPLE_RATE_REGEX.find(mimeType)?.groupValues?.getOrNull(1)?.toIntOrNull()
    return if (parsed != null && parsed in 8000..96000) parsed else 24_000
}

/**
 * Formats any online TTS / Gemini / App Check error into clean, user-friendly Persian.
 * Never surfaces raw HTML responses to the UI.
 */
internal fun formatTtsError(error: Throwable): String {
    val raw = error.message.orEmpty()
    val low = raw.lowercase(Locale.US)
    return when {
        error is TimeoutCancellationException || "timeout" in low || "timed out" in low ->
            "دریافت صدای آنلاین بیش از حد طول کشید. اینترنت و فیلترشکن سرویس‌های گوگل را بررسی کرده و دوباره تلاش کنید."
        "app check" in low || "appcheck" in low ->
            "خطای اعتبارسنجی App Check برای صدای آنلاین. روی نسخهٔ انتشاریافته (Release) امتحان کنید یا موتور صدای دستگاه را برگزینید."
        "<!doctype html" in low || "<html" in low || "403" in low || "forbidden" in low ||
            "verifyassertion" in low || "permission" in low || "unavailable" in low ->
            "برای استفاده از گویندهٔ طبیعی آنلاین گوگل، اینترنت و فیلترشکن مناسب سرویس‌های گوگل را فعال کرده و دوباره تلاش کنید."
        "quota" in low || "429" in low || "resource_exhausted" in low ->
            "سقف موقت درخواست‌های صدای آنلاین پر شده است. چند لحظه بعد دوباره تلاش کنید."
        "unknownhost" in low || "network" in low || "unable to resolve host" in low || "connect" in low ->
            "اتصال اینترنت در دسترس نیست. برای نخستین پخش هر جمله باید آنلاین باشید؛ جملات پخش‌شده برای دفعات بعد آفلاین ذخیره می‌شوند."
        else ->
            "خطا در دریافت صدای آنلاین. اتصال اینترنت و فیلترشکن خود را بررسی کرده و دوباره تلاش کنید."
    }
}

private data class CachedAudio(val bytes: ByteArray, val mimeType: String)

/**
 * Hybrid Persian Audio Reader:
 * 1. Automatically scans ALL installed Android TTS engines on the device (accepting both offline & online Persian voices).
 * 2. Seamlessly falls back to natural online Gemini Persian TTS (`gemini-3.1-flash-tts-preview` via `Firebase.ai`)
 *    with local disk caching so played sentences replay instantaneously and offline!
 */
class PersianTtsPlayerManager(private val appContext: Context) {
    private val _state = MutableStateFlow(TtsUiState())
    val state: StateFlow<TtsUiState> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cacheDir = File(appContext.cacheDir, "tts_cache").apply { mkdirs() }
    private val piperEngine = PiperOfflineTtsEngine(appContext)

    private var tts: TextToSpeech? = null
    private var deviceProbed = false
    private var probingDevice = false
    private var candidateEnginePackages: List<String?> = emptyList()
    private var candidateIndex = 0
    private var rawVoicesMap: Map<String, AndroidTtsVoice> = emptyMap()

    private var chunks: List<TtsChunk> = emptyList()
    private var currentTextKey: String = ""
    private var pendingAutoPlay = false
    private var pendingPiperAutoPlay = false
    private var userPausedOrStopped = true

    private var geminiPlaybackJob: Job? = null
    private var prefetchJob: Job? = null
    private var piperPlaybackJob: Job? = null
    private var piperPrefetchJob: Job? = null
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
            _state.value = _state.value.copy(
                currentChunkIndex = 0,
                totalChunks = chunks.size,
                activeRange = null,
                speedRate = initialSpeed.coerceIn(0.75f, 2.0f),
                tonePreset = initialTone,
                isCachedChunk = isChunkCached(chunks.firstOrNull()?.text)
            )
        } else if (chunks.isEmpty() && fullText.isNotBlank()) {
            chunks = splitTextIntoTtsChunks(fullText)
            _state.value = _state.value.copy(totalChunks = chunks.size)
        }
    }

    fun ensureInitialized() {
        piperEngine.autoEnsureDownloadedIfOnline()
        if (!deviceProbed && !probingDevice) {
            startDeviceEngineProbe()
        }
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
                        statusNoteFa = "در حال دریافت یک‌بارهٔ بستهٔ صوتی رایگان فارسی… پس از نصب، پخش خودکار آغاز می‌شود."
                    )
                    triggerOfflinePackDownload(autoPlayAfter = true)
                }
                return
            }
            TtsEngineMode.GEMINI_ONLINE -> {
                startSpeakingGeminiFrom(current.currentChunkIndex)
                return
            }
            TtsEngineMode.AUTO -> {
                if (piperEngine.isModelReadyOnDisk()) {
                    startSpeakingPiperFrom(current.currentChunkIndex)
                    return
                }
                piperEngine.autoEnsureDownloadedIfOnline()
                if (!deviceProbed) {
                    pendingAutoPlay = true
                    startDeviceEngineProbe()
                    return
                }
                if (current.deviceHasPersianVoice && tts != null) {
                    startSpeakingDeviceFrom(current.currentChunkIndex)
                } else if (piperEngine.packState.value.status == OfflinePackStatus.DOWNLOADING ||
                    piperEngine.packState.value.status == OfflinePackStatus.EXTRACTING
                ) {
                    pendingPiperAutoPlay = true
                    _state.value = current.copy(
                        activeEngine = TtsEngineMode.PIPER_OFFLINE,
                        status = TtsPlayerStatus.READY,
                        statusNoteFa = "در حال دریافت بستهٔ صوتی رایگان فارسی… پس از پایان نصب، پخش خودکار شروع می‌شود."
                    )
                } else {
                    startSpeakingPiperOrFallback(current.currentChunkIndex)
                }
                return
            }
            TtsEngineMode.DEVICE_TTS -> {
                if (!deviceProbed) {
                    pendingAutoPlay = true
                    startDeviceEngineProbe()
                    return
                }
                if (current.deviceHasPersianVoice && tts != null) {
                    startSpeakingDeviceFrom(current.currentChunkIndex)
                } else {
                    _state.value = current.copy(
                        status = TtsPlayerStatus.ERROR,
                        statusNoteFa = "صدای فارسی روی موتور این دستگاه یافت نشد. می‌توانید از «آفلاین رایگان» استفاده کنید."
                    )
                }
            }
        }
    }

    private fun startSpeakingPiperOrFallback(index: Int) {
        if (piperEngine.isModelReadyOnDisk()) {
            startSpeakingPiperFrom(index)
        } else {
            pendingPiperAutoPlay = true
            _state.value = _state.value.copy(
                activeEngine = TtsEngineMode.PIPER_OFFLINE,
                status = TtsPlayerStatus.READY,
                statusNoteFa = "برای استفادهٔ رایگان و نامحدود آفلاین، بستهٔ صوتی فارسی در حال دریافت است…"
            )
            triggerOfflinePackDownload(autoPlayAfter = true)
        }
    }

    fun setEngineMode(mode: TtsEngineMode) {
        val wasPlaying = _state.value.isPlaying || _state.value.isSynthesizing
        val curIdx = _state.value.currentChunkIndex
        stopInternal(resetPosition = false)

        val resolvedActive = when (mode) {
            TtsEngineMode.PIPER_OFFLINE -> TtsEngineMode.PIPER_OFFLINE
            TtsEngineMode.GEMINI_ONLINE -> TtsEngineMode.GEMINI_ONLINE
            TtsEngineMode.DEVICE_TTS -> TtsEngineMode.DEVICE_TTS
            TtsEngineMode.AUTO -> when {
                piperEngine.isModelReadyOnDisk() -> TtsEngineMode.PIPER_OFFLINE
                _state.value.deviceHasPersianVoice -> TtsEngineMode.DEVICE_TTS
                else -> TtsEngineMode.PIPER_OFFLINE
            }
        }

        val note = when (resolvedActive) {
            TtsEngineMode.PIPER_OFFLINE ->
                if (piperEngine.isModelReadyOnDisk()) {
                    "صدای رایگان، نامحدود و کاملاً آفلاین فارسی آماده است."
                } else {
                    "بستهٔ صوتی رایگان فارسی (یک‌باره، حدود ۶۴ مگابایت) آمادهٔ دریافت است."
                }
            TtsEngineMode.GEMINI_ONLINE ->
                "گویندهٔ طبیعی فارسی آنلاین آماده است (دارای سقف استفادهٔ روزانه؛ نیازمند اینترنت و فیلترشکن)."
            TtsEngineMode.DEVICE_TTS ->
                if (_state.value.deviceHasPersianVoice) {
                    "موتور صدای فارسی دستگاه آماده است."
                } else {
                    "روی این دستگاه صدای فارسی یافت نشد؛ «آفلاین رایگان» را انتخاب کنید."
                }
            TtsEngineMode.AUTO -> null
        }

        _state.value = _state.value.copy(
            engineMode = mode,
            activeEngine = resolvedActive,
            status = TtsPlayerStatus.READY,
            isOfflineActive = when (resolvedActive) {
                TtsEngineMode.PIPER_OFFLINE -> piperEngine.isModelReadyOnDisk()
                TtsEngineMode.GEMINI_ONLINE -> isChunkCached(chunks.getOrNull(curIdx)?.text)
                else -> _state.value.availableVoices.firstOrNull { it.name == _state.value.selectedVoiceName }?.isOffline == true
            },
            isCachedChunk = isChunkCached(chunks.getOrNull(curIdx)?.text),
            statusNoteFa = note
        )

        if (wasPlaying) {
            playOrPause()
        }
    }

    fun setGeminiVoice(voice: GeminiVoiceOption) {
        val wasPlaying = _state.value.isPlaying || _state.value.isSynthesizing
        val curIdx = _state.value.currentChunkIndex
        _state.value = _state.value.copy(
            geminiVoice = voice,
            isCachedChunk = isChunkCached(chunks.getOrNull(curIdx)?.text, voice)
        )
        if (wasPlaying && _state.value.activeEngine == TtsEngineMode.GEMINI_ONLINE) {
            startSpeakingGeminiFrom(curIdx)
        }
    }

    private fun startDeviceEngineProbe() {
        if (probingDevice || deviceProbed) return
        probingDevice = true
        _state.value = _state.value.copy(status = TtsPlayerStatus.INITIALIZING, statusNoteFa = null)

        // Probe default engine first, then known Google TTS, then any other installed TTS engine
        candidateEnginePackages = listOf(null)
        candidateIndex = 0
        probeNextEngine(discoveredExtraEngines = false)
    }

    private fun probeNextEngine(discoveredExtraEngines: Boolean) {
        if (candidateIndex >= candidateEnginePackages.size) {
            finishProbeWithoutDevicePersian()
            return
        }
        val enginePkg = candidateEnginePackages[candidateIndex]
        candidateIndex++

        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null

        try {
            val created = if (enginePkg == null) {
                TextToSpeech(appContext) { status ->
                    onProbeEngineInit(status, enginePkg, discoveredExtraEngines)
                }
            } else {
                TextToSpeech(appContext, { status ->
                    onProbeEngineInit(status, enginePkg, discoveredExtraEngines)
                }, enginePkg)
            }
            tts = created
        } catch (e: Exception) {
            Log.w(TAG, "Failed probing TTS engine=$enginePkg", e)
            probeNextEngine(discoveredExtraEngines)
        }
    }

    private fun onProbeEngineInit(status: Int, enginePkg: String?, discoveredExtraEngines: Boolean) {
        val engine = tts
        if (status != TextToSpeech.SUCCESS || engine == null) {
            if (!discoveredExtraEngines) {
                probeNextEngine(discoveredExtraEngines = true)
            } else {
                probeNextEngine(discoveredExtraEngines = true)
            }
            return
        }

        // Populate extra installed engines once from the first healthy TTS handle
        if (!discoveredExtraEngines) {
            val defaultPkg = runCatching { engine.defaultEngine }.getOrNull()
            val allEngines = runCatching { engine.engines.mapNotNull { it.name } }.getOrDefault(emptyList())
            val extras = allEngines
                .filter { it.isNotBlank() && it != defaultPkg }
                .sortedByDescending { pkg -> if (pkg == "com.google.android.tts") 1 else 0 }
            if (extras.isNotEmpty()) {
                candidateEnginePackages = candidateEnginePackages + extras
            }
        }

        val found = inspectEngineForPersian(engine)
        if (found) {
            probingDevice = false
            deviceProbed = true
            val shouldStartNow = pendingAutoPlay
            pendingAutoPlay = false
            if (shouldStartNow && _state.value.engineMode != TtsEngineMode.GEMINI_ONLINE) {
                startSpeakingDeviceFrom(_state.value.currentChunkIndex)
            }
        } else {
            Log.i(TAG, "No Persian voice on engine=${enginePkg ?: "default"}; checking next engine")
            probeNextEngine(discoveredExtraEngines = true)
        }
    }

    private fun inspectEngineForPersian(engine: TextToSpeech): Boolean {
        val faLocales = listOf(Locale("fa", "IR"), Locale("fa", "AF"), Locale("fa"))
        var langOk = false
        for (loc in faLocales) {
            val r = runCatching { engine.setLanguage(loc) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
            if (r == TextToSpeech.LANG_AVAILABLE || r == TextToSpeech.LANG_COUNTRY_AVAILABLE || r == TextToSpeech.LANG_COUNTRY_VAR_AVAILABLE) {
                langOk = true
                break
            }
        }

        val persianVoices = runCatching {
            engine.voices.orEmpty().filter { v ->
                val lang = v.locale?.language?.lowercase(Locale.US).orEmpty()
                lang == "fa" || lang == "fas" || lang == "per"
            }
        }.getOrDefault(emptyList())

        if (!langOk && persianVoices.isEmpty()) {
            return false
        }

        attachDeviceUtteranceListener(engine)

        val sortedVoices = persianVoices.sortedByDescending { v ->
            scorePersianVoicePreference(v.name, !v.isNetworkConnectionRequired)
        }
        rawVoicesMap = sortedVoices.associateBy { it.name }

        val voiceInfos = sortedVoices.mapIndexed { idx, v ->
            val offline = !v.isNetworkConnectionRequired
            val low = v.name.lowercase(Locale.US)
            val isMale = MALE_VOICE_HINTS.any { low.contains(it) } && FEMALE_VOICE_HINTS.none { low.contains(it) }
            val tag = buildString {
                append("گویندهٔ ")
                append(PersianDigits.toPersian(idx + 1))
                if (isMale) append(" (مردانه)")
                append(" • ")
                append(if (offline) "آفلاین" else "آنلاین دستگاه")
            }
            TtsVoiceInfo(
                name = v.name,
                displayLabelFa = tag,
                isOffline = offline,
                isMaleHint = isMale,
                localeTag = v.locale?.toLanguageTag().orEmpty()
            )
        }

        val chosen = sortedVoices.firstOrNull { it.name == _state.value.selectedVoiceName }
            ?: sortedVoices.firstOrNull()
        if (chosen != null) {
            runCatching { engine.voice = chosen }
        }
        val isOffline = chosen?.let { !it.isNetworkConnectionRequired } ?: true
        val activeEngine = if (_state.value.engineMode == TtsEngineMode.GEMINI_ONLINE) {
            TtsEngineMode.GEMINI_ONLINE
        } else {
            TtsEngineMode.DEVICE_TTS
        }

        _state.value = _state.value.copy(
            status = TtsPlayerStatus.READY,
            activeEngine = activeEngine,
            deviceHasPersianVoice = true,
            availableVoices = voiceInfos,
            selectedVoiceName = chosen?.name,
            isOfflineActive = if (activeEngine == TtsEngineMode.GEMINI_ONLINE) {
                isChunkCached(chunks.getOrNull(_state.value.currentChunkIndex)?.text)
            } else {
                isOffline
            },
            statusNoteFa = if (activeEngine == TtsEngineMode.GEMINI_ONLINE) {
                "گویندهٔ آنلاین فعال است (همچنین صدای فارسی دستگاه نیز یافت شد)."
            } else if (isOffline) {
                "صدای آفلاین فارسی دستگاه آماده است."
            } else {
                "صدای آنلاین فارسی دستگاه آماده است (نیازمند اینترنت)."
            }
        )
        return true
    }

    private fun finishProbeWithoutDevicePersian() {
        probingDevice = false
        deviceProbed = true
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null

        val shouldAutoPlay = pendingAutoPlay
        pendingAutoPlay = false

        val curIdx = _state.value.currentChunkIndex
        val piperReady = piperEngine.isModelReadyOnDisk()
        val usePiper = _state.value.engineMode == TtsEngineMode.PIPER_OFFLINE || _state.value.engineMode == TtsEngineMode.AUTO
        val useGemini = _state.value.engineMode == TtsEngineMode.GEMINI_ONLINE

        _state.value = _state.value.copy(
            status = if (usePiper || useGemini) TtsPlayerStatus.READY else TtsPlayerStatus.ERROR,
            activeEngine = when {
                useGemini -> TtsEngineMode.GEMINI_ONLINE
                usePiper -> TtsEngineMode.PIPER_OFFLINE
                else -> TtsEngineMode.DEVICE_TTS
            },
            deviceHasPersianVoice = false,
            availableVoices = emptyList(),
            selectedVoiceName = null,
            isOfflineActive = usePiper && piperReady,
            statusNoteFa = when {
                usePiper && piperReady -> "صدای رایگان و کاملاً آفلاین فارسی آماده است."
                usePiper -> "بستهٔ صوتی رایگان و نامحدود فارسی با اولین اتصال اینترنت دریافت می‌شود."
                useGemini -> "گویندهٔ آنلاین انتخاب شده است."
                else -> "روی این دستگاه صدای فارسی نصب نیست. موتور «آفلاین رایگان» را انتخاب کنید."
            }
        )

        if (shouldAutoPlay && chunks.isNotEmpty()) {
            when {
                useGemini -> startSpeakingGeminiFrom(curIdx)
                usePiper -> startSpeakingPiperOrFallback(curIdx)
            }
        }
    }

    private fun attachDeviceUtteranceListener(engine: TextToSpeech) {
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                val idx = utteranceId?.removePrefix("chunk_")?.toIntOrNull() ?: return
                val chunk = chunks.getOrNull(idx)
                _state.value = _state.value.copy(
                    status = TtsPlayerStatus.PLAYING,
                    activeEngine = TtsEngineMode.DEVICE_TTS,
                    currentChunkIndex = idx,
                    activeRange = chunk?.let { it.startOffset until it.endOffset },
                    isSynthesizing = false
                )
            }

            override fun onDone(utteranceId: String?) {
                if (userPausedOrStopped) return
                val idx = utteranceId?.removePrefix("chunk_")?.toIntOrNull() ?: return
                val nextIdx = idx + 1
                if (nextIdx < chunks.size) {
                    speakDeviceChunk(nextIdx)
                } else {
                    userPausedOrStopped = true
                    _state.value = _state.value.copy(
                        status = TtsPlayerStatus.READY,
                        currentChunkIndex = 0,
                        activeRange = null
                    )
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                handleDeviceSpeakError()
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                handleDeviceSpeakError()
            }
        })
    }

    private fun handleDeviceSpeakError() {
        userPausedOrStopped = true
        _state.value = _state.value.copy(
            status = TtsPlayerStatus.ERROR,
            activeRange = null,
            isSynthesizing = false,
            statusNoteFa = "موتور صدای دستگاه نتوانست این جمله را بخواند. می‌توانید از «گویندهٔ آنلاین» استفاده کنید."
        )
    }

    private fun startSpeakingDeviceFrom(index: Int) {
        if (chunks.isEmpty()) return
        cancelGeminiJobsAndAudio()
        val safeIdx = index.coerceIn(0, chunks.lastIndex)
        userPausedOrStopped = false
        speakDeviceChunk(safeIdx)
    }

    private fun speakDeviceChunk(index: Int) {
        val engine = tts ?: return
        val chunk = chunks.getOrNull(index) ?: return
        val current = _state.value
        val activeVoiceInfo = current.availableVoices.firstOrNull { it.name == current.selectedVoiceName }
        val effectivePitch = if (current.tonePreset == TtsTonePreset.MALE_DEEP && activeVoiceInfo?.isMaleHint == true) {
            0.94f
        } else {
            current.tonePreset.pitchValue
        }

        engine.setSpeechRate(current.speedRate.coerceIn(0.75f, 2.0f))
        engine.setPitch(effectivePitch.coerceIn(0.65f, 1.35f))

        _state.value = current.copy(
            status = TtsPlayerStatus.PLAYING,
            activeEngine = TtsEngineMode.DEVICE_TTS,
            currentChunkIndex = index,
            activeRange = chunk.startOffset until chunk.endOffset,
            isOfflineActive = activeVoiceInfo?.isOffline ?: true,
            isSynthesizing = false
        )
        engine.speak(chunk.text, TextToSpeech.QUEUE_FLUSH, Bundle(), "chunk_$index")
    }

    private fun startSpeakingPiperFrom(index: Int) {
        if (chunks.isEmpty()) return
        tts?.stop()
        cancelGeminiJobsAndAudio()

        val safeStart = index.coerceIn(0, chunks.lastIndex)
        userPausedOrStopped = false

        piperPlaybackJob = scope.launch {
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
                        "در حال تولید صدا روی دستگاه (آفلاین و رایگان)…"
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

                // Pre-synthesize next sentence smoothly while playing current sentence
                val nextChunk = chunks.getOrNull(idx + 1)
                if (nextChunk != null) {
                    val nextKey = "${nextChunk.text}|${"%.2f".format(speed)}"
                    if (!piperCache.containsKey(nextKey)) {
                        piperPrefetchJob?.cancel()
                        piperPrefetchJob = scope.launch {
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
                    statusNoteFa = "پخش رایگان و نامحدود آفلاین • صدای امیر"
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

    private fun startSpeakingGeminiFrom(index: Int) {
        if (chunks.isEmpty()) return
        tts?.stop()
        cancelGeminiJobsAndAudio()

        val safeStart = index.coerceIn(0, chunks.lastIndex)
        userPausedOrStopped = false

        geminiPlaybackJob = scope.launch {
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
                        "در حال تولید صدای طبیعی فارسی…"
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
                            statusNoteFa = formatTtsError(e)
                        )
                    }
                    return@launch
                }

                if (userPausedOrStopped || !isActive) return@launch

                // Pre-warm the next sentence silently while this sentence plays
                val nextChunk = chunks.getOrNull(idx + 1)
                if (nextChunk != null && !isChunkCached(nextChunk.text, voice)) {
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
                        "پخش آنلاین • ذخیره شد برای پخش آفلاین"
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
            // RIFF (WAV), OggS, ID3 (MP3)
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
            runCatching {
                track.playbackParams = PlaybackParams().setSpeed(safeSpeed)
            }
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

    private fun cacheKey(text: String, voice: GeminiVoiceOption): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$GEMINI_TTS_MODEL|${voice.voiceName}|$text".toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun isChunkCached(text: String?, voice: GeminiVoiceOption = _state.value.geminiVoice): Boolean {
        if (text.isNullOrBlank()) return false
        val key = cacheKey(text, voice)
        return File(cacheDir, "$key.bin").exists()
    }

    private fun readCachedAudio(text: String, voice: GeminiVoiceOption): CachedAudio? {
        val key = cacheKey(text, voice)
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
            val key = cacheKey(text, voice)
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

    private fun cancelGeminiJobsAndAudio() {
        prefetchJob?.cancel()
        prefetchJob = null
        geminiPlaybackJob?.cancel()
        geminiPlaybackJob = null
        piperPrefetchJob?.cancel()
        piperPrefetchJob = null
        piperPlaybackJob?.cancel()
        piperPlaybackJob = null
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
        tts?.stop()
        cancelGeminiJobsAndAudio()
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
        pendingAutoPlay = false
        tts?.stop()
        cancelGeminiJobsAndAudio()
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
        val cached = isChunkCached(chunk.text)
        _state.value = _state.value.copy(
            currentChunkIndex = safe,
            activeRange = chunk.startOffset until chunk.endOffset,
            isCachedChunk = cached,
            isOfflineActive = if (_state.value.activeEngine == TtsEngineMode.GEMINI_ONLINE) cached else _state.value.isOfflineActive
        )
        if (wasPlaying) {
            when (_state.value.activeEngine) {
                TtsEngineMode.PIPER_OFFLINE -> startSpeakingPiperFrom(safe)
                TtsEngineMode.GEMINI_ONLINE -> startSpeakingGeminiFrom(safe)
                else -> startSpeakingDeviceFrom(safe)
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
            TtsEngineMode.GEMINI_ONLINE -> {
                runCatching { activeAudioTrack?.playbackParams = PlaybackParams().setSpeed(safe) }
                runCatching { activeMediaPlayer?.playbackParams = PlaybackParams().setSpeed(safe) }
            }
            TtsEngineMode.PIPER_OFFLINE -> {
                if (_state.value.isPlaying) {
                    startSpeakingPiperFrom(_state.value.currentChunkIndex)
                }
            }
            else -> if (_state.value.isPlaying) {
                startSpeakingDeviceFrom(_state.value.currentChunkIndex)
            }
        }
    }

    fun setTonePreset(preset: TtsTonePreset) {
        _state.value = _state.value.copy(tonePreset = preset)
        if (_state.value.isPlaying && _state.value.activeEngine == TtsEngineMode.DEVICE_TTS) {
            startSpeakingDeviceFrom(_state.value.currentChunkIndex)
        }
    }

    fun selectVoice(voiceName: String) {
        val v = rawVoicesMap[voiceName] ?: return
        runCatching { tts?.voice = v }
        val isOffline = !v.isNetworkConnectionRequired
        _state.value = _state.value.copy(
            selectedVoiceName = voiceName,
            activeEngine = TtsEngineMode.DEVICE_TTS,
            isOfflineActive = isOffline
        )
        if (_state.value.isPlaying) {
            startSpeakingDeviceFrom(_state.value.currentChunkIndex)
        }
    }

    fun release() {
        userPausedOrStopped = true
        pendingAutoPlay = false
        pendingPiperAutoPlay = false
        probingDevice = false
        deviceProbed = false
        cancelGeminiJobsAndAudio()
        piperCache.clear()
        piperEngine.release()
        scope.cancel()
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
        rawVoicesMap = emptyMap()
    }

    companion object {
        fun launchInstallPersianVoice(context: Context) {
            val settingsIntent = Intent("com.android.settings.TTS_SETTINGS").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(settingsIntent) }
        }
    }
}
