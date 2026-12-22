package com.example.core

/**
 * Normalizes Persian/Arabic text strictly for offline search matching.
 * NEVER use this output to overwrite original message text, copied text, or highlight offsets.
 */
object PersianTextNormalizer {
    private val diacriticsAndTatweel = Regex("""[\u064B-\u065F\u0670\u06D6-\u06ED\u0640]""")
    private val invisibleMarks = Regex("""[\u200B\u200D\u200E\u200F\u202A-\u202E\uFEFF]""")
    private val whitespaceCollapse = Regex("""\s+""")

    fun normalizeForSearch(input: String?): String {
        if (input.isNullOrBlank()) return ""
        val digitsLatin = PersianDigits.toLatin(input)
        val noDiacritics = diacriticsAndTatweel.replace(digitsLatin, "")
        val noInvisible = invisibleMarks.replace(noDiacritics, "")
        val sb = StringBuilder(noInvisible.length)
        for (ch in noInvisible) {
            when (ch) {
                'ي', 'ى', 'ئ' -> sb.append('ی')
                'ك', 'ڪ' -> sb.append('ک')
                'ة', 'ۀ' -> sb.append('ه')
                'أ', 'إ', 'آ', 'ٱ' -> sb.append('ا')
                'ؤ' -> sb.append('و')
                '\u200c' -> sb.append(' ') // treat ZWNJ as space for flexible search matching
                '\u00a0' -> sb.append(' ')
                else -> sb.append(ch.lowercaseChar())
            }
        }
        return whitespaceCollapse.replace(sb.toString(), " ").trim()
    }

    /** Builds a combined searchable blob from message fields. */
    fun buildMessageSearchIndex(
        preTitle: String?,
        title: String,
        lead: String?,
        body: String?
    ): String = listOfNotNull(preTitle, title, lead, body)
        .filter { it.isNotBlank() }
        .joinToString("\n") { normalizeForSearch(it) }

    /**
     * Finds a snippet in the ORIGINAL untouched text matching the normalized query.
     * Falls back cleanly to null if the query isn't found inside this specific text.
     */
    fun extractSnippet(originalText: String?, query: String, radiusChars: Int = 58): String? {
        if (originalText.isNullOrBlank()) return null
        val normQuery = normalizeForSearch(query)
        if (normQuery.isBlank()) return null

        // Build index map from normalized char index -> original char index
        val normBuilder = StringBuilder(originalText.length)
        val normToOrig = IntArray(originalText.length + 1)
        var prevWasSpace = true
        for (i in originalText.indices) {
            val ch = originalText[i]
            if (diacriticsAndTatweel.matches(ch.toString()) || invisibleMarks.matches(ch.toString())) {
                continue
            }
            val mapped: Char? = when (ch) {
                in '۰'..'۹' -> (ch - '۰' + '0'.code).toChar()
                in '٠'..'٩' -> (ch - '٠' + '0'.code).toChar()
                'ي', 'ى', 'ئ' -> 'ی'
                'ك', 'ڪ' -> 'ک'
                'ة', 'ۀ' -> 'ه'
                'أ', 'إ', 'آ', 'ٱ' -> 'ا'
                'ؤ' -> 'و'
                '\u200c', '\u00a0', '\n', '\r', '\t', ' ' -> ' '
                else -> ch.lowercaseChar()
            }
            if (mapped == ' ') {
                if (!prevWasSpace) {
                    normToOrig[normBuilder.length] = i
                    normBuilder.append(' ')
                    prevWasSpace = true
                }
            } else if (mapped != null) {
                normToOrig[normBuilder.length] = i
                normBuilder.append(mapped)
                prevWasSpace = false
            }
        }
        val normText = normBuilder.toString().trimEnd()
        val matchIdx = normText.indexOf(normQuery)
        if (matchIdx < 0) return null
        val matchEndNorm = (matchIdx + normQuery.length).coerceAtMost(normText.length)
        val origStart = normToOrig[matchIdx].coerceIn(0, originalText.length)
        val origEnd = if (matchEndNorm < normBuilder.length) {
            normToOrig[matchEndNorm].coerceIn(origStart, originalText.length)
        } else {
            originalText.length
        }

        val snippetStart = (origStart - radiusChars).coerceAtLeast(0)
        val snippetEnd = (origEnd + radiusChars).coerceAtMost(originalText.length)
        val prefix = if (snippetStart > 0) "…" else ""
        val suffix = if (snippetEnd < originalText.length) "…" else ""
        val rawSnippet = originalText.substring(snippetStart, snippetEnd)
            .replace(Regex("""\s*\n\s*"""), " ")
            .trim()
        return "$prefix$rawSnippet$suffix"
    }

