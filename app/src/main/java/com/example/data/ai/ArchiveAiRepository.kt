package com.example.data.ai

import android.util.Log
import com.example.core.PersianTextNormalizer
import com.example.data.db.MessageEntity
import com.example.data.db.MessageRevisionEntity
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout

private const val TAG = "ArchiveAiRepo"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val MAX_CONTEXT_CHARS = 18_000
private const val MAX_PASSAGE_CHARS = 1_800

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

enum class AiAccuracyLevel(
    val key: String,
    val labelFa: String,
    val descriptionFa: String,
    val sdkLevel: ThinkingLevel
) {
    MINIMAL("MINIMAL", "سریع", "پاسخ فوری با کمترین تحلیل", ThinkingLevel.MINIMAL),
    LOW("LOW", "متعادل", "سرعت و دقت خوب (پیشنهادی)", ThinkingLevel.LOW),
    MEDIUM("MEDIUM", "دقیق", "بررسی عمیق‌تر متن پیام‌ها", ThinkingLevel.MEDIUM),
    HIGH("HIGH", "بسیار دقیق", "تحلیل کامل و زمان‌برتر", ThinkingLevel.HIGH);

    companion object {
        fun fromKey(key: String?): AiAccuracyLevel =
            entries.firstOrNull { it.key == key } ?: MINIMAL
    }
}

enum class AiModelOption(
    val modelId: String,
    val displayName: String,
    val subtitleFa: String,
    val supportedLevels: List<AiAccuracyLevel>,
    val defaultLevel: AiAccuracyLevel
) {
    FLASH_LITE(
        modelId = "gemini-3.5-flash-lite",
        displayName = "Gemini 3.5 Flash Lite",
        subtitleFa = "سبک، فوری و کم‌مصرف (پیش‌فرض)",
        supportedLevels = listOf(
            AiAccuracyLevel.MINIMAL,
            AiAccuracyLevel.LOW,
            AiAccuracyLevel.MEDIUM,
            AiAccuracyLevel.HIGH
        ),
        defaultLevel = AiAccuracyLevel.MINIMAL
    ),
    FLASH_38(
        modelId = "gemini-3.8-flash",
        displayName = "Gemini 3.8 Flash",
        subtitleFa = "سرعت بالا و درک دقیق فارسی",
        supportedLevels = listOf(AiAccuracyLevel.LOW, AiAccuracyLevel.MEDIUM, AiAccuracyLevel.HIGH),
        defaultLevel = AiAccuracyLevel.LOW
    ),
    HYDROGEN(
        modelId = "gemini-4-hydrogen",
        displayName = "Gemini 4 Hydrogen",
        subtitleFa = "هوشمندترین گزینه و تحلیل عمیق",
        supportedLevels = listOf(AiAccuracyLevel.LOW, AiAccuracyLevel.MEDIUM, AiAccuracyLevel.HIGH),
        defaultLevel = AiAccuracyLevel.LOW
    );

    fun coerceLevel(level: AiAccuracyLevel): AiAccuracyLevel =
        if (level in supportedLevels) level else defaultLevel

    companion object {
        fun fromId(id: String?): AiModelOption =
            entries.firstOrNull { it.modelId == id } ?: FLASH_LITE
    }
}

data class GroundedSourceRef(
    val messageId: Long,
    val title: String,
    val dateFormatted: String,
    val excerpt: String
)

data class GroundedContextResult(
    val contextBlock: String,
    val sources: List<GroundedSourceRef>
)

data class ThreeCategoryAiAnswer(
    val mojtabaSection: String,
    val shahidSection: String,
    val khomeiniSection: String
)

data class MessageChatTurn(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val questionForArchive: String = "",
    val modelLabel: String = "",
    val savedArchiveId: Long? = null
)

fun verifyAiPin(rawPin: String): Boolean =
    com.example.core.PersianDigits.toLatin(rawPin).trim() == "8888"

/**
 * Parses a structured 3-category AI response into separate cards for:
 * 1) Imam Seyyed Mojtaba Khamenei (local saved archive)
 * 2) Martyr Imam Seyyed Ali Khamenei
 * 3) Imam Khomeini
 */
