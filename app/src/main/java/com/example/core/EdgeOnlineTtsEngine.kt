package com.example.core

import android.content.Context
import android.util.Log
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.Random
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private const val EDGE_TAG = "EdgeOnlineTts"
private const val EDGE_BASE_HOST = "speech.platform.bing.com"
private const val EDGE_TRUSTED_CLIENT_TOKEN = "6A5AA1D4EAFF4E9FB37E23D68491D6F4"
private const val EDGE_CHROMIUM_FULL_VERSION = "143.0.3650.75"
private const val EDGE_CHROMIUM_MAJOR_VERSION = "143"
private const val EDGE_SEC_MS_GEC_VERSION = "2-$EDGE_CHROMIUM_FULL_VERSION"
private const val EDGE_TIMEOUT_MS = 20_000L
private const val EDGE_WIN_EPOCH_SECONDS = 11_644_473_600L
private const val EDGE_MAX_CACHE_FILES = 240

enum class EdgeVoiceOption(
    val shortName: String,
    val labelFa: String,
    val shortLabelFa: String
) {
    FARID("fa-IR-FaridNeural", "فرید (مردانه • طبیعی)", "فرید • آنلاین رایگان"),
    DILARA("fa-IR-DilaraNeural", "دیلارا (زنانه • طبیعی)", "دیلارا • آنلاین رایگان");

    companion object {
        fun fromName(name: String?): EdgeVoiceOption =
            entries.firstOrNull { it.shortName.equals(name, ignoreCase = true) } ?: FARID
    }
}

/**
 * Generates Microsoft Edge Read Aloud Sec-MS-GEC v2 tokens (`<16 hex CS64>-<64 hex SHA256>`),
 * matching `rany2/edge-tts` drm.py bit-for-bit with zero external dependencies.
 */
internal object EdgeGecTokenV2 {
    @Volatile
    private var clockSkewSeconds: Double = 0.0

    private val SHA256_INITIAL = intArrayOf(
        0x6A09E667, 0xBB67AE85.toInt(), 0x3C6EF372, 0xA54FF53A.toInt(),
        0x510E527F, 0x9B05688C.toInt(), 0x1F83D9AB, 0x5BE0CD19
    )

    private val SHA256_STATE = intArrayOf(
        0xFD9FBEA2.toInt(), 0x91243CE7.toInt(), 0xBE499094.toInt(), 0xCD2E1E0A.toInt(),
        0x6C006F49, 0x04BD35AB, 0xFEB0A7E4.toInt(), 0x03EFFBD2
    )

    private val SHA256_SCHEDULE = intArrayOf(
        0xEB24BF9E.toInt(), 0x1558691F, 0xA0C09EE2.toInt(), 0x0CFA32BA,
        0xA622EE8C.toInt(), 0xD1DD9491.toInt(), 0xC0DD25A0.toInt(), 0xF9E70AB6.toInt(),
        0xF0C31573.toInt(), 0x7058CE4E, 0x7188E606, 0x00E5AB33,
        0xD258B060.toInt(), 0x72766564
    )

    private val SHA256_ROUND_CONSTANTS = intArrayOf(
        0x428A2F98, 0x71374491, 0xB5C0FBCF.toInt(), 0xE9B5DBA5.toInt(),
        0x3956C25B, 0x59F111F1, 0x923F82A4.toInt(), 0xAB1C5ED5.toInt(),
        0xD807AA98.toInt(), 0x12835B01, 0x243185BE, 0x550C7DC3,
        0x72BE5D74, 0x80DEB1FE.toInt(), 0x9BDC06A7.toInt(), 0xC19BF174.toInt(),
        0xE49B69C1.toInt(), 0xEFBE4786.toInt(), 0x0FC19DC6, 0x240CA1CC,
        0x2DE92C6F, 0x4A7484AA, 0x5CB0A9DC, 0x76F988DA,
        0x983E5152.toInt(), 0xA831C66D.toInt(), 0xB00327C8.toInt(), 0xBF597FC7.toInt(),
        0xC6E00BF3.toInt(), 0xD5A79147.toInt(), 0x06CA6351, 0x14292967,
        0x27B70A85, 0x2E1B2138, 0x4D2C6DFC, 0x53380D13,
        0x650A7354, 0x766A0ABB, 0x81C2C92E.toInt(), 0x92722C85.toInt(),
        0xA2BFE8A1.toInt(), 0xA81A664B.toInt(), 0xC24B8B70.toInt(), 0xC76C51A3.toInt(),
        0xD192E819.toInt(), 0xD6990624.toInt(), 0xF40E3585.toInt(), 0x106AA070,
        0x19A4C116, 0x1E376C08, 0x2748774C, 0x34B0BCB5,
        0x391C0CB3, 0x4ED8AA4A, 0x5B9CCA4F, 0x682E6FF3,
        0x748F82EE, 0x78A5636F, 0x84C87814.toInt(), 0x8CC70208.toInt(),
        0x90BEFFFA.toInt(), 0xA4506CEB.toInt(), 0xBEF9A3F7.toInt(), 0xC67178F2.toInt()
    )

