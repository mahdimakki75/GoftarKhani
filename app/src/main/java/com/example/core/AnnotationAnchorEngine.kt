package com.example.core

import com.example.data.db.AnchorStatus

data class AnchorContext(
    val prefixContext: String,
    val suffixContext: String
)

data class RelocationResult(
    val status: AnchorStatus,
    val startOffset: Int,
    val endOffset: Int
)

/**
 * Computes surrounding word context and deterministically relocates highlights/notes
 * across text revisions WITHOUT using pixel coordinates or silently snapping ambiguous matches.
 */
object AnnotationAnchorEngine {
    private const val CONTEXT_WORD_COUNT = 5
    private const val MAX_CONTEXT_CHARS = 80

    fun extractContext(text: String, startOffset: Int, endOffset: Int): AnchorContext {
        val safeStart = startOffset.coerceIn(0, text.length)
        val safeEnd = endOffset.coerceIn(safeStart, text.length)

        val rawPrefix = text.substring(0, safeStart).takeLast(MAX_CONTEXT_CHARS)
        val rawSuffix = text.substring(safeEnd, text.length).take(MAX_CONTEXT_CHARS)

        val prefixWords = rawPrefix
            .trimEnd()
            .split(Regex("""\s+"""))
            .filter { it.isNotBlank() }
            .takeLast(CONTEXT_WORD_COUNT)
            .joinToString(" ")

        val suffixWords = rawSuffix
            .trimStart()
            .split(Regex("""\s+"""))
            .filter { it.isNotBlank() }
            .take(CONTEXT_WORD_COUNT)
            .joinToString(" ")

        return AnchorContext(prefixContext = prefixWords, suffixContext = suffixWords)
    }

    /**
     * Attempts to anchor an existing quote onto a revised version of the text.
     * - Exact offset still matching quote -> EXACT
     * - Single unambiguous occurrence -> RELOCATED
     * - Multiple occurrences: only RELOCATED when prefix/suffix context clearly singles out ONE match
     * - Otherwise (missing or ambiguous) -> NEEDS_REVIEW (preserving old quote & note safely!)
     */
    fun relocate(
        newText: String,
        oldStartOffset: Int,
        oldEndOffset: Int,
        selectedQuote: String,
        prefixContext: String,
        suffixContext: String
    ): RelocationResult {
        if (selectedQuote.isEmpty() || newText.isEmpty()) {
            return RelocationResult(AnchorStatus.NEEDS_REVIEW, oldStartOffset, oldEndOffset)
        }

        // 1. Check original offset first
        if (oldStartOffset >= 0 &&
            oldEndOffset <= newText.length &&
            oldStartOffset < oldEndOffset &&
            newText.substring(oldStartOffset, oldEndOffset) == selectedQuote
        ) {
            return RelocationResult(AnchorStatus.EXACT, oldStartOffset, oldEndOffset)
        }

        // 2. Find all exact occurrences in newText
        val occurrences = mutableListOf<Int>()
        var searchFrom = 0
        while (searchFrom <= newText.length - selectedQuote.length) {
            val found = newText.indexOf(selectedQuote, startIndex = searchFrom)
            if (found < 0) break
            occurrences.add(found)
            searchFrom = found + 1
        }

        if (occurrences.isEmpty()) {
            return RelocationResult(AnchorStatus.NEEDS_REVIEW, oldStartOffset, oldEndOffset)
        }

        if (occurrences.size == 1) {
            val idx = occurrences.first()
            return RelocationResult(
                status = AnchorStatus.RELOCATED,
                startOffset = idx,
                endOffset = idx + selectedQuote.length
            )
        }

        // 3. Multiple occurrences -> require strong, unambiguous context match!
        val normOldPrefix = normalizeForContextScore(prefixContext)
        val normOldSuffix = normalizeForContextScore(suffixContext)

        if (normOldPrefix.isEmpty() && normOldSuffix.isEmpty()) {
            return RelocationResult(AnchorStatus.NEEDS_REVIEW, oldStartOffset, oldEndOffset)
        }

        data class ScoredCandidate(val start: Int, val score: Int)
        val scored = occurrences.map { idx ->
            val candidateCtx = extractContext(newText, idx, idx + selectedQuote.length)
            val pScore = computeDirectionalScore(
                oldTokens = normOldPrefix,
                newTokens = normalizeForContextScore(candidateCtx.prefixContext),
                fromEnd = true
            )
            val sScore = computeDirectionalScore(
                oldTokens = normOldSuffix,
                newTokens = normalizeForContextScore(candidateCtx.suffixContext),
                fromEnd = false
            )
            ScoredCandidate(idx, pScore + sScore)
        }.sortedByDescending { it.score }

        val best = scored[0]
        val runnerUp = scored[1]

        // Must have meaningful context agreement (at least 2 matching tokens) AND clearly beat runner-up
        return if (best.score >= 2 && best.score >= runnerUp.score + 2) {
            RelocationResult(
                status = AnchorStatus.RELOCATED,
                startOffset = best.start,
                endOffset = best.start + selectedQuote.length
            )
        } else {
            RelocationResult(AnchorStatus.NEEDS_REVIEW, oldStartOffset, oldEndOffset)
        }
    }

    private fun normalizeForContextScore(text: String): List<String> =
        text.trim()
            .split(Regex("""\s+"""))
            .map { it.trim('.', '،', '؛', ':', '!', '؟', '«', '»', '"', '\'', '(', ')') }
            .filter { it.isNotEmpty() }

    private fun computeDirectionalScore(
        oldTokens: List<String>,
        newTokens: List<String>,
        fromEnd: Boolean
    ): Int {
        if (oldTokens.isEmpty() || newTokens.isEmpty()) return 0
        val oldList = if (fromEnd) oldTokens.asReversed() else oldTokens
        val newList = if (fromEnd) newTokens.asReversed() else newTokens
        var score = 0
        val limit = minOf(oldList.size, newList.size)
        for (i in 0 until limit) {
            if (oldList[i] == newList[i]) {
                // Closest words carry higher weight
                score += if (i == 0) 2 else 1
            } else {
                break
            }
        }
        return score
    }

    /** Returns paragraph index and character offset within that paragraph for reading position. */
    fun offsetToParagraphPosition(bodyText: String, charOffset: Int): Pair<Int, Int> {
        val safe = charOffset.coerceIn(0, bodyText.length)
        var currentStart = 0
        val parts = bodyText.split("\n\n")
        for ((index, part) in parts.withIndex()) {
            val partEnd = currentStart + part.length
            if (safe <= partEnd || index == parts.lastIndex) {
                return index to (safe - currentStart).coerceIn(0, part.length)
            }
            currentStart = partEnd + 2
        }
        return 0 to 0
    }

    fun paragraphPositionToOffset(bodyText: String, paragraphIndex: Int, offsetInParagraph: Int): Int {
        if (bodyText.isEmpty()) return 0
        val parts = bodyText.split("\n\n")
        val targetIdx = paragraphIndex.coerceIn(0, parts.lastIndex)
        var cursor = 0
        for (i in 0 until targetIdx) {
            cursor += parts[i].length + 2
        }
        return (cursor + offsetInParagraph.coerceIn(0, parts[targetIdx].length))
            .coerceIn(0, bodyText.length)
    }
}