fun parseThreeCategoryAiAnswer(raw: String): ThreeCategoryAiAnswer? {
    if (raw.isBlank()) return null
    val h1 = Regex("""(?m)^\s*#{1,4}\s*(?:[۱1][.)]?\s*)?بر\s*اساس\s*بیانات\s*امام\s*سید\s*مجتبی\s*خامنه[\u200c\s]?ای\s*[:：]?\s*$""")
    val h2 = Regex("""(?m)^\s*#{1,4}\s*(?:[۲2][.)]?\s*)?بر\s*اساس\s*بیانات\s*امام\s*شهید\s*[:：]?\s*$""")
    val h3 = Regex("""(?m)^\s*#{1,4}\s*(?:[۳3][.)]?\s*)?بر\s*اساس\s*بیانات\s*امام\s*خمینی\s*[:：]?\s*$""")

    val m1 = h1.find(raw)
    val m2 = h2.find(raw)
    val m3 = h3.find(raw)
    if (m1 == null && m2 == null && m3 == null) return null

    val markers = listOfNotNull(
        m1?.let { Triple(1, it.range.first, it.range.last + 1) },
        m2?.let { Triple(2, it.range.first, it.range.last + 1) },
        m3?.let { Triple(3, it.range.first, it.range.last + 1) }
    ).sortedBy { it.second }

    var s1 = ""
    var s2 = ""
    var s3 = ""
    for (i in markers.indices) {
        val (id, _, contentStart) = markers[i]
        val contentEnd = if (i + 1 < markers.size) markers[i + 1].second else raw.length
        val body = raw.substring(contentStart.coerceAtMost(raw.length), contentEnd.coerceAtMost(raw.length)).trim()
        when (id) {
            1 -> s1 = body
            2 -> s2 = body
            3 -> s3 = body
        }
    }
    if (s1.isBlank() && s2.isBlank() && s3.isBlank()) return null
    return ThreeCategoryAiAnswer(
        mojtabaSection = s1,
        shahidSection = s2,
        khomeiniSection = s3
    )
}

sealed interface AiAnswerUiState {
    data object Idle : AiAnswerUiState
    data object Loading : AiAnswerUiState
    data class Streaming(
        val partialText: String,
        val sources: List<GroundedSourceRef>,
        val usedModelLabel: String
    ) : AiAnswerUiState
    data class Success(
        val answerText: String,
        val sources: List<GroundedSourceRef>,
        val usedModelLabel: String,
        val usedFallback: Boolean
    ) : AiAnswerUiState
    data class Error(val messageFa: String) : AiAnswerUiState
}

/**
 * Grounded Gemini Q&A repository routed strictly through Firebase AI Logic (`Firebase.ai`)
 * with App Check attestation (NO API key required).
 * Structures main-tab answers into 3 clear categories:
 * 1) Saved local archive of Imam Seyyed Mojtaba Khamenei (strictly grounded)
 * 2) Martyr Imam Seyyed Ali Khamenei (distinguished from local archive)
 * 3) Imam Khomeini (distinguished from local archive)
 */
class ArchiveAiRepository {

    private val fallbackModel by lazy {
        buildModel(
            modelId = AiModelOption.FLASH_LITE.modelId,
            thinkingLevel = AiAccuracyLevel.MINIMAL.sdkLevel
        )
    }