    private const val SHA256_ADJUSTMENT = 0xC9DC06A7.toInt()
    private val SHA256_BLOCK_CONSTANTS = SHA256_ROUND_CONSTANTS.copyOf().also { it[14] = SHA256_ADJUSTMENT }
    private const val SHA256_SIGMA0_ADJUSTMENT = 0x059C0B80
    private const val SHA256_SIGMA1_ADJUSTMENT = 0x000B92C0

    private val CS64_COEFFICIENTS = arrayOf(
        intArrayOf(0xE82E91B1.toInt(), 0xB32700D0.toInt()),
        intArrayOf(0x44DE24C6, 0x88DFF51D.toInt()),
        intArrayOf(0x3BEB65BC, 0x29514038),
        intArrayOf(0xC89C5933.toInt(), 0xB328CBDF.toInt()),
        intArrayOf(0x8D1EC211.toInt(), 0xD405B4D5.toInt()),
        intArrayOf(0x314EF5D5, 0x26E55F3C),
        intArrayOf(0xE92491B1.toInt(), 0x607801C6),
        intArrayOf(0xF0A5B9D5.toInt(), 0x82B2C1FB.toInt()),
        intArrayOf(0x06064CF3, 0xFA51A3DA.toInt()),
        intArrayOf(0xDA79FA60.toInt(), 0x207CC464),
        intArrayOf(0xBED20560.toInt(), 0x3C3C74F3),
        intArrayOf(0x89F9C9F8.toInt(), 0xD2D14B61.toInt()),
        intArrayOf(0x35FA38C6, 0xBB04A2C1.toInt()),
        intArrayOf(0xCB49E3C6.toInt(), 0xC5626167.toInt())
    )
    private const val CS64_FACTOR = 0x82893933.toInt()
    private const val CS64_ADJUSTMENT0 = 0xF2F90B1A.toInt()
    private const val CS64_ADJUSTMENT1 = 0x0B1A0000

    fun currentUnixTimestamp(): Double = (System.currentTimeMillis() / 1000.0) + clockSkewSeconds