    /** Finds the approximate offset of the first normalized match inside originalText for reader jump. */
    fun findFirstMatchOffset(originalText: String?, query: String): Int? =
        findFirstMatchRange(originalText, query)?.first

    /** Finds the exact original character range [start, endExclusive) for the first normalized match. */
    fun findFirstMatchRange(originalText: String?, query: String): IntRange? {
        if (originalText.isNullOrBlank()) return null
        val normQuery = normalizeForSearch(query)
        if (normQuery.isBlank()) return null

        val normBuilder = StringBuilder(originalText.length)
        val normToOrig = IntArray(originalText.length + 1)
        var prevWasSpace = true
        for (i in originalText.indices) {
            val ch = originalText[i]
            if (diacriticsAndTatweel.matches(ch.toString()) || invisibleMarks.matches(ch.toString())) {
                continue
            }
            val mapped: Char = when (ch) {
                in '۰'..'۹' -> (ch - '۰' + '0'.code).toChar()
                in '٠'..'٩' -> (ch - '٠' + '0'.code).toChar()
                'ي', 'ى', 'ئ' -> 'ی'
                'ك', 'ڪ' -> 'ک'
                'ة', 'ۀ' -> 'ه'
                'أ', 'إ', 'آ', 'ٱ' -> 'ا'
                'ؤ' -> 'و'
                '\u200c', '\u00a0', '\n', '\r', '\t', ' ' -> ' '
                else -> ch.lowercaseChar()
            }
            if (mapped == ' ') {
                if (!prevWasSpace) {
                    normToOrig[normBuilder.length] = i
                    normBuilder.append(' ')
                    prevWasSpace = true
                }
            } else {
                normToOrig[normBuilder.length] = i
                normBuilder.append(mapped)
                prevWasSpace = false
            }
        }
        val normText = normBuilder.toString()
        val matchIdx = normText.indexOf(normQuery)
        if (matchIdx >= 0) {
            val startOrig = normToOrig[matchIdx].coerceIn(0, originalText.length)
            val endNormIdx = (matchIdx + normQuery.length).coerceAtMost(normText.length)
            val endOrig = if (endNormIdx < normBuilder.length) {
                normToOrig[endNormIdx].coerceIn(startOrig, originalText.length)
            } else {
                originalText.length
            }
            return if (endOrig > startOrig) startOrig until endOrig else null
        }

        // Fallback for Persian half-space/attached typing differences (e.g. "همکاری" vs "هم\u200cکاری")
        val compactQuery = normQuery.replace(" ", "")
        if (compactQuery.length < 2) return null
        val compactBuilder = StringBuilder(normText.length)
        val compactToOrig = IntArray(normText.length + 1)
        for (i in normText.indices) {
            val ch = normText[i]
            if (ch != ' ') {
                compactToOrig[compactBuilder.length] = normToOrig[i]
                compactBuilder.append(ch)
            }
        }
        val compactIdx = compactBuilder.indexOf(compactQuery)
        if (compactIdx < 0) return null
        val startOrig = compactToOrig[compactIdx].coerceIn(0, originalText.length)
        val endCompactIdx = (compactIdx + compactQuery.length).coerceAtMost(compactBuilder.length)
        var endOrig = if (endCompactIdx < compactBuilder.length) {
            compactToOrig[endCompactIdx].coerceIn(startOrig, originalText.length)
        } else {
            originalText.length
        }
        while (endOrig > startOrig && (originalText[endOrig - 1].isWhitespace() || originalText[endOrig - 1] == '\u200c')) {
            endOrig--
        }
        return if (endOrig > startOrig) startOrig until endOrig else null
    }
}