    private fun buildModel(modelId: String, thinkingLevel: ThinkingLevel): GenerativeModel {
        val systemText = """
            شما دستیار پژوهشی کتابخانهٔ «گفتارخوانی» هستید.
            باید هر پاسخ را دقیقاً در ۳ سرفصل مستقل و با همین عنوان‌های دقیق ارائه دهی:

            ### ۱. بر اساس بیانات امام سید مجتبی خامنه ای
            - در این بخش فقط و فقط بر اساس متن‌های داده‌شده در بخش «منابع آرشیو» (پیام‌های ذخیره‌شده روی دستگاه از rahbar.ir/messages) پاسخ بده.
            - مطلقاً از دانش عمومی خارج از این متن‌ها در این بخش استفاده نکن.
            - اگر پاسخ در منابع آرشیو نیست یا هیچ منبعی ارسال نشده است، دقیقاً بنویس: «در پیام‌های ذخیره‌شده روی دستگاه موردی دربارهٔ این پرسش یافت نشد.»
            - در انتهای هر نکته، عنوان و تاریخ شمسی پیام مرتبط را داخل پرانتز بیاور؛ مثلاً: (پیام: ... — ۱۴۰۵/۰۹/۲۸).

            ### ۲. بر اساس بیانات امام شهید
            - در این بخش محورها و آموزه‌های شناخته‌شده و مستند امام شهید سید علی خامنه‌ای دربارهٔ پرسش کاربر را به‌صورت روشن و موجز بیان کن.
            - این بخش را واضح از پیام‌های ذخیره‌شدهٔ دستگاه متمایز نگه دار.
            - مطلقاً تاریخ، شماره صفحه یا نقل‌قول دقیق ساختگی تولید نکن؛ اگر تاریخ دقیق را مطمئن نیستی، تنها محور و مفهوم سخن را به‌صورت دقیق و محترمانه توضیح بده.

            ### ۳. بر اساس بیانات امام خمینی
            - در این بخش محورها و آموزه‌های شناخته‌شده و مستند حضرت امام خمینی (رحمه‌الله) دربارهٔ پرسش کاربر را به‌صورت روشن و موجز بیان کن.
            - مطلقاً تاریخ، شماره جلد یا صفحهٔ ساختگی تولید نکن؛ اگر به مرجع دقیق اطمینان نداری، صرفاً اندیشه و مضمون شناخته‌شده را بیان کن.

            پاسخ‌ها را به فارسی روان، باوقار، دقیق و منظم بنویس.
        """.trimIndent()

        return Firebase.ai.generativeModel(
            modelName = modelId,
            systemInstruction = content { text(systemText) },
            generationConfig = generationConfig {
                temperature = 0.25f
                thinkingConfig = thinkingConfig {
                    this.thinkingLevel = thinkingLevel
                }
            }
        )
    }

    /**
     * Selects the most relevant downloaded archive passages using normalized Persian keyword scoring.
     */
    fun buildGroundedContext(
        question: String,
        messages: List<MessageEntity>,
        revisionsByMessageId: Map<Long, MessageRevisionEntity>
    ): GroundedContextResult {
        val savedMessages = messages.filter {
            revisionsByMessageId[it.id]?.bodyText?.isNotBlank() == true
        }
        if (savedMessages.isEmpty()) {
            return GroundedContextResult(contextBlock = "", sources = emptyList())
        }

        val queryTokens = extractSearchTokens(question)
        val scored = savedMessages.map { msg ->
            val rev = revisionsByMessageId[msg.id]!!
            val normTitle = PersianTextNormalizer.normalizeForSearch(msg.title)
            val normLead = PersianTextNormalizer.normalizeForSearch(msg.lead.orEmpty())
            val normBody = PersianTextNormalizer.normalizeForSearch(rev.bodyText)
            val normDate = PersianTextNormalizer.normalizeForSearch(msg.dateFormatted)

            var score = 0
            if (queryTokens.isNotEmpty()) {
                val fullNormQ = PersianTextNormalizer.normalizeForSearch(question)
                if (fullNormQ.length >= 4 && normBody.contains(fullNormQ)) {
                    score += 20
                }
                for (tok in queryTokens) {
                    if (normTitle.contains(tok)) score += 6
                    if (normDate.contains(tok)) score += 5
                    if (normLead.contains(tok)) score += 4
                    val bodyHits = countOccurrences(normBody, tok, cap = 6)
                    score += bodyHits * 2
                }
            }
            Triple(msg, rev, score)
        }

        val ranked = if (scored.any { it.third > 0 }) {
            scored.filter { it.third > 0 }
                .sortedWith(compareByDescending<Triple<MessageEntity, MessageRevisionEntity, Int>> { it.third }
                    .thenByDescending { it.first.sortKey })
                .take(10)
        } else {
            scored.sortedByDescending { it.first.sortKey }.take(8)
        }

        val sb = StringBuilder()
        val sources = mutableListOf<GroundedSourceRef>()
        var usedChars = 0

        for ((idx, item) in ranked.withIndex()) {
            val (msg, rev, _) = item
            if (usedChars >= MAX_CONTEXT_CHARS) break
            val excerpt = extractBestPassage(rev.bodyText, queryTokens, MAX_PASSAGE_CHARS)
            val block = buildString {
                appendLine("### منبع ${idx + 1}")
                appendLine("عنوان: ${msg.displayTitle}")
                if (msg.dateFormatted.isNotBlank()) {
                    appendLine("تاریخ: ${msg.dateFormatted}")
                }
                if (!msg.preTitle.isNullOrBlank()) {
                    appendLine("روتیتر: ${msg.preTitle}")
                }
                if (!msg.lead.isNullOrBlank()) {
                    appendLine("مقدمه: ${msg.lead}")
                }
                appendLine("متن:")
                appendLine(excerpt)
                appendLine()
            }
            if (usedChars + block.length > MAX_CONTEXT_CHARS && sources.isNotEmpty()) {
                break
            }
            sb.append(block)
            usedChars += block.length
            sources.add(
                GroundedSourceRef(
                    messageId = msg.id,
                    title = msg.displayTitle,
                    dateFormatted = msg.dateFormatted,
                    excerpt = excerpt.take(180).trim()
                )
            )
        }

        return GroundedContextResult(
            contextBlock = sb.toString().trim(),
            sources = sources
        )
    }