    fun adjustClockSkewFromDateHeader(rfc2616Date: String?): Boolean {
        if (rfc2616Date.isNullOrBlank()) return false
        val formats = listOf("EEE, dd MMM yyyy HH:mm:ss zzz", "EEEE, dd-MMM-yy HH:mm:ss zzz")
        val parsedMs = formats.firstNotNullOfOrNull { pattern ->
            runCatching {
                SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("GMT")
                }.parse(rfc2616Date)?.time
            }.getOrNull()
        } ?: return false
        val serverSec = parsedMs / 1000.0
        val clientSec = currentUnixTimestamp()
        clockSkewSeconds += (serverSec - clientSec)
        return true
    }

    fun generate(unixTimestampSeconds: Double = currentUnixTimestamp()): String {
        var ticks = unixTimestampSeconds + EDGE_WIN_EPOCH_SECONDS
        ticks -= ticks % 300.0
        val windowsTicks = ticks * 10_000_000.0
        val payload = String.format(Locale.US, "%.0f%s", windowsTicks, EDGE_TRUSTED_CLIENT_TOKEN)
            .toByteArray(Charsets.US_ASCII)
        val digest = customSha256Digest(payload)
        val (cs0, cs1) = cs64Digest(payload, digest)
        val cs64Hex = buildString(16) {
            appendLeU32Hex(cs0)
            appendLeU32Hex(cs1)
        }
        val shaHex = digest.joinToString("") { "%02X".format(it) }
        return "$cs64Hex-$shaHex"
    }

    private fun StringBuilder.appendLeU32Hex(v: Int) {
        append("%02X".format(v and 0xFF))
        append("%02X".format((v ushr 8) and 0xFF))
        append("%02X".format((v ushr 16) and 0xFF))
        append("%02X".format((v ushr 24) and 0xFF))
    }

    private fun rotr32(v: Int, n: Int): Int = (v ushr n) or (v shl (32 - n))
    private fun rol16(v: Int): Int = (v shl 16) or (v ushr 16)

    private fun sigma0(v: Int): Int = (v ushr 7) xor (v shl 25) xor (v ushr 18) xor (v shl 14) xor (v ushr 3)
    private fun sigma1(v: Int): Int = (v ushr 17) xor (v shl 15) xor (v ushr 19) xor (v shl 13) xor (v ushr 10)

    private fun sha256Rounds(state: IntArray, words: IntArray, firstRound: Int = 0): IntArray {
        var a = state[0]
        var b = state[1]
        var c = state[2]
        var d = state[3]
        var e = state[4]
        var f = state[5]
        var g = state[6]
        var h = state[7]
        val constants = if (firstRound == 14) SHA256_BLOCK_CONSTANTS else SHA256_ROUND_CONSTANTS
        for (i in firstRound until 64) {
            val s1 = rotr32(e, 6) xor rotr32(e, 11) xor rotr32(e, 25)
            val ch = g xor (e and (f xor g))
            val t1 = h + s1 + ch + constants[i] + words[i]
            val s0 = rotr32(a, 2) xor rotr32(a, 13) xor rotr32(a, 22)
            val maj = (a and b) or (c and (a or b))
            val t2 = s0 + maj
            h = g
            g = f
            f = e
            e = d + t1
            d = c
            c = b
            b = a
            a = t1 + t2
        }
        return intArrayOf(a, b, c, d, e, f, g, h)
    }

    private fun expandSchedule(words: IntArray, firstWord: Int = 16) {
        for (i in firstWord until 64) {
            words[i] = sigma1(words[i - 2]) + words[i - 7] + sigma0(words[i - 15]) + words[i - 16]
        }
    }

    private fun sha256Init(data7: ByteArray): IntArray {
        val words = IntArray(64)
        words[14] = ((data7[0].toInt() and 0xFF) shl 16) or
            ((data7[1].toInt() and 0xFF) shl 8) or
            (data7[2].toInt() and 0xFF)
        words[15] = ((data7[3].toInt() and 0xFF) shl 24) or
            ((data7[4].toInt() and 0xFF) shl 16) or
            ((data7[5].toInt() and 0xFF) shl 8) or
            (data7[6].toInt() and 0xFF)
        for (i in 16 until 30) {
            var v = SHA256_SCHEDULE[i - 16]
            if (i - 2 >= 14) {
                v += if (i == 16) sigma1(words[i - 2]) xor SHA256_SIGMA1_ADJUSTMENT else sigma1(words[i - 2])
            }
            if (i - 7 >= 14) {
                v += words[i - 7]
            }
            if (i - 15 >= 14) {
                v += if (i == 29) sigma0(words[i - 15]) xor SHA256_SIGMA0_ADJUSTMENT else sigma0(words[i - 15])
            }
            words[i] = v
        }
        words[30] = sigma1(words[28]) + words[23] + sigma0(words[15]) + words[14] +
            SHA256_ADJUSTMENT - SHA256_ROUND_CONSTANTS[14]
        expandSchedule(words, 31)
        val working = sha256Rounds(SHA256_STATE, words, 14)
        return IntArray(8) { i -> SHA256_INITIAL[i] + working[i] }
    }

    private fun customSha256Digest(data: ByteArray): ByteArray {
        require(data.size >= 7) { "Token salt must contain at least seven bytes" }
        val totalLen = 57 + data.size
        val tailLen = data.size - 7
        val zeroPad = Math.floorMod(55 - totalLen, 64)
        val padded = ByteArray(tailLen + 1 + zeroPad + 8)
        System.arraycopy(data, 7, padded, 0, tailLen)
        padded[tailLen] = 0x80.toByte()
        val bitLen = totalLen.toLong() * 8L
        for (i in 0 until 8) {
            padded[padded.size - 1 - i] = ((bitLen ushr (i * 8)) and 0xFFL).toByte()
        }
        var state = sha256Init(data.copyOfRange(0, 7))
        val words = IntArray(64)
        var offset = 0
        while (offset < padded.size) {
            for (i in 0 until 16) {
                val p = offset + i * 4
                words[i] = ((padded[p].toInt() and 0xFF) shl 24) or
                    ((padded[p + 1].toInt() and 0xFF) shl 16) or
                    ((padded[p + 2].toInt() and 0xFF) shl 8) or
                    (padded[p + 3].toInt() and 0xFF)
            }
            expandSchedule(words, 16)
            val working = sha256Rounds(state, words, 0)
            state = IntArray(8) { i -> state[i] + working[i] }
            offset += 64
        }
        val out = ByteArray(32)
        for (i in 0 until 8) {
            val w = state[i]
            out[i * 4] = (w ushr 24).toByte()
            out[i * 4 + 1] = (w ushr 16).toByte()
            out[i * 4 + 2] = (w ushr 8).toByte()
            out[i * 4 + 3] = w.toByte()
        }
        return out
    }

    private fun readLeU32(bytes: ByteArray, offset: Int): Int {
        var out = 0
        for (i in 0 until 4) {
            val idx = offset + i
            if (idx < bytes.size) {
                out = out or ((bytes[idx].toInt() and 0xFF) shl (i * 8))
            }
        }
        return out
    }

    private fun cs64Digest(data: ByteArray, digest: ByteArray): Pair<Int, Int> {
        val keyA = readLeU32(digest, 0) or 1
        val keyB = readLeU32(digest, 4) or 1
        val factor0 = keyA * CS64_FACTOR
        val factor1 = keyB * CS64_FACTOR

        val terms = ArrayList<Int>(CS64_COEFFICIENTS.size + 24)
        val offsets = ArrayList<Int>(CS64_COEFFICIENTS.size + 24)
        for (i in CS64_COEFFICIENTS.indices) {
            val (coeff, off) = CS64_COEFFICIENTS[i]
            terms.add(coeff * (if (i % 2 == 0) factor0 else factor1))
            offsets.add(off)
        }

        val prefixed = ByteArray(data.size + 1)
        System.arraycopy(data, 0, prefixed, 1, data.size)
        val rawWordCount = (prefixed.size + 3) / 4
        val evenWordCount = if (rawWordCount % 2 == 0) rawWordCount else rawWordCount + 1
        for (i in 0 until evenWordCount) {
            val word = readLeU32(prefixed, i * 4)
            var term = word * (if (i % 2 == 0) keyA else keyB)
            var off = rol16(word) * (if (i % 2 == 0) 0xEF0569FB.toInt() else 0xC31713DB.toInt())
            if (i == 0) {
                term += CS64_ADJUSTMENT0 * factor0
                off += CS64_ADJUSTMENT1
            }
            terms.add(term)
            offsets.add(off)
        }

        var swapAcc = 0
        var swapLast = 0
        var state = 0
        var acc = 0
        var i = 0
        while (i < terms.size) {
            val x = terms[i]
            val y = terms[i + 1]
            var t = rol16(offsets[i] + x)
            var q = t * 0x76F50F34
            swapAcc += rol16(q) * 0xC3EFEA97.toInt() + q
            t = rol16(offsets[i + 1] + y)
            q = t * 0x1881CE3C
            swapLast = rol16(q) * 0x35BD1EC9 + q
            swapAcc += swapLast

            state = state * keyA + x
            state = rol16(state) * 0xCF98B111.toInt()
            state = rol16(state) * 0x87085B9F.toInt()
            state = rol16(state) * 0x12CEB96D
            state = rol16(state) * 0x257E1D83
            acc += state

            t = state * keyB + y
            t = rol16(t) * 0xA27416F5.toInt()
            t = rol16(t) * 0xD38396FF.toInt()
            state = rol16(rol16(t) * 0x7C932B89) * 0xBFA49F69.toInt()
            acc += state
            i += 2
        }
        return (swapLast xor state) to (swapAcc xor acc)
    }
}

