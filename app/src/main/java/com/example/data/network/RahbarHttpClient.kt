package com.example.data.network

import com.example.core.SafeUrlValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.cert.CertPathValidatorException
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException

sealed class NetworkFetchResult {
    data class Success(
        val finalUrl: String,
        val body: String,
        val etag: String?,
        val lastModified: String?
    ) : NetworkFetchResult()

    data class NotModified(
        val finalUrl: String,
        val etag: String?,
        val lastModified: String?
    ) : NetworkFetchResult()

    data class RateLimited(
        val statusCode: Int,
        val retryAfterSeconds: Long?,
        val userMessageFa: String
    ) : NetworkFetchResult()

    data class AccessDenied(
        val statusCode: Int,
        val userMessageFa: String
    ) : NetworkFetchResult()

    data class SecurityBlocked(
        val userMessageFa: String,
        val technicalDetail: String
    ) : NetworkFetchResult()

    data class Error(
        val userMessageFa: String,
        val technicalDetail: String,
        val isTransient: Boolean,
        val httpCode: Int? = null
    ) : NetworkFetchResult()
}

interface RahbarNetworkClient {
    suspend fun fetchPage(
        url: String,
        etag: String? = null,
        lastModified: String? = null
    ): NetworkFetchResult
}

/**
 * Direct HTTPS-only OkHttp client connecting strictly to rahbar.ir over the user's normal device network.
 * - No proxy, no relay, no fake headers, no custom TrustManager, no IP logging.
 * - Manually follows redirects while enforcing HTTPS and allowed host on EVERY hop.
 */
