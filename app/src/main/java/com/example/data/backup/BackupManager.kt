package com.example.data.backup

import com.example.core.JalaliCalendar
import com.example.core.PersianDigits
import com.example.core.PersianTextNormalizer
import com.example.data.db.AnchorStatus
import com.example.data.db.AnnotationEntity
import com.example.data.db.AnnotationKind
import com.example.data.db.AnnotationSection
import com.example.data.db.HighlightColor
import com.example.data.sync.ArchiveRepository
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.util.UUID

data class BackupImportReport(
    val importedAnnotations: Int,
    val skippedDuplicates: Int,
    val conflictsPreserved: Int,
    val importedBookmarks: Int,
    val errorFa: String? = null
)

/**
 * Versioned local JSON backup/restore + readable Markdown exporter for personal notes & quotes.
 * Validates schema strictly before import and resolves duplicates/conflicts without silent overwrite.
 */
class BackupManager(
    private val repository: ArchiveRepository
) {
    suspend fun exportJson(): String {
        val messages = repository.getAllMessages()
        val msgById = messages.associateBy { it.id }
        val annotations = repository.getAllActiveAnnotations()

        val root = JSONObject()
        root.put("app", "goftarkhani")
        root.put("schemaVersion", SCHEMA_VERSION)
        root.put("exportedAt", System.currentTimeMillis())

        val messageRefs = JSONArray()
        for (msg in messages) {
            if (msg.isBookmarked || msg.isRead || !msg.customTitle.isNullOrBlank() || msg.lastReadAt != null || annotations.any { it.messageId == msg.id }) {
                val obj = JSONObject()
                obj.put("sourceKey", msg.sourceKey)
                obj.put("canonicalUrl", msg.canonicalUrl)
                obj.put("title", msg.title)
                if (!msg.customTitle.isNullOrBlank()) {
                    obj.put("customTitle", msg.customTitle)
                }
                obj.put("dateFormatted", msg.dateFormatted)
                obj.put("isBookmarked", msg.isBookmarked)
                obj.put("isRead", msg.isRead)
                obj.put("readingParagraphIndex", msg.readingParagraphIndex)
                obj.put("readingCharOffset", msg.readingCharOffset)
                obj.put("readingProgressFraction", msg.readingProgressFraction.toDouble())
                messageRefs.put(obj)
            }
        }
        root.put("messageStates", messageRefs)

        val annArray = JSONArray()
        for (ann in annotations) {
            val msg = msgById[ann.messageId] ?: continue
            val obj = JSONObject()
            obj.put("uuid", ann.uuid)
            obj.put("sourceKey", msg.sourceKey)
            obj.put("canonicalUrl", msg.canonicalUrl)
            obj.put("messageTitle", msg.title)
            obj.put("messageDateFormatted", msg.dateFormatted)
            obj.put("sectionType", ann.sectionType)
            obj.put("kind", ann.kind)
            obj.put("colorKey", ann.colorKey)
            obj.put("startOffset", ann.startOffset)
            obj.put("endOffset", ann.endOffset)
            obj.put("selectedQuote", ann.selectedQuote)
            obj.put("prefixContext", ann.prefixContext)
            obj.put("suffixContext", ann.suffixContext)
            obj.put("anchorStatus", ann.anchorStatus)
            obj.put("noteText", ann.noteText ?: JSONObject.NULL)
            obj.put("tagsCsv", ann.tagsCsv)
            obj.put("isPinned", ann.isPinned)
            obj.put("createdAt", ann.createdAt)
            obj.put("updatedAt", ann.updatedAt)
            annArray.put(obj)
        }
        root.put("annotations", annArray)

        val aiArray = JSONArray()
        for (qa in repository.getAllSavedAiQa()) {
            val obj = JSONObject()
            obj.put("question", qa.question)
            obj.put("answerText", qa.answerText)
            obj.put("modelLabel", qa.modelLabel)
            obj.put("sourcesJson", qa.sourcesJson)
            obj.put("createdAt", qa.createdAt)
            aiArray.put(obj)
        }
        root.put("savedAiQa", aiArray)
        return root.toString(2)
    }

    suspend fun importJson(jsonString: String): BackupImportReport {
        val root = try {
            JSONObject(jsonString)
        } catch (e: JSONException) {
            return BackupImportReport(0, 0, 0, 0, "فایل پشتیبان قالب معتبر JSON ندارد.")
        }

        val appName = root.optString("app")
        if (appName != "goftarkhani") {
            return BackupImportReport(0, 0, 0, 0, "این فایل متعلق به پشتیبان برنامهٔ گفتارخوانی نیست.")
        }

        val schemaVersion = root.optInt("schemaVersion", -1)
        if (schemaVersion !in 1..SCHEMA_VERSION) {
            return BackupImportReport(0, 0, 0, 0, "نسخهٔ ساختار این فایل پشتیبان پشتیبانی نمی‌شود.")
        }

        val messageStates = root.optJSONArray("messageStates")
        val annArray = root.optJSONArray("annotations")
        if (annArray == null && messageStates == null) {
            return BackupImportReport(0, 0, 0, 0, "ساختار داخلی فایل پشتیبان کامل نیست.")
        }

        var importedBookmarks = 0
        if (messageStates != null) {
            for (i in 0 until messageStates.length()) {
                val obj = messageStates.optJSONObject(i) ?: continue
                val sourceKey = obj.optString("sourceKey").takeIf { it.isNotBlank() } ?: continue
                val canonicalUrl = obj.optString("canonicalUrl").takeIf { it.isNotBlank() } ?: continue
                val title = obj.optString("title").ifBlank { sourceKey }
                val dateFormatted = obj.optString("dateFormatted")

                val msg = repository.ensureMessageStubForImport(sourceKey, canonicalUrl, title, dateFormatted)
                val customTitle = obj.optString("customTitle").takeIf { it.isNotBlank() }
                if (customTitle != null && msg.customTitle.isNullOrBlank()) {
                    repository.setCustomTitle(msg.id, customTitle)
                }
                if (obj.optBoolean("isBookmarked", false) && !msg.isBookmarked) {
                    repository.setBookmarked(msg.id, true)
                    importedBookmarks++
                }
                if (obj.optBoolean("isRead", false) && !msg.isRead) {
                    repository.setRead(msg.id, true)
                }
                val savedProgress = obj.optDouble("readingProgressFraction", 0.0).toFloat()
                if (msg.lastReadAt == null && savedProgress > 0f) {
                    repository.updateReadingPosition(
                        messageId = msg.id,
                        paragraphIndex = obj.optInt("readingParagraphIndex", 0),
                        charOffset = obj.optInt("readingCharOffset", 0),
                        progressFraction = savedProgress
                    )
                }
            }
        }

        var importedAnnotations = 0
        var skippedDuplicates = 0
        var conflictsPreserved = 0

        if (annArray != null) {
            for (i in 0 until annArray.length()) {
                val obj = annArray.optJSONObject(i) ?: continue
                val sourceKey = obj.optString("sourceKey").takeIf { it.isNotBlank() } ?: continue
                val canonicalUrl = obj.optString("canonicalUrl").takeIf { it.isNotBlank() } ?: continue
                val uuid = obj.optString("uuid").takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
                val incomingUpdatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
                val incomingNote = if (obj.isNull("noteText")) null else obj.optString("noteText")
                val incomingTags = obj.optString("tagsCsv", "")
                val incomingQuote = obj.optString("selectedQuote", "")

                val existing = repository.getAnnotationByUuid(uuid)
                if (existing != null) {
                    val sameContent = existing.noteText == incomingNote &&
                        existing.colorKey == obj.optString("colorKey", existing.colorKey) &&
                        existing.tagsCsv == incomingTags &&
                        existing.isPinned == obj.optBoolean("isPinned", existing.isPinned) &&
                        existing.selectedQuote == incomingQuote
                    if (sameContent) {
                        skippedDuplicates++
                    } else {
                        // Conflict! Never silently overwrite — keep existing untouched and create a conflict copy for manual review.
                        val conflictUuid = UUID.randomUUID().toString()
                        val msg = repository.getMessageById(existing.messageId) ?: continue
                        val conflictNote = buildString {
                            if (!incomingNote.isNullOrBlank()) append(incomingNote)
                            append("\n[نسخهٔ بازیابی‌شده برای بررسی تعارض]")
                        }
                        repository.insertRawAnnotation(
                            AnnotationEntity(
                                uuid = conflictUuid,
                                messageId = msg.id,
                                revisionId = msg.currentRevisionId,
                                sectionType = existing.sectionType,
                                kind = existing.kind,
                                colorKey = obj.optString("colorKey", existing.colorKey),
                                startOffset = obj.optInt("startOffset", existing.startOffset),
                                endOffset = obj.optInt("endOffset", existing.endOffset),
                                selectedQuote = incomingQuote.ifBlank { existing.selectedQuote },
                                prefixContext = obj.optString("prefixContext", existing.prefixContext),
                                suffixContext = obj.optString("suffixContext", existing.suffixContext),
                                anchorStatus = AnchorStatus.NEEDS_REVIEW.name,
                                noteText = conflictNote,
                                noteSearchNormalized = PersianTextNormalizer.normalizeForSearch(
                                    "$conflictNote $incomingTags $incomingQuote"
                                ),
                                tagsCsv = incomingTags,
                                isPinned = obj.optBoolean("isPinned", false),
                                isDeleted = false,
                                createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                                updatedAt = incomingUpdatedAt
                            )
                        )
                        conflictsPreserved++
                    }
                    continue
                }

                val msg = repository.ensureMessageStubForImport(
                    sourceKey = sourceKey,
                    canonicalUrl = canonicalUrl,
                    title = obj.optString("messageTitle").ifBlank { sourceKey },
                    dateFormatted = obj.optString("messageDateFormatted")
                )

                val sectionType = runCatching {
                    AnnotationSection.valueOf(obj.optString("sectionType", AnnotationSection.BODY.name))
                }.getOrDefault(AnnotationSection.BODY)

                val kind = runCatching {
                    AnnotationKind.valueOf(obj.optString("kind", AnnotationKind.HIGHLIGHT.name))
                }.getOrDefault(AnnotationKind.HIGHLIGHT)

                val color = HighlightColor.fromKey(obj.optString("colorKey", HighlightColor.YELLOW.key))

                val anchorStatus = if (msg.currentRevisionId == null && sectionType != AnnotationSection.MESSAGE) {
                    // Message text not yet downloaded -> keep quote & note safely pending review until text arrives
                    AnchorStatus.NEEDS_REVIEW
                } else {
                    runCatching {
                        AnchorStatus.valueOf(obj.optString("anchorStatus", AnchorStatus.EXACT.name))
                    }.getOrDefault(AnchorStatus.EXACT)
                }

                val searchNorm = PersianTextNormalizer.normalizeForSearch(
                    listOfNotNull(incomingNote, incomingTags, incomingQuote).joinToString(" ")
                )
                repository.insertRawAnnotation(
                    AnnotationEntity(
                        uuid = uuid,
                        messageId = msg.id,
                        revisionId = msg.currentRevisionId,
                        sectionType = sectionType.name,
                        kind = kind.name,
                        colorKey = color.key,
                        startOffset = obj.optInt("startOffset", 0),
                        endOffset = obj.optInt("endOffset", 0),
                        selectedQuote = incomingQuote,
                        prefixContext = obj.optString("prefixContext", ""),
                        suffixContext = obj.optString("suffixContext", ""),
                        anchorStatus = anchorStatus.name,
                        noteText = incomingNote,
                        noteSearchNormalized = searchNorm,
                        tagsCsv = incomingTags,
                        isPinned = obj.optBoolean("isPinned", false),
                        isDeleted = false,
                        createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                        updatedAt = incomingUpdatedAt
                    )
                )
                importedAnnotations++
            }
        }

        val aiArray = root.optJSONArray("savedAiQa")
        if (aiArray != null) {
            val existingIds = repository.getAllSavedAiQa()
                .map { ArchiveRepository.aiArchiveDocId(it.question, it.createdAt) }
                .toSet()
            for (i in 0 until aiArray.length()) {
                val obj = aiArray.optJSONObject(i) ?: continue
                val q = obj.optString("question").takeIf { it.isNotBlank() } ?: continue
                val createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                if (ArchiveRepository.aiArchiveDocId(q, createdAt) !in existingIds) {
                    repository.saveAiQa(
                        com.example.data.db.SavedAiQaEntity(
                            question = q,
                            answerText = obj.optString("answerText", ""),
                            modelLabel = obj.optString("modelLabel", ""),
                            sourcesJson = obj.optString("sourcesJson", "[]"),
                            createdAt = createdAt
                        )
                    )
                }
            }
        }

        return BackupImportReport(
            importedAnnotations = importedAnnotations,
            skippedDuplicates = skippedDuplicates,
            conflictsPreserved = conflictsPreserved,
            importedBookmarks = importedBookmarks
        )
    }

    suspend fun exportMarkdown(): String {
        val messages = repository.getAllMessages().associateBy { it.id }
        val annotations = repository.getAllActiveAnnotations()
        val exportDate = JalaliCalendar.formatTimestampForDisplay(System.currentTimeMillis())

        val sb = StringBuilder()
        sb.appendLine("# یادداشت‌ها و نقل‌قول‌های گفتارخوانی")
        sb.appendLine()
        sb.appendLine("تاریخ خروجی: $exportDate")
        sb.appendLine()

        if (annotations.isEmpty()) {
            sb.appendLine("هنوز یادداشت یا هایلایتی ثبت نشده است.")
            return sb.toString()
        }

        val grouped = annotations.groupBy { it.messageId }
        for ((msgId, list) in grouped) {
            val msg = messages[msgId] ?: continue
            sb.appendLine("## ${msg.title}")
            sb.appendLine()
            val metaParts = mutableListOf<String>()
            if (msg.dateFormatted.isNotBlank()) metaParts.add("تاریخ: ${msg.dateFormatted}")
            metaParts.add("منبع: [مشاهده در rahbar.ir](${msg.canonicalUrl})")
            sb.appendLine(metaParts.joinToString(" | "))
            sb.appendLine()

            for (ann in list) {
                val colorLabel = HighlightColor.fromKey(ann.colorKey).labelFa
                val badges = buildList {
                    if (ann.isPinned) add("سنجاق‌شده")
                    if (ann.anchorStatus == AnchorStatus.NEEDS_REVIEW.name) add("نیازمند بازبینی")
                    if (ann.colorKey != HighlightColor.NONE.key) add("رنگ: $colorLabel")
                }
                if (badges.isNotEmpty()) {
                    sb.appendLine("*${badges.joinToString(" • ")}*")
                    sb.appendLine()
                }
                if (ann.selectedQuote.isNotBlank()) {
                    ann.selectedQuote.lines().forEach { line ->
                        sb.appendLine("> $line")
                    }
                    sb.appendLine()
                }
                if (!ann.noteText.isNullOrBlank()) {
                    sb.appendLine("**یادداشت:** ${ann.noteText}")
                    sb.appendLine()
                }
                if (ann.tagsCsv.isNotBlank()) {
                    val tagsFormatted = ann.tagsCsv.split(",")
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                        .joinToString(" ") { "#$it" }
                    if (tagsFormatted.isNotBlank()) {
                        sb.appendLine("برچسب‌ها: $tagsFormatted")
                        sb.appendLine()
                    }
                }
                sb.appendLine("---")
                sb.appendLine()
            }
        }
        sb.appendLine("تعداد کل موارد: ${PersianDigits.toPersian(annotations.size)}")
        return sb.toString()
    }

    companion object {
        const val SCHEMA_VERSION = 1
    }
}