internal fun parseEdgeAudioBinaryFrame(frame: ByteArray): ByteArray? {
    if (frame.size < 2) return null
    val headerLen = ((frame[0].toInt() and 0xFF) shl 8) or (frame[1].toInt() and 0xFF)
    if (headerLen < 0 || headerLen + 2 > frame.size) return null
    val headerText = String(frame, 2, headerLen, Charsets.UTF_8)
    val isAudioPath = headerText.lineSequence()
        .any { line ->
            val colon = line.indexOf(':')
            colon > 0 &&
                line.substring(0, colon).trim().equals("Path", ignoreCase = true) &&
                line.substring(colon + 1).trim().equals("audio", ignoreCase = true)
        }
    if (!isAudioPath) return null
    val audioLen = frame.size - (2 + headerLen)
    if (audioLen <= 0) return null
    return frame.copyOfRange(2 + headerLen, frame.size)
}

internal fun escapeXmlForSsml(raw: String): String = raw
    .replace("&", "&amp;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")
    .replace("\"", "&quot;")
    .replace("'", "&apos;")

internal fun buildEdgeSsml(text: String, voice: EdgeVoiceOption, ratePercent: Int = 0): String {
    val rateStr = if (ratePercent >= 0) "+$ratePercent%" else "$ratePercent%"
    val cleaned = escapeXmlForSsml(normalizeTextForPersianSpeech(text))
    return "<speak version='1.0' xmlns='http://www.w3.org/2001/10/synthesis' xml:lang='en-US'>" +
        "<voice name='${voice.shortName}'>" +
        "<prosody pitch='+0Hz' rate='$rateStr' volume='+0%'>" +
        cleaned +
        "</prosody></voice></speak>"
}

