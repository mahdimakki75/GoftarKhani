package com.example.core

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.util.TreeMap

data class ResolvedMessageIdentity(
    val sourceKey: String,
    val cid: String?,
    val canonicalUrl: String
)

/**
 * Enforces HTTPS-only requests strictly to rahbar.ir / www.rahbar.ir,
 * resolves relative links against the base URL, and derives stable message identities.
 */
object SafeUrlValidator {
    const val ARCHIVE_ENTRY_URL = "https://rahbar.ir/messages"
    const val CANONICAL_SOURCE_HOST = "rahbar.ir"
    private val ALLOWED_HOSTS = setOf("rahbar.ir", "www.rahbar.ir")

    private val trackingParams = setOf(
        "utm_source", "utm_medium", "utm_campaign", "utm_term", "utm_content", "fbclid", "gclid"
    )

    fun isAllowedHttpsUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val parsed = url.toHttpUrlOrNull() ?: return false
        return isAllowedHttpsUrl(parsed)
    }

    fun isAllowedHttpsUrl(httpUrl: HttpUrl): Boolean {
        if (!httpUrl.scheme.equals("https", ignoreCase = true)) return false
        if (httpUrl.username.isNotEmpty() || httpUrl.password.isNotEmpty()) return false
        val host = httpUrl.host.lowercase()
        if (host !in ALLOWED_HOSTS) return false
        if (httpUrl.port != 443) return false
        return true
    }

    /** Resolves a possibly relative link against a validated base URL and verifies HTTPS + host. */
    fun resolveAllowedUrl(baseUrl: String, href: String?): HttpUrl? {
        if (href.isNullOrBlank()) return null
        val trimmed = href.trim()
        if (trimmed.startsWith("javascript:", ignoreCase = true) ||
            trimmed.startsWith("mailto:", ignoreCase = true) ||
            trimmed.startsWith("tel:", ignoreCase = true) ||
            trimmed.startsWith("#")
        ) {
            return null
        }
        val base = baseUrl.toHttpUrlOrNull() ?: return null
        val resolved = base.resolve(trimmed) ?: return null
        // Allow upgrading http://rahbar.ir links found inside HTML ONLY to https://rahbar.ir
        val normalized = if (
            resolved.scheme.equals("http", ignoreCase = true) &&
            resolved.host.lowercase() in ALLOWED_HOSTS
        ) {
            resolved.newBuilder().scheme("https").port(443).build()
        } else {
            resolved
        }
        return normalized.takeIf { isAllowedHttpsUrl(it) }
    }

    /** Extracts a canonical identity key (`rahbar.ir:<cid>` or stable permalink) from a speech URL. */
    fun extractMessageIdentity(baseUrl: String, href: String?): ResolvedMessageIdentity? {
        val url = resolveAllowedUrl(baseUrl, href) ?: return null
        val rawCid = url.queryParameter("cid")?.trim()?.let { PersianDigits.toLatin(it) }
        val normalizedPath = url.encodedPath.ifBlank { "/" }

        if (!rawCid.isNullOrBlank() && rawCid.all { it.isDigit() }) {
            // Canonicalize speech URL with cid preserved
            val canonical = HttpUrl.Builder()
                .scheme("https")
                .host(CANONICAL_SOURCE_HOST)
                .encodedPath(normalizedPath)
                .addQueryParameter("cid", rawCid)
                .build()
                .toString()
            return ResolvedMessageIdentity(
                sourceKey = "$CANONICAL_SOURCE_HOST:$rawCid",
                cid = rawCid,
                canonicalUrl = canonical
            )
        }

        // Only accept permanent message-like paths when cid is absent (skip home/news/foreign pages)
        val pathLower = normalizedPath.lowercase()
        val isLikelyMessagePermalink = pathLower.contains("speech") ||
            pathLower.contains("messages/") ||
            pathLower.contains("message/")
        if (!isLikelyMessagePermalink) return null

        val sortedParams = TreeMap<String, MutableList<String>>()
        for (i in 0 until url.querySize) {
            val name = url.queryParameterName(i)
            if (name.lowercase() in trackingParams) continue
            val value = url.queryParameterValue(i) ?: ""
            sortedParams.getOrPut(name) { mutableListOf() }.add(value)
        }
        val builder = HttpUrl.Builder()
            .scheme("https")
            .host(CANONICAL_SOURCE_HOST)
            .encodedPath(normalizedPath.trimEnd('/').ifEmpty { "/" })
        for ((k, values) in sortedParams) {
            for (v in values.sorted()) {
                builder.addQueryParameter(k, v)
            }
        }
        val canonical = builder.build().toString()
        val permalinkKey = buildString {
            append(CANONICAL_SOURCE_HOST)
            append(":")
            append(normalizedPath.trimEnd('/'))
            if (sortedParams.isNotEmpty()) {
                append("?")
                append(sortedParams.entries.joinToString("&") { (k, vs) ->
                    vs.sorted().joinToString("&") { v -> "$k=$v" }
                })
            }
        }
        return ResolvedMessageIdentity(
            sourceKey = permalinkKey,
            cid = null,
            canonicalUrl = canonical
        )
    }

    /** True if URL belongs to the Persian public archive pagination / messages listing. */
    fun isArchiveListingUrl(url: HttpUrl): Boolean {
        if (!isAllowedHttpsUrl(url)) return false
        val path = url.encodedPath.trimEnd('/').lowercase()
        return path == "/messages" || path == "/fa/messages"
    }

    /** Excludes foreign language sections, news, tags, keywords, and unrelated paths. */
    fun isExcludedNonMessagePath(url: HttpUrl): Boolean {
        val path = url.encodedPath.lowercase()
        val excludedPrefixes = listOf(
            "/en", "/ar", "/ur", "/tr", "/fr", "/es", "/ru", "/az", "/id", "/hi",
            "/news", "/photo", "/video", "/audio", "/keyword", "/tag", "/search", "/print"
        )
        return excludedPrefixes.any { prefix -> path == prefix || path.startsWith("$prefix/") }
    }
}
