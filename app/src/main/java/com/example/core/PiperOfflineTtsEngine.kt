package com.example.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

private const val TAG = "PiperOfflineTts"
private const val MODEL_DIR_NAME = "piper_fa_ir"
private const val READY_MARKER = ".ready_v1"

enum class OfflinePackStatus {
    NOT_DOWNLOADED,
    DOWNLOADING,
    EXTRACTING,
    READY,
    ERROR
}

data class OfflineVoicePackState(
    val status: OfflinePackStatus = OfflinePackStatus.NOT_DOWNLOADED,
    val progressPercent: Int = 0,
    val downloadedMb: Float = 0f,
    val totalMb: Float = 64f,
    val voiceLabelFa: String = "امیر (فارسی طبیعی • رایگان و آفلاین)",
    val statusMessageFa: String? = null
)

data class SynthesizedPcmAudio(
    val pcm16Bytes: ByteArray,
    val sampleRate: Int
)

private data class PiperModelSource(
    val id: String,
    val labelFa: String,
    val url: String
)

private val PIPER_PERSIAN_SOURCES = listOf(
    PiperModelSource(
        id = "amir",
        labelFa = "امیر (فارسی طبیعی • رایگان و آفلاین)",
        url = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-fa_IR-amir-medium.tar.bz2"
    ),
    PiperModelSource(
        id = "gyro",
        labelFa = "جیرو (فارسی • رایگان و آفلاین)",
        url = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-fa_IR-gyro-medium.tar.bz2"
    ),
    PiperModelSource(
        id = "ganji",
        labelFa = "گنجی (فارسی • رایگان و آفلاین)",
        url = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-fa_IR-ganji-medium.tar.bz2"
    )
)

/** Validates archive entry paths strictly to prevent Zip-Slip / path traversal. */
internal fun isSafeArchiveEntryPath(destDir: File, entryName: String): Boolean {
    if (entryName.isBlank() || entryName.contains('\u0000')) return false
    val destCanonical = destDir.canonicalPath.let { if (it.endsWith(File.separator)) it else "$it${File.separator}" }
    val targetCanonical = File(destDir, entryName).canonicalPath
    return targetCanonical.startsWith(destCanonical) || targetCanonical == destDir.canonicalPath
}

/** Converts normalized [-1f, 1f] float samples into little-endian signed 16-bit mono PCM bytes. */
internal fun floatSamplesToPcm16(samples: FloatArray): ByteArray {
    val out = ByteArray(samples.size * 2)
    var outIdx = 0
    for (sample in samples) {
        val clamped = sample.coerceIn(-1f, 1f)
        val pcmVal = (clamped * 32767f).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
        out[outIdx++] = (pcmVal and 0xFF).toByte()
        out[outIdx++] = ((pcmVal shr 8) and 0xFF).toByte()
    }
    return out
}