private fun randomMuid(): String {
    val rng = Random()
    val bytes = ByteArray(16)
    rng.nextBytes(bytes)
    return bytes.joinToString("") { "%02X".format(it) }
}

private fun edgeDateString(): String {
    val fmt = SimpleDateFormat("EEE MMM dd yyyy HH:mm:ss 'GMT+0000 (Coordinated Universal Time)'", Locale.US)
    fmt.timeZone = TimeZone.getTimeZone("UTC")
    return fmt.format(Date())
}

/**
 * Free, unlimited, natural Persian online neural TTS engine backed by Microsoft Edge Read Aloud
 * (`fa-IR-FaridNeural` / `fa-IR-DilaraNeural`) over OkHttp WebSocket.
 * Requires NO API key, NO Google account, and works directly without VPN in most regions including Iran.
 * Caches generated MP3 sentences on disk so repeated playback works offline.
 */
class EdgeOnlineTtsEngine(appContext: Context) {
    private val cacheDir = File(appContext.cacheDir, "edge_tts_cache").apply { mkdirs() }
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    fun isCached(text: String?, voice: EdgeVoiceOption): Boolean {
        if (text.isNullOrBlank()) return false
        return cacheFile(text, voice).let { it.exists() && it.length() > 100 }
    }

    fun readCached(text: String, voice: EdgeVoiceOption): ByteArray? {
        val file = cacheFile(text, voice)
        return if (file.exists() && file.length() > 100) {
            runCatching { file.readBytes() }.getOrNull()
        } else null
    }

    suspend fun synthesizeMp3(text: String, voice: EdgeVoiceOption): Result<ByteArray> {
        readCached(text, voice)?.let { return Result.success(it) }
        val normalized = normalizeTextForPersianSpeech(text)
        if (normalized.isBlank()) {
            return Result.failure(IllegalArgumentException("متنی برای خوانش وجود ندارد."))
        }
        return try {
            val mp3 = try {
                fetchOnce(normalized, voice)
            } catch (e: EdgeAuthSkewException) {
                // Retry once after clock skew adjustment from HTTP 403 Date header
                fetchOnce(normalized, voice)
            }
            if (mp3.size < 100) {
                Result.failure(IllegalStateException("صدای معتبری از سرور دریافت نشد."))
            } else {
                writeCached(text, voice, mp3)
                Result.success(mp3)
            }
        } catch (t: Throwable) {
            Log.e(EDGE_TAG, "Edge online TTS synthesis failed", t)
            Result.failure(t)
        }
    }

    private class EdgeAuthSkewException(message: String) : IllegalStateException(message)