    /**
     * Streams a 3-category answer with split-timeout failover (`25s -> 35s`).
     */
    suspend fun askQuestionStream(
        question: String,
        modelOption: AiModelOption,
        requestedLevel: AiAccuracyLevel,
        grounded: GroundedContextResult,
        onPartialUpdate: (text: String, modelLabel: String) -> Unit
    ): Result<Pair<String, Boolean>> {
        val safeLevel = modelOption.coerceLevel(requestedLevel)
        val primaryModel = buildModel(modelOption.modelId, safeLevel.sdkLevel)
        val prompt = buildString {
            appendLine("## منابع آرشیو (پیام‌های ذخیره‌شدهٔ امام سید مجتبی خامنه ای)")
            if (grounded.contextBlock.isNotBlank()) {
                appendLine(grounded.contextBlock)
            } else {
                appendLine("(هنوز متنی از پیام‌ها روی دستگاه ذخیره نشده است.)")
            }
            appendLine()
            appendLine("## پرسش کاربر")
            appendLine(question.trim())
            appendLine()
            appendLine("پاسخ را حتماً در ۳ بخش با عنوان‌های دقیق خواسته‌شده بنویس.")
        }

        return try {
            val primaryText = streamWithTimeout(
                model = primaryModel,
                prompt = prompt,
                timeoutMs = PRIMARY_TIMEOUT_MS,
                modelLabel = "${modelOption.displayName} • ${safeLevel.labelFa}",
                onPartialUpdate = onPartialUpdate
            )
            if (primaryText.isBlank()) {
                Result.failure(IllegalStateException("مدل پاسخی برنگرداند."))
            } else {
                Result.success(primaryText to false)
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
            runFallbackAttempt(prompt, onPartialUpdate)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                Log.e(TAG, "Non-transient AI failure", e)
                return Result.failure(formatAiException(e))
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
            runFallbackAttempt(prompt, onPartialUpdate)
        }
    }

    /**
     * Streams a conversational reply grounded strictly in a single message's full text
     * (used by the PIN-locked per-message AI chat sheet inside ReaderScreen).
     */
    suspend fun chatAboutMessageStream(
        messageTitle: String,
        messageDate: String,
        messageBody: String,
        history: List<MessageChatTurn>,
        userPrompt: String,
        modelOption: AiModelOption,
        requestedLevel: AiAccuracyLevel,
        onPartialUpdate: (text: String, modelLabel: String) -> Unit
    ): Result<Pair<String, Boolean>> {
        val safeLevel = modelOption.coerceLevel(requestedLevel)
        val systemText = """
            شما دستیار هوشمند مطالعه و آموزش در برنامهٔ «گفتارخوانی» هستید.
            وظیفه: فقط و فقط دربارهٔ متن همین پیام داده‌شده با کاربر گفت‌وگو کن (خلاصه‌سازی، جزوه‌نویسی برای نوجوانان یا عموم، استخراج نکات کلیدی، طراحی سؤال مرور و پاسخ به پرسش‌های پیگیرانه).
            قواعد:
            ۱. هیچ مطلبی خلاف متن پیام اضافه نکن و اگر چیزی در متن پیام نیست صریح بگو.
            ۲. پاسخ را به فارسی روان، منظم، زیبا و خوانا بنویس.
            ۳. اگر کاربر خواست «جزوه به زبان نوجوانان» یا «خلاصه»، تیترهای کوتاه و دسته‌بندی روشن به کار ببر.
        """.trimIndent()

        val truncatedBody = if (messageBody.length > 26_000) messageBody.take(26_000) + "\n…" else messageBody
        val historyText = history.takeLast(8).joinToString("\n\n") { turn ->
            val role = if (turn.isUser) "کاربر" else "دستیار"
            "$role: ${turn.text}"
        }
        val prompt = buildString {
            appendLine("## مشخصات پیام")
            appendLine("عنوان: $messageTitle")
            if (messageDate.isNotBlank()) appendLine("تاریخ: $messageDate")
            appendLine()
            appendLine("## متن کامل پیام")
            appendLine(truncatedBody)
            if (historyText.isNotBlank()) {
                appendLine()
                appendLine("## گفت‌وگوی قبلی")
                appendLine(historyText)
            }
            appendLine()
            appendLine("## درخواست فعلی کاربر")
            appendLine(userPrompt.trim())
        }

        val primary = Firebase.ai.generativeModel(
            modelName = modelOption.modelId,
            systemInstruction = content { text(systemText) },
            generationConfig = generationConfig {
                temperature = 0.3f
                thinkingConfig = thinkingConfig { this.thinkingLevel = safeLevel.sdkLevel }
            }
        )

        return try {
            val out = streamWithTimeout(
                model = primary,
                prompt = prompt,
                timeoutMs = PRIMARY_TIMEOUT_MS,
                modelLabel = "${modelOption.displayName} • ${safeLevel.labelFa}",
                onPartialUpdate = onPartialUpdate
            )
            if (out.isBlank()) Result.failure(IllegalStateException("پاسخی دریافت نشد."))
            else Result.success(out to false)
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            runMessageChatFallback(systemText, prompt, onPartialUpdate)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                return Result.failure(formatAiException(e))
            }
            runMessageChatFallback(systemText, prompt, onPartialUpdate)
        }
    }

