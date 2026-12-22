package com.example.data.network

import com.example.core.JalaliCalendar
import com.example.core.JalaliDate
import com.example.core.SafeUrlValidator
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

data class ParsedArchiveItem(
    val sourceKey: String,
    val cid: String?,
    val canonicalUrl: String,
    val preTitle: String?,
    val title: String,
    val jalaliDate: JalaliDate?,
    val rawDateText: String?,
    val listOrderIndex: Int
)

sealed class ArchiveParseResult {
    data class Success(
        val items: List<ParsedArchiveItem>,
        val nextPageUrls: List<String>,
        val skippedInvalidItems: Int
    ) : ArchiveParseResult()

    data class InvalidStructure(
        val userMessageFa: String,
        val technicalDetail: String
    ) : ArchiveParseResult()
}

data class ParsedMessageDetail(
    val preTitle: String?,
    val title: String,
    val lead: String?,
    val bodyText: String,
    val jalaliDate: JalaliDate?,
    val rawDateText: String?
)

sealed class DetailParseResult {
    data class Success(val detail: ParsedMessageDetail) : DetailParseResult()

    data class IncompleteBody(
        val title: String?,
        val preTitle: String?,
        val lead: String?,
        val userMessageFa: String
    ) : DetailParseResult()

    data class InvalidStructure(
        val userMessageFa: String,
        val technicalDetail: String
    ) : DetailParseResult()
}

/**
 * Independent Jsoup HTML parser for https://rahbar.ir/messages and speech detail pages.
 * Uses DOM selectors strictly (never regex over whole HTML).
 * Preserves Persian prose, diacritics, ZWNJ, Quranic verses, paragraphs, and signatures verbatim.
 */
object RahbarHtmlParser {
    private const val MIN_VALID_BODY_CHARS = 10

    private val blockTags = setOf(
        "p", "div", "section", "article", "blockquote", "header", "footer",
        "h1", "h2", "h3", "h4", "h5", "h6", "li", "tr", "hr"
    )
    private val removableTags = setOf(
        "script", "style", "noscript", "iframe", "object", "embed",
        "button", "input", "select", "textarea", "form", "svg", "nav"
    )
    private val removableClassKeywords = listOf(
        "print-btn", "btn-print", "share", "toolbar", "social", "related",
        "keyword", "breadcrumb", "noprint", "no-print", "d-print-none"
    )