/** Light normalization so Piper/espeak-ng reads Persian smoothly without weird letter-spelling. */
internal fun normalizeTextForPersianSpeech(raw: String): String {
    return raw
        .replace('ي', 'ی')
        .replace('ى', 'ی')
        .replace('ك', 'ک')
        .replace('\u200f', ' ')
        .replace('\u200e', ' ')
        .replace(Regex("[«»\"“”„]+"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
}

/**
 * Free, unlimited, 100% offline Persian neural TTS engine backed by Sherpa-ONNX + Piper `fa_IR`.
 * Downloads the compact open-source voice pack once to app-internal storage (`filesDir/piper_fa_ir/`)
 * on the first online connection with zero extra permissions and zero API quotas.
 */
class PiperOfflineTtsEngine(private val appContext: Context) {
    private val baseDir = File(appContext.filesDir, MODEL_DIR_NAME)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val initMutex = Mutex()
    private val downloadMutex = Mutex()

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private var offlineTts: OfflineTts? = null
    private var downloadJob: Job? = null

    private val _packState = MutableStateFlow(
        if (isModelReadyOnDisk()) {
            OfflineVoicePackState(
                status = OfflinePackStatus.READY,
                progressPercent = 100,
                statusMessageFa = "بستهٔ صوتی رایگان و آفلاین فارسی آماده است."
            )
        } else {
            OfflineVoicePackState(
                status = OfflinePackStatus.NOT_DOWNLOADED,
                progressPercent = 0,
                statusMessageFa = "با اولین اتصال اینترنت، بستهٔ صوتی رایگان فارسی (حدود ۶۴ مگابایت) خودکار دریافت می‌شود."
            )
        }
    )
    val packState: StateFlow<OfflineVoicePackState> = _packState.asStateFlow()

    private data class ModelPaths(
        val onnxFile: File,
        val tokensFile: File,
        val espeakDir: File,
        val sourceId: String
    )

    private fun resolveModelPaths(): ModelPaths? {
        if (!baseDir.exists()) return null
        val marker = File(baseDir, READY_MARKER)
        if (!marker.exists()) return null
        val onnx = baseDir.walkTopDown().firstOrNull { it.isFile && it.name.endsWith(".onnx") && it.length() > 1_000_000L }
            ?: return null
        val tokens = File(onnx.parentFile, "tokens.txt").takeIf { it.isFile }
            ?: baseDir.walkTopDown().firstOrNull { it.isFile && it.name == "tokens.txt" }
            ?: return null
        val espeakDir = File(onnx.parentFile, "espeak-ng-data").takeIf { it.isDirectory }
            ?: baseDir.walkTopDown().firstOrNull { it.isDirectory && it.name == "espeak-ng-data" }
            ?: return null
        val sourceId = runCatching { marker.readText().trim() }.getOrDefault("amir")
        return ModelPaths(onnx, tokens, espeakDir, sourceId)
    }

    fun isModelReadyOnDisk(): Boolean = resolveModelPaths() != null

    /**
     * Automatically starts downloading the offline Persian pack in the background if not installed
     * and the device currently has an internet connection.
     */
    fun autoEnsureDownloadedIfOnline() {
        if (isModelReadyOnDisk()) {
            _packState.value = _packState.value.copy(
                status = OfflinePackStatus.READY,
                progressPercent = 100,
                statusMessageFa = "بستهٔ صوتی رایگان و آفلاین فارسی آماده است."
            )
            return
        }
        if (downloadJob?.isActive == true) return
        if (!isNetworkConnected()) return
        startDownload()
    }

    fun startDownload(onReady: (() -> Unit)? = null) {
        if (isModelReadyOnDisk()) {
            _packState.value = _packState.value.copy(
                status = OfflinePackStatus.READY,
                progressPercent = 100,
                statusMessageFa = "بستهٔ صوتی رایگان و آفلاین فارسی آماده است."
            )
            onReady?.invoke()
            return
        }
        if (downloadJob?.isActive == true) return
        downloadJob = scope.launch {
            val ok = downloadAndInstallInternal()
            if (ok) {
                onReady?.invoke()
            }
        }
    }

    suspend fun downloadAndInstallBlocking(): Boolean = downloadAndInstallInternal()

    private suspend fun downloadAndInstallInternal(): Boolean = downloadMutex.withLock {
        if (isModelReadyOnDisk()) {
            _packState.value = _packState.value.copy(
                status = OfflinePackStatus.READY,
                progressPercent = 100,
                statusMessageFa = "بستهٔ صوتی رایگان و آفلاین فارسی آماده است."
            )
            return@withLock true
        }

        val tempArchive = File(appContext.cacheDir, "piper_fa_ir_tmp.tar.bz2")
        val stagingDir = File(appContext.filesDir, "${MODEL_DIR_NAME}_staging")
        var lastError: String? = null

        for (source in PIPER_PERSIAN_SOURCES) {
            try {
                _packState.value = OfflineVoicePackState(
                    status = OfflinePackStatus.DOWNLOADING,
                    progressPercent = 0,
                    voiceLabelFa = source.labelFa,
                    statusMessageFa = "در حال دریافت بستهٔ صوتی رایگان فارسی…"
                )
                tempArchive.parentFile?.mkdirs()
                if (tempArchive.exists()) tempArchive.delete()

                val request = Request.Builder()
                    .url(source.url)
                    .header("User-Agent", "GoftarkhaniAndroid/5.0")
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IllegalStateException("کد پاسخ سرور: ${response.code}")
                    }
                    val body = response.body ?: throw IllegalStateException("پاسخ سرور خالی بود.")
                    val contentLength = body.contentLength()
                    val totalMb = if (contentLength > 0L) contentLength / (1024f * 1024f) else 64f
                    var downloaded = 0L
                    var lastReportedPercent = -1

                    body.byteStream().use { input ->
                        FileOutputStream(tempArchive).use { output ->
                            val buf = ByteArray(32 * 1024)
                            while (true) {
                                val read = input.read(buf)
                                if (read <= 0) break
                                output.write(buf, 0, read)
                                downloaded += read
                                val pct = if (contentLength > 0L) {
                                    ((downloaded * 100L) / contentLength).toInt().coerceIn(0, 99)
                                } else {
                                    ((downloaded / (1024f * 1024f)) / 64f * 95f).toInt().coerceIn(0, 95)
                                }
                                if (pct != lastReportedPercent) {
                                    lastReportedPercent = pct
                                    val mb = downloaded / (1024f * 1024f)
                                    _packState.value = OfflineVoicePackState(
                                        status = OfflinePackStatus.DOWNLOADING,
                                        progressPercent = pct,
                                        downloadedMb = mb,
                                        totalMb = totalMb,
                                        voiceLabelFa = source.labelFa,
                                        statusMessageFa = "در حال دریافت بستهٔ صوتی رایگان فارسی… ${PersianDigits.toPersian(pct)}٪"
                                    )
                                }
                            }
                        }
                    }
                }

                _packState.value = _packState.value.copy(
                    status = OfflinePackStatus.EXTRACTING,
                    progressPercent = 99,
                    statusMessageFa = "در حال نصب بستهٔ صوتی آفلاین روی دستگاه…"
                )

                if (stagingDir.exists()) stagingDir.deleteRecursively()
                stagingDir.mkdirs()

                extractTarBz2Safely(tempArchive, stagingDir)
                File(stagingDir, READY_MARKER).writeText(source.id)

                if (baseDir.exists()) baseDir.deleteRecursively()
                if (!stagingDir.renameTo(baseDir)) {
                    stagingDir.copyRecursively(baseDir, overwrite = true)
                    stagingDir.deleteRecursively()
                }
                tempArchive.delete()

                if (!isModelReadyOnDisk()) {
                    throw IllegalStateException("ساختار فایل‌های صوتی کامل استخراج نشد.")
                }

                _packState.value = OfflineVoicePackState(
                    status = OfflinePackStatus.READY,
                    progressPercent = 100,
                    voiceLabelFa = source.labelFa,
                    statusMessageFa = "بستهٔ صوتی رایگان و آفلاین فارسی نصب و آماده شد."
                )
                return@withLock true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Failed downloading/installing Piper source=${source.id}", e)
                lastError = e.localizedMessage ?: "خطای ناشناخته"
                runCatching { tempArchive.delete() }
                runCatching { stagingDir.deleteRecursively() }
            }
        }

        _packState.value = OfflineVoicePackState(
            status = OfflinePackStatus.ERROR,
            progressPercent = 0,
            statusMessageFa = "دریافت بستهٔ صوتی آفلاین فارسی انجام نشد ($lastError). اینترنت خود را بررسی کرده و دوباره بزنید."
        )
        false
    }

    private fun extractTarBz2Safely(archive: File, destDir: File) {
        FileInputStream(archive).use { fis ->
            BufferedInputStream(fis, 64 * 1024).use { bis ->
                BZip2CompressorInputStream(bis, true).use { bzIn ->
                    TarArchiveInputStream(bzIn).use { tarIn ->
                        val buffer = ByteArray(32 * 1024)
                        while (true) {
                            val entry = tarIn.nextEntry ?: break
                            if (!isSafeArchiveEntryPath(destDir, entry.name)) {
                                Log.w(TAG, "Skipping unsafe archive entry: ${entry.name}")
                                continue
                            }
                            val target = File(destDir, entry.name)
                            if (entry.isDirectory) {
                                target.mkdirs()
                            } else if (entry.isFile) {
                                target.parentFile?.mkdirs()
                                FileOutputStream(target).use { out ->
                                    while (true) {
                                        val count = tarIn.read(buffer)
                                        if (count <= 0) break
                                        out.write(buffer, 0, count)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private suspend fun ensureNativeEngineLoaded(): OfflineTts? = initMutex.withLock {
        offlineTts?.let { return@withLock it }
        val paths = resolveModelPaths() ?: return@withLock null
        return@withLock withContext(Dispatchers.IO) {
            try {
                val cpuThreads = Runtime.getRuntime().availableProcessors().coerceIn(1, 4)
                val vitsConfig = OfflineTtsVitsModelConfig(
                    model = paths.onnxFile.absolutePath,
                    lexicon = "",
                    tokens = paths.tokensFile.absolutePath,
                    dataDir = paths.espeakDir.absolutePath,
                    noiseScale = 0.667f,
                    noiseScaleW = 0.8f,
                    lengthScale = 1.0f
                )
                val modelConfig = OfflineTtsModelConfig(
                    vits = vitsConfig,
                    numThreads = cpuThreads,
                    debug = false,
                    provider = "cpu"
                )
                val config = OfflineTtsConfig(
                    model = modelConfig,
                    maxNumSentences = 1
                )
                OfflineTts(assetManager = null, config = config).also {
                    offlineTts = it
                    Log.i(TAG, "Sherpa-ONNX offline Persian TTS initialized (${paths.sourceId}, sr=${it.sampleRate()})")
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Failed initializing OfflineTts", t)
                null
            }
        }
    }

    suspend fun synthesize(text: String, speedRate: Float): Result<SynthesizedPcmAudio> {
        val cleaned = normalizeTextForPersianSpeech(text)
        if (cleaned.isBlank()) {
            return Result.failure(IllegalArgumentException("متنی برای خوانش وجود ندارد."))
        }
        val engine = ensureNativeEngineLoaded()
            ?: return Result.failure(IllegalStateException("بستهٔ صوتی آفلاین فارسی هنوز نصب یا بارگذاری نشده است."))

        return withContext(Dispatchers.IO) {
            try {
                val safeSpeed = speedRate.coerceIn(0.75f, 2.0f)
                val generated = engine.generate(cleaned, sid = 0, speed = safeSpeed)
                val samples = generated.samples
                if (samples.isEmpty()) {
                    Result.failure(IllegalStateException("صدایی برای این جمله تولید نشد."))
                } else {
                    Result.success(
                        SynthesizedPcmAudio(
                            pcm16Bytes = floatSamplesToPcm16(samples),
                            sampleRate = generated.sampleRate.coerceIn(8000, 48000)
                        )
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Offline Persian synthesis error", t)
                Result.failure(t)
            }
        }
    }

    private fun isNetworkConnected(): Boolean {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    fun release() {
        downloadJob?.cancel()
        downloadJob = null
        runCatching { offlineTts?.release() }
        offlineTts = null
    }
}