class DirectRahbarHttpClient(
    private val client: OkHttpClient = buildDefaultClient()
) : RahbarNetworkClient {

    override suspend fun fetchPage(
        url: String,
        etag: String?,
        lastModified: String?
    ): NetworkFetchResult = withContext(Dispatchers.IO) {
        var currentUrl = url
        var redirectsFollowed = 0
        val visited = mutableSetOf<String>()

        while (redirectsFollowed <= MAX_REDIRECTS) {
            val parsed = currentUrl.toHttpUrlOrNull()
            if (parsed == null || !SafeUrlValidator.isAllowedHttpsUrl(parsed)) {
                return@withContext NetworkFetchResult.SecurityBlocked(
                    userMessageFa = "نشانی مقصد خارج از میزبان مجاز یا فاقد اتصال امن HTTPS است.",
                    technicalDetail = "Blocked URL: $currentUrl"
                )
            }
            if (!visited.add(parsed.toString())) {
                return@withContext NetworkFetchResult.Error(
                    userMessageFa = "چرخهٔ تغییر مسیر غیرمنتظره در پاسخ سایت شناسایی شد.",
                    technicalDetail = "Redirect loop at $currentUrl",
                    isTransient = false
                )
            }

            val reqBuilder = Request.Builder()
                .url(parsed)
                .get()
                .header("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "fa,en;q=0.5")

            if (!etag.isNullOrBlank()) {
                reqBuilder.header("If-None-Match", etag)
            }
            if (!lastModified.isNullOrBlank()) {
                reqBuilder.header("If-Modified-Since", lastModified)
            }

            try {
                var redirectTarget: String? = null
                val responseResult = client.newCall(reqBuilder.build()).execute().use { response ->
                    val code = response.code

                    // Manual redirect check enforcing HTTPS & allowed host on every hop
                    if (code in listOf(301, 302, 303, 307, 308)) {
                        if (redirectsFollowed >= MAX_REDIRECTS) {
                            return@use NetworkFetchResult.Error(
                                userMessageFa = "تعداد تغییر مسیرهای سایت بیش از حد مجاز بود.",
                                technicalDetail = "Too many redirects from $url",
                                isTransient = false,
                                httpCode = code
                            )
                        }
                        val location = response.header("Location")
                        val nextUrl = SafeUrlValidator.resolveAllowedUrl(parsed.toString(), location)
                        if (nextUrl == null) {
                            return@use NetworkFetchResult.SecurityBlocked(
                                userMessageFa = "تغییر مسیر سایت به نشانی نامعتبر یا غیرامن مسدود شد.",
                                technicalDetail = "Blocked redirect from $parsed to $location"
                            )
                        }
                        redirectTarget = nextUrl.toString()
                        return@use null
                    }

                    val respEtag = response.header("ETag")
                    val respLastMod = response.header("Last-Modified")

                    if (code == 304) {
                        return@withContext NetworkFetchResult.NotModified(
                            finalUrl = parsed.toString(),
                            etag = respEtag ?: etag,
                            lastModified = respLastMod ?: lastModified
                        )
                    }

                    if (code == 429) {
                        val retryAfter = parseRetryAfterSeconds(response.header("Retry-After"))
                        return@withContext NetworkFetchResult.RateLimited(
                            statusCode = code,
                            retryAfterSeconds = retryAfter,
                            userMessageFa = "درخواست‌ها موقتاً از سوی سایت محدود شده‌اند (خطای ۴۲۹). کمی بعد دوباره تلاش می‌شود."
                        )
                    }

                    if (code == 401 || code == 403) {
                        return@withContext NetworkFetchResult.AccessDenied(
                            statusCode = code,
                            userMessageFa = "دسترسی به صفحه توسط سایت منبع محدود یا منع شده است (خطای $code)."
                        )
                    }

                    if (code == 404) {
                        return@withContext NetworkFetchResult.Error(
                            userMessageFa = "صفحهٔ مورد نظر در سایت منبع یافت نشد (۴۰۴).",
                            technicalDetail = "HTTP 404 for $parsed",
                            isTransient = false,
                            httpCode = code
                        )
                    }

                    if (code in 500..599) {
                        val retryAfter = parseRetryAfterSeconds(response.header("Retry-After"))
                        return@withContext if (retryAfter != null && code == 503) {
                            NetworkFetchResult.RateLimited(
                                statusCode = code,
                                retryAfterSeconds = retryAfter,
                                userMessageFa = "سایت منبع موقتاً در دسترس نیست (۵۰۳). کمی بعد دوباره تلاش می‌شود."
                            )
                        } else {
                            NetworkFetchResult.Error(
                                userMessageFa = "سایت منبع با خطای موقت سرور مواجه شد ($code).",
                                technicalDetail = "HTTP $code for $parsed",
                                isTransient = true,
                                httpCode = code
                            )
                        }
                    }

                    if (!response.isSuccessful) {
                        return@withContext NetworkFetchResult.Error(
                            userMessageFa = "پاسخ غیرمنتظره از سایت دریافت شد (کد $code).",
                            technicalDetail = "HTTP $code for $parsed",
                            isTransient = false,
                            httpCode = code
                        )
                    }

                    val contentType = response.header("Content-Type").orEmpty().lowercase()
                    if (contentType.isNotEmpty() &&
                        !contentType.contains("html") &&
                        !contentType.contains("xhtml") &&
                        !contentType.contains("text/plain")
                    ) {
                        return@withContext NetworkFetchResult.Error(
                            userMessageFa = "قالب پاسخ سایت HTML معتبر نیست.",
                            technicalDetail = "Unexpected Content-Type: $contentType",
                            isTransient = false,
                            httpCode = code
                        )
                    }

                    val bodyString = response.body?.string().orEmpty()
                    NetworkFetchResult.Success(
                        finalUrl = parsed.toString(),
                        body = bodyString,
                        etag = respEtag,
                        lastModified = respLastMod
                    )
                }
                if (responseResult != null) {
                    return@withContext responseResult
                }
                if (redirectTarget != null) {
                    currentUrl = redirectTarget!!
                    redirectsFollowed++
                }
            } catch (e: SSLHandshakeException) {
                return@withContext NetworkFetchResult.SecurityBlocked(
                    userMessageFa = "اعتبار گواهی امنیتی سایت تأیید نشد. اتصال متوقف شد.",
                    technicalDetail = e.message ?: "SSLHandshakeException"
                )
            } catch (e: SSLException) {
                val isCert = e.cause is CertPathValidatorException
                return@withContext if (isCert) {
                    NetworkFetchResult.SecurityBlocked(
                        userMessageFa = "گواهی امنیتی HTTPS نامعتبر است. اتصال متوقف شد.",
                        technicalDetail = e.message ?: "CertPathValidatorException"
                    )
                } else {
                    NetworkFetchResult.Error(
                        userMessageFa = "خطا در برقراری ارتباط امن HTTPS با سایت منبع.",
                        technicalDetail = e.message ?: "SSLException",
                        isTransient = true
                    )
                }
            } catch (e: UnknownHostException) {
                return@withContext NetworkFetchResult.Error(
                    userMessageFa = "دسترسی به نشانی rahbar.ir امکان‌پذیر نیست. اتصال اینترنت را بررسی کنید.",
                    technicalDetail = "UnknownHostException: ${e.message}",
                    isTransient = true
                )
            } catch (e: SocketTimeoutException) {
                return@withContext NetworkFetchResult.Error(
                    userMessageFa = "مهلت انتظار برای پاسخ از سایت تمام شد.",
                    technicalDetail = "SocketTimeoutException: ${e.message}",
                    isTransient = true
                )
            } catch (e: ConnectException) {
                return@withContext NetworkFetchResult.Error(
                    userMessageFa = "اتصال مستقیم به سایت منبع برقرار نشد.",
                    technicalDetail = "ConnectException: ${e.message}",
                    isTransient = true
                )
            } catch (e: IOException) {
                return@withContext NetworkFetchResult.Error(
                    userMessageFa = "اختلال در ارتباط شبکه هنگام دریافت اطلاعات.",
                    technicalDetail = e.message ?: "IOException",
                    isTransient = true
                )
            }
        }
        return@withContext NetworkFetchResult.Error(
            userMessageFa = "تعداد تغییر مسیرهای سایت بیش از حد مجاز بود.",
            technicalDetail = "Exceeded max redirects from $url",
            isTransient = false
        )
    }

    companion object {
        private const val MAX_REDIRECTS = 5

        fun buildDefaultClient(): OkHttpClient = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .callTimeout(35, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build()

        internal fun parseRetryAfterSeconds(header: String?): Long? {
            if (header.isNullOrBlank()) return null
            val trimmed = header.trim()
            trimmed.toLongOrNull()?.let { return it.coerceIn(1L, 3600L) }
            return try {
                val format = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US)
                val targetMs = format.parse(trimmed)?.time ?: return null
                val deltaSec = ((targetMs - System.currentTimeMillis()) / 1000L)
                deltaSec.coerceIn(1L, 3600L)
            } catch (_: Exception) {
                null
            }
        }
    }
}