    fun parseArchivePage(
        html: String,
        pageUrl: String = SafeUrlValidator.ARCHIVE_ENTRY_URL,
        startingIndex: Int = 0
    ): ArchiveParseResult {
        if (html.isBlank()) {
            return ArchiveParseResult.InvalidStructure(
                userMessageFa = "پاسخ دریافتی از فهرست پیام‌ها خالی بود.",
                technicalDetail = "Empty HTML body for $pageUrl"
            )
        }

        val doc = Jsoup.parse(html, pageUrl)
        val rows = doc.select(".archive-news-item").ifEmpty {
            doc.select(".news-list-item, .archive-item, article:has(a[href*=\"speech\"])")
        }
        if (rows.isEmpty()) {
            return ArchiveParseResult.InvalidStructure(
                userMessageFa = "ساختار فهرست پیام‌ها در پاسخ سایت یافت نشد؛ آرشیو محلی بدون تغییر باقی ماند.",
                technicalDetail = "Selector '.archive-news-item' returned 0 elements on $pageUrl"
            )
        }

        val parsedItems = mutableListOf<ParsedArchiveItem>()
        val seenKeysInPage = mutableSetOf<String>()
        var skipped = 0
        var orderCounter = startingIndex

        for (row in rows) {
            val anchor = row.selectFirst("a[href*=\"speech?cid=\"]")
                ?: row.selectFirst("a[href*=\"speech\"]")
                ?: row.selectFirst("a[href]")

            val href = anchor?.attr("href")
            if (href.isNullOrBlank()) {
                skipped++
                continue
            }

            val resolvedUrl = SafeUrlValidator.resolveAllowedUrl(pageUrl, href)
            if (resolvedUrl == null || SafeUrlValidator.isExcludedNonMessagePath(resolvedUrl)) {
                skipped++
                continue
            }

            val identity = SafeUrlValidator.extractMessageIdentity(pageUrl, href)
            if (identity == null) {
                skipped++
                continue
            }

            if (!seenKeysInPage.add(identity.sourceKey)) {
                continue
            }

            val rawTitle = row.selectFirst(".archive-news-item-title, .title, h2, h3")?.text()?.cleanInlineText()
                ?.takeIf { it.isNotBlank() }
                ?: anchor.text().cleanInlineText().takeIf { it.isNotBlank() }

            if (rawTitle.isNullOrBlank()) {
                skipped++
                continue
            }

            val rawPreTitle = row.selectFirst(".archive-news-item-pre-title, .pre-title, .rotitr")
                ?.text()
                ?.cleanInlineText()
                ?.takeIf { it.isNotBlank() && it != rawTitle }

            // Strictly use publication date inside THIS row (never month headers above the list or title year!)
            val rawDate = row.selectFirst(".archive-news-item-create-date, .date, time")
                ?.text()
                ?.cleanInlineText()
                ?.takeIf { it.isNotBlank() }

            val parsedDate = JalaliCalendar.parse(rawDate)

            parsedItems.add(
                ParsedArchiveItem(
                    sourceKey = identity.sourceKey,
                    cid = identity.cid,
                    canonicalUrl = identity.canonicalUrl,
                    preTitle = rawPreTitle,
                    title = rawTitle,
                    jalaliDate = parsedDate,
                    rawDateText = rawDate,
                    listOrderIndex = orderCounter++
                )
            )
        }

        if (parsedItems.isEmpty()) {
            return ArchiveParseResult.InvalidStructure(
                userMessageFa = "هیچ پیوند معتبری برای پیام‌ها در ساختار صفحه شناسایی نشد.",
                technicalDetail = "Found ${rows.size} rows but 0 valid message links on $pageUrl"
            )
        }

        val nextPageUrls = extractPaginationLinks(doc, pageUrl)
        return ArchiveParseResult.Success(
            items = parsedItems,
            nextPageUrls = nextPageUrls,
            skippedInvalidItems = skipped
        )
    }

    /** Discovers genuine same-host archive pagination links (next / load more) without guessing URLs. */
    private fun extractPaginationLinks(doc: org.jsoup.nodes.Document, pageUrl: String): List<String> {
        val candidates = linkedSetOf<String>()
        val selectors = listOf(
            "a[rel=next]",
            ".pagination a[href]",
            ".pager a[href]",
            "a.load-more[href]",
            "a.next[href]",
            ".archive-pagination a[href]",
            "a[href*=\"/messages?\"]"
        )
        for (sel in selectors) {
            for (el in doc.select(sel)) {
                val href = el.attr("href")
                val resolved = SafeUrlValidator.resolveAllowedUrl(pageUrl, href) ?: continue
                if (SafeUrlValidator.isArchiveListingUrl(resolved) && resolved.toString() != pageUrl) {
                    candidates.add(resolved.toString())
                }
            }
        }
        // Also check plain links clearly labeled «بعدی» or «نمایش بیشتر» targeting /messages
        for (el in doc.select("a[href]")) {
            val label = el.text().trim()
            if (label.contains("نمایش بیشتر") || label == "بعدی" || label.contains("صفحه بعد")) {
                val resolved = SafeUrlValidator.resolveAllowedUrl(pageUrl, el.attr("href")) ?: continue
                if (SafeUrlValidator.isArchiveListingUrl(resolved) && resolved.toString() != pageUrl) {
                    candidates.add(resolved.toString())
                }
            }
        }
        return candidates.toList()
    }