    private suspend fun runMessageChatFallback(
        systemText: String,
        prompt: String,
        onPartialUpdate: (text: String, modelLabel: String) -> Unit
    ): Result<Pair<String, Boolean>> = try {
        val fb = Firebase.ai.generativeModel(
            modelName = AiModelOption.FLASH_LITE.modelId,
            systemInstruction = content { text(systemText) },
            generationConfig = generationConfig {
                temperature = 0.3f
                thinkingConfig = thinkingConfig { this.thinkingLevel = AiAccuracyLevel.MINIMAL.sdkLevel }
            }
        )
        val out = streamWithTimeout(
            model = fb,
            prompt = prompt,
            timeoutMs = FALLBACK_TIMEOUT_MS,
            modelLabel = "${AiModelOption.FLASH_LITE.displayName} • جایگزین سریع",
            onPartialUpdate = onPartialUpdate
        )
        if (out.isBlank()) Result.failure(IllegalStateException("مدل جایگزین پاسخی برنگرداند."))
        else Result.success(out to true)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(formatAiException(e))
    }

    private fun formatAiException(e: Exception): Exception {
        val raw = e.localizedMessage?.takeIf { it.isNotBlank() } ?: e.message.orEmpty()
        if (raw.lowercase().contains("app check")) {
            return IllegalStateException(
                "خطای اعتبارسنجی App Check در ارتباط با سرور هوش مصنوعی.\n" +
                    "اگر نسخهٔ آزمایشی (Debug) را مستقیم روی گوشی نصب کرده‌اید، توکن دیباگ این دستگاه در Firebase ثبت نیست؛ از نسخهٔ انتشاریافته (Release) استفاده کنید یا در محیط پیش‌نمایش آزمایش کنید.\n" +
                    "جزئیات فنی: $raw",
                e
            )
        }
        return e
    }