    private suspend fun fetchOnce(text: String, voice: EdgeVoiceOption): ByteArray = withTimeout(EDGE_TIMEOUT_MS) {
        suspendCancellableCoroutine { cont ->
            val connectionId = UUID.randomUUID().toString().replace("-", "")
            val gec = EdgeGecTokenV2.generate()
            val url = HttpUrl.Builder()
                .scheme("https")
                .host(EDGE_BASE_HOST)
                .addPathSegments("consumer/speech/synthesize/readaloud/edge/v1")
                .addQueryParameter("TrustedClientToken", EDGE_TRUSTED_CLIENT_TOKEN)
                .addQueryParameter("ConnectionId", connectionId)
                .addQueryParameter("Sec-MS-GEC", gec)
                .addQueryParameter("Sec-MS-GEC-Version", EDGE_SEC_MS_GEC_VERSION)
                .build()

            val request = Request.Builder()
                .url(url)
                .header("Pragma", "no-cache")
                .header("Cache-Control", "no-cache")
                .header("Origin", "chrome-extension://jdiccldimpdaibmpdkjnbmckianbfold")
                .header("Sec-WebSocket-Version", "13")
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                        "(KHTML, like Gecko) Chrome/$EDGE_CHROMIUM_MAJOR_VERSION.0.0.0 " +
                        "Safari/537.36 Edg/$EDGE_CHROMIUM_MAJOR_VERSION.0.0.0"
                )
                .header("Accept-Language", "fa-IR,fa;q=0.9,en-US;q=0.8,en;q=0.7")
                .header("Cookie", "muid=${randomMuid()};")
                .build()

            val audioOut = ByteArrayOutputStream()
            val finished = java.util.concurrent.atomic.AtomicBoolean(false)

            val ws = httpClient.newWebSocket(request, object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    val ts = edgeDateString()
                    val configMsg = "X-Timestamp:$ts\r\n" +
                        "Content-Type:application/json; charset=utf-8\r\n" +
                        "Path:speech.config\r\n\r\n" +
                        "{\"context\":{\"synthesis\":{\"audio\":{\"metadataoptions\":{" +
                        "\"sentenceBoundaryEnabled\":\"false\",\"wordBoundaryEnabled\":\"false\"}," +
                        "\"outputFormat\":\"audio-24khz-48kbitrate-mono-mp3\"}}}}\r\n"
                    webSocket.send(configMsg)

                    val reqId = UUID.randomUUID().toString().replace("-", "")
                    val ssml = buildEdgeSsml(text, voice, ratePercent = 0)
                    val ssmlMsg = "X-RequestId:$reqId\r\n" +
                        "Content-Type:application/ssml+xml\r\n" +
                        "X-Timestamp:${ts}Z\r\n" +
                        "Path:ssml\r\n\r\n" +
                        ssml
                    webSocket.send(ssmlMsg)
                }

                override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                    val audio = parseEdgeAudioBinaryFrame(bytes.toByteArray())
                    if (audio != null) {
                        synchronized(audioOut) {
                            audioOut.write(audio)
                        }
                    }
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    if (text.contains("Path:turn.end", ignoreCase = true)) {
                        if (finished.compareAndSet(false, true)) {
                            val collected = synchronized(audioOut) { audioOut.toByteArray() }
                            webSocket.close(1000, "done")
                            if (cont.isActive) {
                                if (collected.isNotEmpty()) cont.resume(collected)
                                else cont.resumeWithException(IllegalStateException("پاسخ صوتی خالی از سرور دریافت شد."))
                            }
                        }
                    }
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    if (finished.compareAndSet(false, true)) {
                        val collected = synchronized(audioOut) { audioOut.toByteArray() }
                        webSocket.close(code, reason)
                        if (cont.isActive) {
                            if (collected.size > 100) cont.resume(collected)
                            else cont.resumeWithException(IllegalStateException("ارتباط صوتی پیش از پایان قطع شد."))
                        }
                    }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    if (finished.compareAndSet(false, true)) {
                        val code = response?.code
                        if (code == 403) {
                            val adjusted = EdgeGecTokenV2.adjustClockSkewFromDateHeader(response.header("Date"))
                            if (adjusted && cont.isActive) {
                                cont.resumeWithException(EdgeAuthSkewException("Clock skew adjusted on 403"))
                                return
                            }
                        }
                        if (cont.isActive) {
                            val msg = if (code != null) "خطای HTTP $code در سرویس خوانش آنلاین رایگان" else (t.localizedMessage ?: "خطا در اتصال به سرویس خوانش آنلاین رایگان")
                            cont.resumeWithException(IllegalStateException(msg, t))
                        }
                    }
                }
            })

            cont.invokeOnCancellation {
                finished.set(true)
                ws.cancel()
            }
        }
    }

    private fun cacheFile(text: String, voice: EdgeVoiceOption): File {
        val key = "${voice.shortName}|${text.trim()}"
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }.take(32)
        return File(cacheDir, "$hex.mp3")
    }

    private fun writeCached(text: String, voice: EdgeVoiceOption, bytes: ByteArray) {
        runCatching {
            val file = cacheFile(text, voice)
            file.writeBytes(bytes)
            val all = cacheDir.listFiles()?.sortedByDescending { it.lastModified() }.orEmpty()
            if (all.size > EDGE_MAX_CACHE_FILES) {
                all.drop(EDGE_MAX_CACHE_FILES).forEach { it.delete() }
            }
        }
    }
}