    fun parseDetailPage(
        html: String,
        pageUrl: String,
        fallbackTitle: String? = null
    ): DetailParseResult {
        if (html.isBlank()) {
            return DetailParseResult.InvalidStructure(
                userMessageFa = "صفحهٔ متن پیام خالی دریافت شد.",
                technicalDetail = "Empty HTML body for $pageUrl"
            )
        }

        val doc = Jsoup.parse(html, pageUrl)

        // First scope strictly to primary content containers (never dump the whole HTML page!)
        val scope: Element = doc.selectFirst(".content-printable")
            ?: doc.selectFirst(".text-view-page")
            ?: doc.selectFirst(".speech-content, .content-view, article.content, main article")
            ?: return DetailParseResult.InvalidStructure(
                userMessageFa = "قالب اصلی متن در این صفحه شناسایی نشد.",
                technicalDetail = "Primary detail container not found on $pageUrl"
            )

        // Work on a clone so we can strip scripts/buttons safely without mutating the doc
        val cleanScope = scope.clone()
        stripNonContentElements(cleanScope)

        val titleSelectors = listOf(
            "h1.nopic-top-title",
            ".nopic-top-title",
            "h1",
            ".content-view-title",
            ".content-title",
            ".speech-title",
            ".page-title",
            ".news-title",
            ".article-title",
            "h2.content-title",
            "h2.title",
            "h3.title",
            "h2"
        )
        val rawPageTitle = titleSelectors.firstNotNullOfOrNull { sel ->
            cleanScope.selectFirst(sel)?.text()?.cleanInlineText()?.takeIf { it.isNotBlank() }
        } ?: titleSelectors.firstNotNullOfOrNull { sel ->
            doc.selectFirst(sel)?.text()?.cleanInlineText()?.takeIf { it.isNotBlank() }
        } ?: doc.selectFirst("meta[property=og:title]")?.attr("content")?.cleanInlineText()
            ?.takeIf { it.isNotBlank() }
        ?: doc.title().cleanInlineText()
            .substringBefore(" | ")
            .substringBefore(" - ")
            .trim()
            .takeIf { it.length >= 4 }

        val title = rawPageTitle ?: fallbackTitle?.cleanInlineText()?.takeIf { it.isNotBlank() }

        val preTitle = cleanScope.selectFirst(".nopic-top-pretitle, .content-pretitle, .rotitr")
            ?.text()?.cleanInlineText()?.takeIf { it.isNotBlank() && it != title }
            ?: doc.selectFirst(".nopic-top-pretitle, .content-pretitle, .rotitr")
                ?.text()?.cleanInlineText()?.takeIf { it.isNotBlank() && it != title }

        val rawDate = cleanScope.selectFirst(".nopic-content-date, .content-date, time")
            ?.text()?.cleanInlineText()?.takeIf { it.isNotBlank() }
        val parsedDate = JalaliCalendar.parse(rawDate)

        // NEVER fabricate a lead from the first sentence of the body!
        val leadElement = cleanScope.selectFirst(".content-view-lead, .content-lead")
        val lead = leadElement?.let { extractStructuredText(it) }?.takeIf { it.isNotBlank() }

        val bodyElement = cleanScope.selectFirst(".content-view-text")
            ?: cleanScope.selectFirst(".content-body, .speech-body, .news-body, .article-body, .item-body, .body-text")
        if (bodyElement == null) {
            return if (!title.isNullOrBlank() || !lead.isNullOrBlank()) {
                DetailParseResult.IncompleteBody(
                    title = title,
                    preTitle = preTitle,
                    lead = lead,
                    userMessageFa = "در این صفحه فقط عنوان یا مقدمه یافت شد و متن اصلی کامل نیست."
                )
            } else {
                DetailParseResult.InvalidStructure(
                    userMessageFa = "بخش متن اصلی پیام (.content-view-text) در صفحه یافت نشد.",
                    technicalDetail = "Missing body container inside scope on $pageUrl"
                )
            }
        }

        val bodyText = extractStructuredText(bodyElement)
        if (bodyText.replace(Regex("""\s+"""), "").length < MIN_VALID_BODY_CHARS) {
            return DetailParseResult.IncompleteBody(
                title = title,
                preTitle = preTitle,
                lead = lead,
                userMessageFa = "متن استخراج‌شده کوتاه یا ناقص است و به عنوان ذخیرهٔ کامل ثبت نشد."
            )
        }

        if (title.isNullOrBlank()) {
            return DetailParseResult.InvalidStructure(
                userMessageFa = "عنوان اصلی پیام در صفحهٔ جزئیات یافت نشد.",
                technicalDetail = "Missing title inside scope/doc/fallback on $pageUrl"
            )
        }

        return DetailParseResult.Success(
            ParsedMessageDetail(
                preTitle = preTitle,
                title = title,
                lead = lead,
                bodyText = bodyText,
                jalaliDate = parsedDate,
                rawDateText = rawDate
            )
        )
    }