    /**
     * Synthesizes all highlights of a single message into a cohesive, eloquent, beautifully
     * formatted Persian message covering every selected highlight without fabricating claims.
     */
    suspend fun synthesizeHighlightsToText(
        messageTitle: String,
        messageDate: String,
        messageNumber: Int?,
        highlights: List<String>,
        modelOption: AiModelOption,
        requestedLevel: AiAccuracyLevel
    ): Result<Pair<String, Boolean>> {
        val cleaned = highlights.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (cleaned.isEmpty()) {
            return Result.failure(IllegalArgumentException("هایلایتی برای ارسال وجود ندارد."))
        }

        val headerLine = buildString {
            append("گزیدهٔ «")
            append(messageTitle)
            append("»")
            if (messageNumber != null) {
                append(" (پیام شمارهٔ ")
                append(com.example.core.PersianDigits.toPersian(messageNumber))
                append(")")
            }
            if (messageDate.isNotBlank()) {
                append(" — ")
                append(messageDate)
            }
        }

        val systemText = """
            شما ویراستار ادبی مجموعهٔ «گفتارخوانی» هستید.
            وظیفه: از مجموع تمام هایلایت‌ها و بخش‌های علامت‌گذاری‌شدهٔ داده‌شده، یک متن یکدست، روان، معنادار، موجز و بسیار زیبا برای ارسال در پیام‌رسان‌ها بسازید.
            قواعد قطعی:
            ۱. تمام هایلایت‌ها را بدون جا انداختن هیچ نکتهٔ اصلی پوشش بده.
            ۲. هیچ ادعا یا مطلبی خارج از متن‌های داده‌شده اضافه نکن.
            ۳. قالب خروجی را بسیار چشم‌نواز، تمیز و آمادهٔ انتشار بنویس: یک تیتر زیبا، متن منسجم یا بندهای شماره‌دار/نقطه‌ای ظریف با فاصله‌گذاری خوانا، بدون نشانه‌گذاری‌های زشت Markdown (مثل ** یا ## یا ```).
            ۴. در انتها، نام پیام و تاریخ را به شکل شیک بیاور و در صورت تمایل از امضای کوتاه «✦ گفتارخوانی» استفاده کن.
        """.trimIndent()

        val userPrompt = buildString {
            appendLine(headerLine)
            appendLine()
            appendLine("فهرست کامل هایلایت‌های کاربر:")
            cleaned.forEachIndexed { idx, q ->
                appendLine("${idx + 1}. «$q»")
            }
            appendLine()
            appendLine("لطفاً بر اساس همهٔ این هایلایت‌ها، یک متن زیبا، منسجم، معنادار و آمادهٔ کپی و ارسال تولید کن.")
        }

        val safeLevel = modelOption.coerceLevel(requestedLevel)
        val primary = Firebase.ai.generativeModel(
            modelName = modelOption.modelId,
            systemInstruction = content { text(systemText) },
            generationConfig = generationConfig {
                temperature = 0.35f
                thinkingConfig = thinkingConfig {
                    this.thinkingLevel = safeLevel.sdkLevel
                }
            }
        )

        return try {
            val out = withTimeout(PRIMARY_TIMEOUT_MS) {
                primary.generateContent(userPrompt).text?.trim().orEmpty()
            }
            if (out.isBlank()) throw IllegalStateException("خروجی مدل خالی بود.")
            Result.success(out to false)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e) && e !is TimeoutCancellationException) {
                return Result.failure(formatAiException(e))
            }
            try {
                val fb = Firebase.ai.generativeModel(
                    modelName = AiModelOption.FLASH_LITE.modelId,
                    systemInstruction = content { text(systemText) },
                    generationConfig = generationConfig {
                        temperature = 0.35f
                        thinkingConfig = thinkingConfig {
                            this.thinkingLevel = AiAccuracyLevel.MINIMAL.sdkLevel
                        }
                    }
                )
                val fbOut = withTimeout(FALLBACK_TIMEOUT_MS) {
                    fb.generateContent(userPrompt).text?.trim().orEmpty()
                }
                if (fbOut.isBlank()) Result.failure(IllegalStateException("مدل جایگزین پاسخی برنگرداند."))
                else Result.success(fbOut to true)
            } catch (fe: CancellationException) {
                throw fe
            } catch (fe: Exception) {
                Result.failure(formatAiException(fe))
            }
        }
    }

    private suspend fun runFallbackAttempt(
        prompt: String,
        onPartialUpdate: (text: String, modelLabel: String) -> Unit
    ): Result<Pair<String, Boolean>> {
        return try {
            val fallbackText = streamWithTimeout(
                model = fallbackModel,
                prompt = prompt,
                timeoutMs = FALLBACK_TIMEOUT_MS,
                modelLabel = "${AiModelOption.FLASH_LITE.displayName} • جایگزین سریع",
                onPartialUpdate = onPartialUpdate
            )
            if (fallbackText.isBlank()) {
                Result.failure(IllegalStateException("مدل جایگزین پاسخی برنگرداند."))
            } else {
                Result.success(fallbackText to true)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Fallback AI generation failed", e)
            Result.failure(formatAiException(e))
        }
    }

    private suspend fun streamWithTimeout(
        model: GenerativeModel,
        prompt: String,
        timeoutMs: Long,
        modelLabel: String,
        onPartialUpdate: (text: String, modelLabel: String) -> Unit
    ): String = withTimeout(timeoutMs) {
        val buffer = StringBuilder()
        model.generateContentStream(prompt).collect { chunk ->
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) {
                buffer.append(delta)
                onPartialUpdate(buffer.toString(), modelLabel)
            }
        }
        buffer.toString().trim()
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private fun extractSearchTokens(question: String): List<String> {
        val stopWords = setOf(
            "در", "از", "به", "که", "را", "با", "برای", "این", "آن", "است", "بود", "شد",
            "چه", "چی", "چیست", "چطور", "چگونه", "چرا", "کجا", "کی", "آیا", "یا", "هم",
            "و", "تا", "بر", "روی", "درباره", "مورد", "نظر", "پیام", "پیام‌ها", "بيانات",
            "بیانات", "بگو", "بنویس", "گفت", "می‌گوید", "میگوید", "هست", "نیست", "کن",
            "خود", "ما", "شما", "او", "آنها", "یک", "دو", "همه"
        )
        return PersianTextNormalizer.normalizeForSearch(question)
            .split(Regex("\\s+"))
            .map { it.trim('؟', '?', '،', ',', '.', '!', '؛', ':', '«', '»', '"', '\'') }
            .filter { it.length >= 2 && it !in stopWords }
            .distinct()
            .take(12)
    }

    private fun countOccurrences(text: String, token: String, cap: Int): Int {
        var count = 0
        var idx = 0
        while (count < cap) {
            val found = text.indexOf(token, idx)
            if (found < 0) break
            count++
            idx = found + token.length
        }
        return count
    }

    private fun extractBestPassage(body: String, tokens: List<String>, maxChars: Int): String {
        if (body.length <= maxChars) return body
        if (tokens.isEmpty()) return body.take(maxChars) + "…"
        val paragraphs = body.split("\n").map { it.trim() }.filter { it.isNotEmpty() }
        val scoredParagraphs = paragraphs.mapIndexed { idx, p ->
            val normP = PersianTextNormalizer.normalizeForSearch(p)
            val hits = tokens.sumOf { tok -> if (normP.contains(tok)) 1 else 0 }
            Triple(idx, p, hits)
        }
        val best = scoredParagraphs.maxByOrNull { it.third }
        if (best == null || best.third == 0) {
            return body.take(maxChars) + "…"
        }
        val out = StringBuilder()
        var total = 0
        val center = best.first
        val windowStart = (center - 1).coerceAtLeast(0)
        for (i in windowStart until paragraphs.size) {
            val para = paragraphs[i]
            if (total + para.length + 1 > maxChars && total > 0) break
            if (out.isNotEmpty()) out.append("\n")
            out.append(para)
            total += para.length + 1
        }
        return out.toString()
    }
}