    private fun stripNonContentElements(root: Element) {
        val toRemove = mutableListOf<Element>()
        for (el in root.allElements) {
            if (el === root) continue
            val tag = el.tagName().lowercase()
            if (tag in removableTags) {
                toRemove.add(el)
                continue
            }
            val cls = el.className().lowercase()
            if (removableClassKeywords.any { kw -> cls.contains(kw) }) {
                toRemove.add(el)
                continue
            }
            val styleAttr = el.attr("style").lowercase().replace(" ", "")
            if (styleAttr.contains("display:none")) {
                toRemove.add(el)
            }
        }
        for (el in toRemove) {
            if (el.parent() != null) {
                el.remove()
            }
        }
    }

    /**
     * Walks DOM nodes converting block tags and `<br>` into readable paragraph breaks
     * while preserving exact Persian characters, ZWNJ (`\u200c`), diacritics, Quranic verses,
     * punctuation, signatures, and meaningful blank lines.
     */
    internal fun extractStructuredText(container: Element): String {
        val out = StringBuilder()
        appendNode(container, out)
        // Normalize CRLF -> LF, trim trailing horizontal whitespace on each line,
        // collapse 3+ consecutive newlines down to 2 (preserving meaningful blank line separators).
        val lines = out.toString()
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .split("\n")
            .map { line -> line.replace('\u00a0', ' ').replace(Regex("""[ \t]+$"""), "").replace(Regex("""^[ \t]+"""), "") }

        val normalizedParagraphs = StringBuilder()
        var blankRun = 0
        var hasStarted = false
        for (line in lines) {
            if (line.isBlank()) {
                if (hasStarted) blankRun++
            } else {
                if (hasStarted) {
                    if (blankRun >= 1) {
                        normalizedParagraphs.append("\n\n")
                    } else {
                        normalizedParagraphs.append("\n")
                    }
                }
                normalizedParagraphs.append(line)
                hasStarted = true
                blankRun = 0
            }
        }
        return normalizedParagraphs.toString().trim()
    }

    private fun appendNode(node: Node, out: StringBuilder) {
        when (node) {
            is TextNode -> {
                // Keep exact characters including ZWNJ, diacritics, punctuation; collapse only HTML source newlines/tabs
                val raw = node.wholeText
                    .replace('\r', ' ')
                    .replace('\n', ' ')
                    .replace('\t', ' ')
                if (raw.isNotEmpty()) {
                    // Collapse accidental runs of ASCII spaces without touching ZWNJ or Persian glyphs
                    val collapsed = raw.replace(Regex(""" {2,}"""), " ")
                    out.append(collapsed)
                }
            }
            is Element -> {
                val tag = node.tagName().lowercase()
                if (tag in removableTags) return
                if (tag == "br") {
                    out.append("\n")
                    return
                }
                val isBlock = tag in blockTags
                if (isBlock && out.isNotEmpty() && !out.endsWith("\n\n")) {
                    if (out.endsWith("\n")) {
                        out.append("\n")
                    } else {
                        out.append("\n\n")
                    }
                }
                if (tag == "li") {
                    out.append("• ")
                }
                for (child in node.childNodes()) {
                    appendNode(child, out)
                }
                if (isBlock && out.isNotEmpty() && !out.endsWith("\n\n")) {
                    if (out.endsWith("\n")) {
                        out.append("\n")
                    } else {
                        out.append("\n\n")
                    }
                }
            }
        }
    }

    private fun String.cleanInlineText(): String =
        this.replace('\u00a0', ' ').replace(Regex("""\s+"""), " ").trim()
}
