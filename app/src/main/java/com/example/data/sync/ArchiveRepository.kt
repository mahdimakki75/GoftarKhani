package com.example.data.sync

import androidx.room.withTransaction
import com.example.core.AnnotationAnchorEngine
import com.example.core.JalaliCalendar
import com.example.core.PersianTextNormalizer
import com.example.data.db.AnchorStatus
import com.example.data.db.AnnotationDao
import com.example.data.db.AnnotationEntity
import com.example.data.db.AnnotationKind
import com.example.data.db.AnnotationSection
import com.example.data.db.AnnotationWithMessage
import com.example.data.db.AppDatabase
import com.example.data.db.ArchiveCounts
import com.example.data.db.ContentStatus
import com.example.data.db.DownloadQueueDao
import com.example.data.db.DownloadQueueEntity
import com.example.data.db.HighlightColor
import com.example.data.db.MessageDao
import com.example.data.db.MessageEntity
import com.example.data.db.MessageRevisionDao
import com.example.data.db.MessageRevisionEntity
import com.example.data.db.QueueStatus
import com.example.data.db.SavedAiQaDao
import com.example.data.db.SavedAiQaEntity
import com.example.data.db.SeasonFolderRow
import com.example.data.db.SyncDao
import com.example.data.db.SyncLogEntity
import com.example.data.db.SyncStatusEntity
import com.example.data.network.ParsedArchiveItem
import com.example.data.network.ParsedMessageDetail
import kotlinx.coroutines.flow.Flow
import java.security.MessageDigest
import java.util.UUID

data class SearchResultItem(
    val message: MessageEntity,
    val matchSourceLabel: String,
    val snippet: String,
    val matchOffsetInBody: Int? = null,
    val matchedAnnotationId: Long? = null
)

data class UpsertArchiveSummary(
    val newMessages: Int,
    val updatedMetadata: Int,
    val queuedCount: Int,
    val skippedUnchanged: Int
)

class ArchiveRepository(
    private val database: AppDatabase
) {
    private val messageDao: MessageDao = database.messageDao()
    private val revisionDao: MessageRevisionDao = database.revisionDao()
    private val queueDao: DownloadQueueDao = database.downloadQueueDao()
    private val annotationDao: AnnotationDao = database.annotationDao()
    private val syncDao: SyncDao = database.syncDao()
    private val savedAiQaDao: SavedAiQaDao = database.savedAiQaDao()

    fun observeSeasonFolders(): Flow<List<SeasonFolderRow>> = messageDao.observeSeasonFolders()

    fun observeMessagesInFolder(
        year: Int?,
        seasonCode: Int?,
        dateNeedsReview: Boolean
    ): Flow<List<MessageEntity>> = messageDao.observeMessagesInFolder(year, seasonCode, dateNeedsReview)

    fun observeAllMessages(): Flow<List<MessageEntity>> = messageDao.observeAllMessages()

    fun observeBookmarkedMessages(): Flow<List<MessageEntity>> = messageDao.observeBookmarkedMessages()

    fun observeLastReadMessage(): Flow<MessageEntity?> = messageDao.observeLastReadMessage()

    fun observeMessage(messageId: Long): Flow<MessageEntity?> = messageDao.observeById(messageId)

    fun observeMessageBySourceKey(sourceKey: String): Flow<MessageEntity?> =
        messageDao.observeBySourceKey(sourceKey)

    fun observeCurrentRevision(messageId: Long): Flow<MessageRevisionEntity?> =
        revisionDao.observeCurrentRevision(messageId)

    fun observeAnnotationsForMessage(messageId: Long): Flow<List<AnnotationEntity>> =
        annotationDao.observeForMessage(messageId)

    fun observeAllAnnotations(): Flow<List<AnnotationWithMessage>> =
        annotationDao.observeAllWithMessages()

    fun observeArchiveCounts(): Flow<ArchiveCounts> = messageDao.observeArchiveCounts()

    fun observeSyncStatus(): Flow<SyncStatusEntity?> = syncDao.observeStatus()

    fun observeSyncLogs(): Flow<List<SyncLogEntity>> = syncDao.observeLogs()

    fun observeSavedAiQa(): Flow<List<SavedAiQaEntity>> = savedAiQaDao.observeAll()

    suspend fun getAllSavedAiQa(): List<SavedAiQaEntity> = savedAiQaDao.getAll()

    suspend fun saveAiQa(entity: SavedAiQaEntity): Long = savedAiQaDao.insert(entity)

    suspend fun deleteSavedAiQa(id: Long) = savedAiQaDao.deleteById(id)

    suspend fun getMessageById(messageId: Long): MessageEntity? = messageDao.getById(messageId)

    suspend fun getMessageBySourceKey(sourceKey: String): MessageEntity? =
        messageDao.getBySourceKey(sourceKey)

    suspend fun getCurrentRevision(messageId: Long): MessageRevisionEntity? =
        revisionDao.getCurrentRevision(messageId)

    suspend fun getRevisionsForMessage(messageId: Long): List<MessageRevisionEntity> =
        revisionDao.getRevisionsForMessage(messageId)

    suspend fun getAllMessages(): List<MessageEntity> = messageDao.getAllMessages()

    suspend fun getAllActiveAnnotations(): List<AnnotationEntity> = annotationDao.getAllActive()

    suspend fun getAllAnnotationsIncludingDeleted(): List<AnnotationEntity> =
        annotationDao.getAllIncludingDeleted()

    suspend fun getRevisionMapForAllSaved(): Map<Long, MessageRevisionEntity> {
        val out = mutableMapOf<Long, MessageRevisionEntity>()
        for (msg in messageDao.getAllMessages()) {
            val rev = revisionDao.getCurrentRevision(msg.id)
            if (rev != null) {
                out[msg.id] = rev
            }
        }
        return out
    }

    suspend fun applyCloudRestore(
        cloudAnnotations: List<com.example.data.cloud.CloudAnnotationRecord>,
        cloudStates: List<com.example.data.cloud.CloudMessageStateRecord>,
        cloudAiArchive: List<com.example.data.cloud.CloudAiArchiveRecord> = emptyList(),
        forceApply: Boolean = false
    ): com.example.data.cloud.CloudRestoreSummary = database.withTransaction {
        var restoredAnn = 0
        var updatedAnn = 0
        var restoredStates = 0
        var restoredAi = 0

        for (state in cloudStates) {
            val msg = messageDao.getBySourceKey(state.sourceKey)
                ?: if (state.canonicalUrl.isNotBlank()) {
                    ensureMessageStubForImport(
                        sourceKey = state.sourceKey,
                        canonicalUrl = state.canonicalUrl,
                        title = state.title.ifBlank { state.sourceKey },
                        dateFormatted = state.dateFormatted
                    )
                } else null
            if (msg != null) {
                val localUntouched = !msg.isRead &&
                    !msg.isBookmarked &&
                    msg.customTitle.isNullOrBlank() &&
                    msg.lastReadAt == null &&
                    msg.readingProgressFraction <= 0.01f
                // Never drop cloud user state just because a website sync bumped msg.updatedAt!
                val shouldApply = forceApply ||
                    localUntouched ||
                    state.clientUpdatedAtMs >= msg.updatedAt ||
                    (state.read && !msg.isRead) ||
                    (state.bookmarked && !msg.isBookmarked) ||
                    (!state.customTitle.isNullOrBlank() && msg.customTitle.isNullOrBlank())

                if (shouldApply) {
                    val nextRead = if (forceApply || localUntouched || state.clientUpdatedAtMs >= msg.updatedAt) {
                        state.read
                    } else {
                        msg.isRead || state.read
                    }
                    val nextBookmarked = if (forceApply || localUntouched || state.clientUpdatedAtMs >= msg.updatedAt) {
                        state.bookmarked
                    } else {
                        msg.isBookmarked || state.bookmarked
                    }
                    val nextCustomTitle = state.customTitle?.trim()?.takeIf { it.isNotEmpty() }
                        ?: if (forceApply && state.clientUpdatedAtMs >= msg.updatedAt) null else msg.customTitle
                    val useCloudProgress = forceApply ||
                        msg.lastReadAt == null ||
                        state.readingProgressFraction > msg.readingProgressFraction ||
                        state.clientUpdatedAtMs >= msg.updatedAt
                    val rev = if (nextCustomTitle != msg.customTitle) revisionDao.getCurrentRevision(msg.id) else null
                    val nextSearchBlob = if (nextCustomTitle != msg.customTitle) {
                        PersianTextNormalizer.buildMessageSearchIndex(
                            preTitle = msg.preTitle,
                            title = listOfNotNull(nextCustomTitle, msg.title).joinToString(" "),
                            lead = msg.lead,
                            body = rev?.bodyText
                        )
                    } else {
                        msg.searchTextNormalized
                    }
                    messageDao.update(
                        msg.copy(
                            isRead = nextRead,
                            isBookmarked = nextBookmarked,
                            customTitle = nextCustomTitle,
                            searchTextNormalized = nextSearchBlob,
                            readingParagraphIndex = if (useCloudProgress) state.readingParagraphIndex else msg.readingParagraphIndex,
                            readingCharOffset = if (useCloudProgress) state.readingCharOffset else msg.readingCharOffset,
                            readingProgressFraction = if (useCloudProgress) state.readingProgressFraction else msg.readingProgressFraction,
                            lastReadAt = if (useCloudProgress && state.readingProgressFraction > 0.01f && msg.lastReadAt == null) {
                                state.clientUpdatedAtMs.takeIf { it > 0L } ?: System.currentTimeMillis()
                            } else {
                                msg.lastReadAt
                            },
                            updatedAt = maxOf(msg.updatedAt, state.clientUpdatedAtMs)
                        )
                    )
                    restoredStates++
                }
            }
        }

        for (rec in cloudAnnotations) {
            val local = annotationDao.getByUuid(rec.uuid)
            if (local == null) {
                val msg = messageDao.getBySourceKey(rec.sourceKey) ?: continue
                val noteSearch = PersianTextNormalizer.normalizeForSearch(
                    listOfNotNull(rec.noteText, rec.tagsCsv, rec.selectedQuote).joinToString(" ")
                )
                annotationDao.insert(
                    AnnotationEntity(
                        uuid = rec.uuid,
                        messageId = msg.id,
                        revisionId = msg.currentRevisionId,
                        sectionType = rec.sectionType,
                        kind = rec.kind,
                        colorKey = rec.colorKey,
                        startOffset = rec.startOffset,
                        endOffset = rec.endOffset,
                        selectedQuote = rec.selectedQuote,
                        prefixContext = rec.prefixContext,
                        suffixContext = rec.suffixContext,
                        anchorStatus = AnchorStatus.EXACT.name,
                        noteText = rec.noteText,
                        noteSearchNormalized = noteSearch,
                        tagsCsv = rec.tagsCsv,
                        isPinned = rec.pinned,
                        isDeleted = rec.deleted,
                        createdAt = rec.clientUpdatedAtMs.takeIf { it > 0L } ?: System.currentTimeMillis(),
                        updatedAt = rec.clientUpdatedAtMs.takeIf { it > 0L } ?: System.currentTimeMillis()
                    )
                )
                if (!rec.deleted) restoredAnn++
            } else if (rec.clientUpdatedAtMs > local.updatedAt || (forceApply && rec.clientUpdatedAtMs >= local.updatedAt)) {
                val noteSearch = PersianTextNormalizer.normalizeForSearch(
                    listOfNotNull(rec.noteText, rec.tagsCsv, rec.selectedQuote).joinToString(" ")
                )
                annotationDao.update(
                    local.copy(
                        kind = rec.kind,
                        colorKey = rec.colorKey,
                        noteText = rec.noteText,
                        noteSearchNormalized = noteSearch,
                        tagsCsv = rec.tagsCsv,
                        isPinned = rec.pinned,
                        isDeleted = rec.deleted,
                        updatedAt = rec.clientUpdatedAtMs
                    )
                )
                updatedAnn++
            }
        }

        if (cloudAiArchive.isNotEmpty()) {
            val localByQaId = savedAiQaDao.getAll().associateBy { aiArchiveDocId(it.question, it.createdAt) }
            for (qa in cloudAiArchive) {
                val existing = localByQaId[qa.qaId]
                if (qa.deleted) {
                    if (existing != null) {
                        savedAiQaDao.deleteById(existing.id)
                    }
                } else if (existing == null) {
                    savedAiQaDao.insert(
                        SavedAiQaEntity(
                            question = qa.question,
                            answerText = qa.answerText,
                            modelLabel = qa.modelLabel,
                            sourcesJson = qa.sourcesJson,
                            createdAt = qa.itemCreatedAtMs.takeIf { it > 0L } ?: qa.clientUpdatedAtMs
                        )
                    )
                    restoredAi++
                }
            }
        }

        com.example.data.cloud.CloudRestoreSummary(
            restoredAnnotations = restoredAnn,
            updatedAnnotations = updatedAnn,
            restoredMessageStates = restoredStates,
            restoredAiArchive = restoredAi,
            syncedAtMs = System.currentTimeMillis()
        )
    }

    suspend fun getNeighbors(message: MessageEntity): Pair<MessageEntity?, MessageEntity?> {
        val all = messageDao.getAllMessages()
        val idx = all.indexOfFirst { it.id == message.id }
        if (idx < 0) return null to null
        // Ordered newest first: newer = prev index, older = next index
        val newer = all.getOrNull(idx - 1)
        val older = all.getOrNull(idx + 1)
        return newer to older
    }

    suspend fun logEvent(eventType: String, message: String, details: String? = null) {
        syncDao.insertLog(
            SyncLogEntity(
                eventType = eventType,
                message = message,
                details = details
            )
        )
        syncDao.trimOldLogs()
    }

    suspend fun getSyncStatus(): SyncStatusEntity? = syncDao.getStatus()

    suspend fun upsertSyncStatus(status: SyncStatusEntity) = syncDao.upsertStatus(status)

    /**
     * Atomically upserts all items discovered from the archive listing without deleting
     * any locally stored message that disappeared from the remote list.
     */
    suspend fun upsertArchiveItems(
        items: List<ParsedArchiveItem>,
        forceQueueAllForRecheck: Boolean = false
    ): UpsertArchiveSummary = database.withTransaction {
        val now = System.currentTimeMillis()
        var newCount = 0
        var updatedMeta = 0
        var queuedCount = 0
        var unchanged = 0

        for (item in items) {
            val existing = messageDao.getBySourceKey(item.sourceKey)
            val listSig = sha256("${item.canonicalUrl}|${item.preTitle.orEmpty()}|${item.title}|${item.rawDateText.orEmpty()}")
            val validDate = item.jalaliDate

            if (existing == null) {
                val searchBlob = PersianTextNormalizer.buildMessageSearchIndex(
                    preTitle = item.preTitle,
                    title = item.title,
                    lead = null,
                    body = null
                )
                val insertedId = messageDao.insert(
                    MessageEntity(
                        sourceKey = item.sourceKey,
                        cid = item.cid,
                        canonicalUrl = item.canonicalUrl,
                        preTitle = item.preTitle,
                        title = item.title,
                        lead = null,
                        jalaliYear = validDate?.year,
                        jalaliMonth = validDate?.month,
                        jalaliDay = validDate?.day,
                        sortKey = validDate?.sortKey ?: 0,
                        dateFormatted = validDate?.formatPersian().orEmpty(),
                        seasonCode = validDate?.season?.code,
                        dateNeedsReview = validDate == null,
                        listOrderIndex = item.listOrderIndex,
                        listSignature = listSig,
                        contentStatus = ContentStatus.PENDING.name,
                        firstSeenAt = now,
                        updatedAt = now,
                        searchTextNormalized = searchBlob
                    )
                )
                queueDao.upsert(
                    DownloadQueueEntity(
                        messageId = insertedId,
                        priority = 0,
                        status = QueueStatus.QUEUED.name,
                        createdAt = now,
                        updatedAt = now
                    )
                )
                newCount++
                queuedCount++
            } else {
                val listChanged = existing.listSignature != listSig
                val orderChanged = existing.listOrderIndex != item.listOrderIndex
                val dateChanged = validDate != null && (
                    existing.jalaliYear != validDate.year ||
                        existing.jalaliMonth != validDate.month ||
                        existing.jalaliDay != validDate.day ||
                        existing.dateNeedsReview
                    )
                val needsFetch = forceQueueAllForRecheck ||
                    listChanged ||
                    existing.contentStatus != ContentStatus.SAVED.name

                // Preserve existing lead/body/reading position/bookmarks/isRead!
                if (listChanged || orderChanged || dateChanged) {
                    val currentRev = revisionDao.getCurrentRevision(existing.id)
                    val updatedTitle = item.title
                    val updatedPreTitle = item.preTitle ?: existing.preTitle
                    val updatedYear = validDate?.year ?: existing.jalaliYear
                    val updatedMonth = validDate?.month ?: existing.jalaliMonth
                    val updatedDay = validDate?.day ?: existing.jalaliDay
                    val updatedSortKey = validDate?.sortKey ?: existing.sortKey
                    val updatedFormatted = validDate?.formatPersian() ?: existing.dateFormatted
                    val updatedSeason = validDate?.season?.code ?: existing.seasonCode
                    val updatedNeedsReview = if (validDate != null) false else existing.dateNeedsReview

                    val searchBlob = PersianTextNormalizer.buildMessageSearchIndex(
                        preTitle = updatedPreTitle,
                        title = listOfNotNull(existing.customTitle, updatedTitle).joinToString(" "),
                        lead = existing.lead,
                        body = currentRev?.bodyText
                    )
                    messageDao.update(
                        existing.copy(
                            cid = item.cid ?: existing.cid,
                            canonicalUrl = item.canonicalUrl,
                            preTitle = updatedPreTitle,
                            title = updatedTitle,
                            jalaliYear = updatedYear,
                            jalaliMonth = updatedMonth,
                            jalaliDay = updatedDay,
                            sortKey = updatedSortKey,
                            dateFormatted = updatedFormatted,
                            seasonCode = updatedSeason,
                            dateNeedsReview = updatedNeedsReview,
                            listOrderIndex = item.listOrderIndex,
                            listSignature = listSig,
                            updatedAt = now,
                            searchTextNormalized = searchBlob
                        )
                    )
                    updatedMeta++
                }

                if (needsFetch) {
                    val currentQueue = queueDao.getByMessageId(existing.id)
                    if (currentQueue == null ||
                        currentQueue.status != QueueStatus.IN_PROGRESS.name
                    ) {
                        queueDao.upsert(
                            DownloadQueueEntity(
                                messageId = existing.id,
                                priority = if (currentQueue != null && currentQueue.priority > 0) currentQueue.priority else 0,
                                status = QueueStatus.QUEUED.name,
                                attempts = 0,
                                nextRetryAtMs = 0L,
                                createdAt = currentQueue?.createdAt ?: now,
                                updatedAt = now
                            )
                        )
                        queuedCount++
                    }
                } else {
                    unchanged++
                }
            }
        }

        UpsertArchiveSummary(
            newMessages = newCount,
            updatedMetadata = updatedMeta,
            queuedCount = queuedCount,
            skippedUnchanged = unchanged
        )
    }

    /**
     * Atomically saves a validated detail page as a versioned revision and safely re-anchors
     * existing highlights/notes if the body text changed.
     */
    suspend fun saveFetchedDetail(
        messageId: Long,
        detail: ParsedMessageDetail,
        etag: String?,
        lastModified: String?
    ): Boolean = database.withTransaction {
        val message = messageDao.getById(messageId) ?: return@withTransaction false
        val now = System.currentTimeMillis()
        val contentHash = sha256(
            "${detail.preTitle.orEmpty()}|${detail.title}|${detail.lead.orEmpty()}|${detail.bodyText}"
        )

        // Archive list date has priority over detail date; log conflict if both are valid & differ
        var jalaliYear = message.jalaliYear
        var jalaliMonth = message.jalaliMonth
        var jalaliDay = message.jalaliDay
        var sortKey = message.sortKey
        var dateFormatted = message.dateFormatted
        var seasonCode = message.seasonCode
        var dateNeedsReview = message.dateNeedsReview
        var dateConflictNote = message.dateConflictNote

        val detailDate = detail.jalaliDate
        if (jalaliYear == null || dateNeedsReview) {
            if (detailDate != null) {
                jalaliYear = detailDate.year
                jalaliMonth = detailDate.month
                jalaliDay = detailDate.day
                sortKey = detailDate.sortKey
                dateFormatted = detailDate.formatPersian()
                seasonCode = detailDate.season.code
                dateNeedsReview = false
            }
        } else if (detailDate != null && detailDate.sortKey != sortKey) {
            dateConflictNote = "تعارض تاریخ: فهرست ($dateFormatted) در اولویت ماند؛ تاریخ جزئیات (${detailDate.formatPersian()})"
            syncDao.insertLog(
                SyncLogEntity(
                    eventType = "DATE_CONFLICT",
                    message = "تعارض تاریخ برای «${message.title}» ثبت شد.",
                    details = "${message.sourceKey} | list=$dateFormatted vs detail=${detailDate.formatPersian()}"
                )
            )
            val status = syncDao.getStatus() ?: SyncStatusEntity()
            syncDao.upsertStatus(status.copy(conflictsCount = status.conflictsCount + 1))
        }

        val currentRev = revisionDao.getCurrentRevision(messageId)
        val revisionIdToUse: Long
        var relocatedCount = 0
        var reviewNeededCount = 0

        if (currentRev != null && currentRev.contentHash == contentHash) {
            // Identical content -> keep current revision without bumping version or disturbing annotations
            revisionIdToUse = currentRev.id
        } else {
            val nextRevNum = (revisionDao.getMaxRevisionNumber(messageId) ?: 0) + 1
            revisionDao.clearCurrentFlags(messageId)
            revisionIdToUse = revisionDao.insert(
                MessageRevisionEntity(
                    messageId = messageId,
                    revisionNumber = nextRevNum,
                    preTitle = detail.preTitle,
                    title = detail.title,
                    lead = detail.lead,
                    bodyText = detail.bodyText,
                    contentHash = contentHash,
                    capturedAt = now,
                    isCurrent = true
                )
            )

            // Re-anchor existing annotations if there was a previous revision
            if (currentRev != null) {
                val activeAnnotations = annotationDao.getActiveForMessage(messageId)
                for (ann in activeAnnotations) {
                    if (ann.sectionType == AnnotationSection.MESSAGE.name) continue
                    val targetNewText = when (ann.sectionType) {
                        AnnotationSection.BODY.name -> detail.bodyText
                        AnnotationSection.LEAD.name -> detail.lead.orEmpty()
                        AnnotationSection.TITLE.name -> detail.title
                        AnnotationSection.PRE_TITLE.name -> detail.preTitle.orEmpty()
                        else -> detail.bodyText
                    }
                    val result = AnnotationAnchorEngine.relocate(
                        newText = targetNewText,
                        oldStartOffset = ann.startOffset,
                        oldEndOffset = ann.endOffset,
                        selectedQuote = ann.selectedQuote,
                        prefixContext = ann.prefixContext,
                        suffixContext = ann.suffixContext
                    )
                    val newStatus = result.status.name
                    if (result.status == AnchorStatus.NEEDS_REVIEW) {
                        reviewNeededCount++
                    } else if (result.status == AnchorStatus.RELOCATED) {
                        relocatedCount++
                    }
                    annotationDao.update(
                        ann.copy(
                            revisionId = if (result.status == AnchorStatus.NEEDS_REVIEW) ann.revisionId else revisionIdToUse,
                            startOffset = if (result.status == AnchorStatus.NEEDS_REVIEW) ann.startOffset else result.startOffset,
                            endOffset = if (result.status == AnchorStatus.NEEDS_REVIEW) ann.endOffset else result.endOffset,
                            anchorStatus = newStatus,
                            updatedAt = now
                        )
                    )
                }
                if (relocatedCount > 0 || reviewNeededCount > 0) {
                    syncDao.insertLog(
                        SyncLogEntity(
                            eventType = "REVISION_REANCHOR",
                            message = "متن «${detail.title}» اصلاح شد؛ $relocatedCount حاشیه جابه‌جا شد و $reviewNeededCount مورد نیازمند بازبینی است.",
                            details = "message=${message.sourceKey}, rev=$nextRevNum"
                        )
                    )
                }
            }
        }

        val searchBlob = PersianTextNormalizer.buildMessageSearchIndex(
            preTitle = detail.preTitle ?: message.preTitle,
            title = listOfNotNull(message.customTitle, detail.title).joinToString(" "),
            lead = detail.lead,
            body = detail.bodyText
        )

        messageDao.update(
            message.copy(
                preTitle = detail.preTitle ?: message.preTitle,
                title = detail.title,
                lead = detail.lead, // Keep strictly null if source has no lead!
                jalaliYear = jalaliYear,
                jalaliMonth = jalaliMonth,
                jalaliDay = jalaliDay,
                sortKey = sortKey,
                dateFormatted = dateFormatted,
                seasonCode = seasonCode,
                dateNeedsReview = dateNeedsReview,
                dateConflictNote = dateConflictNote,
                etag = etag ?: message.etag,
                lastModified = lastModified ?: message.lastModified,
                contentStatus = ContentStatus.SAVED.name,
                lastError = null,
                retryCount = 0,
                lastFetchedAt = now,
                updatedAt = now,
                currentRevisionId = revisionIdToUse,
                searchTextNormalized = searchBlob
            )
        )

        queueDao.upsert(
            DownloadQueueEntity(
                messageId = messageId,
                priority = 0,
                status = QueueStatus.COMPLETED.name,
                attempts = 0,
                nextRetryAtMs = 0L,
                lastError = null,
                updatedAt = now
            )
        )
        true
    }

    suspend fun markDetailNotModified(
        messageId: Long,
        etag: String?,
        lastModified: String?
    ) = database.withTransaction {
        val message = messageDao.getById(messageId) ?: return@withTransaction
        val now = System.currentTimeMillis()
        messageDao.update(
            message.copy(
                etag = etag ?: message.etag,
                lastModified = lastModified ?: message.lastModified,
                lastFetchedAt = now,
                contentStatus = if (message.currentRevisionId != null) ContentStatus.SAVED.name else message.contentStatus,
                lastError = null,
                updatedAt = now
            )
        )
        if (message.currentRevisionId != null) {
            queueDao.upsert(
                DownloadQueueEntity(
                    messageId = messageId,
                    status = QueueStatus.COMPLETED.name,
                    attempts = 0,
                    nextRetryAtMs = 0L,
                    updatedAt = now
                )
            )
        }
    }

    suspend fun markDetailFailure(
        messageId: Long,
        errorFa: String,
        isTransient: Boolean,
        overrideDelayMs: Long? = null,
        isNeedsReview: Boolean = false
    ) = database.withTransaction {
        val now = System.currentTimeMillis()
        val existingQueue = queueDao.getByMessageId(messageId)
        val attempts = (existingQueue?.attempts ?: 0) + 1
        val backoffMs = overrideDelayMs ?: computeBackoffMs(attempts)
        val nextStatus = when {
            isNeedsReview -> ContentStatus.NEEDS_REVIEW
            else -> ContentStatus.FAILED
        }
        messageDao.updateContentStatus(messageId, nextStatus.name, errorFa, now)
        queueDao.upsert(
            DownloadQueueEntity(
                messageId = messageId,
                priority = existingQueue?.priority ?: 0,
                status = if (isTransient && attempts < MAX_AUTO_RETRIES) QueueStatus.QUEUED.name else QueueStatus.FAILED.name,
                attempts = attempts,
                nextRetryAtMs = if (isTransient && attempts < MAX_AUTO_RETRIES) now + backoffMs else 0L,
                lastError = errorFa,
                createdAt = existingQueue?.createdAt ?: now,
                updatedAt = now
            )
        )
    }

    suspend fun getNextQueueBatch(limit: Int): List<DownloadQueueEntity> =
        queueDao.getNextBatch(System.currentTimeMillis(), limit)

    suspend fun recoverInProgressQueue() =
        queueDao.recoverInProgress(System.currentTimeMillis())

    suspend fun resetFailedAndBlocked() =
        queueDao.resetFailedAndBlocked(System.currentTimeMillis())

    suspend fun pauseQueueBlocked(reason: String) =
        queueDao.pauseAllBlocked(reason, System.currentTimeMillis())

    suspend fun prioritizeMessage(messageId: Long) {
        val now = System.currentTimeMillis()
        val existing = queueDao.getByMessageId(messageId)
        if (existing != null && existing.status != QueueStatus.COMPLETED.name) {
            queueDao.prioritize(messageId, priority = 1000, nowMs = now)
        } else {
            val msg = messageDao.getById(messageId) ?: return
            if (msg.contentStatus != ContentStatus.SAVED.name) {
                queueDao.upsert(
                    DownloadQueueEntity(
                        messageId = messageId,
                        priority = 1000,
                        status = QueueStatus.QUEUED.name,
                        attempts = 0,
                        nextRetryAtMs = 0L,
                        createdAt = now,
                        updatedAt = now
                    )
                )
            }
        }
    }

    suspend fun markQueueInProgress(entry: DownloadQueueEntity) {
        queueDao.upsert(
            entry.copy(
                status = QueueStatus.IN_PROGRESS.name,
                updatedAt = System.currentTimeMillis()
            )
        )
        messageDao.updateContentStatus(entry.messageId, ContentStatus.FETCHING.name, null, System.currentTimeMillis())
    }

    suspend fun getPendingQueueCount(): Int = queueDao.getPendingCount()

    suspend fun getFailedQueueCount(): Int = queueDao.getFailedCount()

    suspend fun setBookmarked(messageId: Long, bookmarked: Boolean) =
        messageDao.setBookmarked(messageId, bookmarked, System.currentTimeMillis())

    suspend fun setRead(messageId: Long, isRead: Boolean) =
        messageDao.setRead(messageId, isRead, System.currentTimeMillis())

    suspend fun setCustomTitle(messageId: Long, newCustomTitle: String?) = database.withTransaction {
        val msg = messageDao.getById(messageId) ?: return@withTransaction
        val cleaned = newCustomTitle?.trim()?.takeIf { it.isNotEmpty() && it != msg.title.trim() }
        val rev = revisionDao.getCurrentRevision(messageId)
        val searchBlob = PersianTextNormalizer.buildMessageSearchIndex(
            preTitle = msg.preTitle,
            title = listOfNotNull(cleaned, msg.title).joinToString(" "),
            lead = msg.lead,
            body = rev?.bodyText
        )
        messageDao.setCustomTitle(
            messageId = messageId,
            customTitle = cleaned,
            searchTextNormalized = searchBlob,
            updatedAt = maxOf(System.currentTimeMillis(), msg.updatedAt + 1L)
        )
    }

    suspend fun updateReadingPosition(
        messageId: Long,
        paragraphIndex: Int,
        charOffset: Int,
        progressFraction: Float
    ) = messageDao.updateReadingPosition(
        messageId = messageId,
        paragraphIndex = paragraphIndex,
        charOffset = charOffset,
        progressFraction = progressFraction.coerceIn(0f, 1f),
        readAt = System.currentTimeMillis()
    )

    // --- Annotations & Notes ---

    suspend fun createAnnotation(
        messageId: Long,
        sectionType: AnnotationSection,
        kind: AnnotationKind,
        color: HighlightColor,
        startOffset: Int,
        endOffset: Int,
        selectedQuote: String,
        sourceSectionText: String,
        noteText: String? = null,
        tagsCsv: String = "",
        isPinned: Boolean = false
    ): Long {
        val message = messageDao.getById(messageId) ?: return -1L
        val ctx = if (sectionType == AnnotationSection.MESSAGE || sourceSectionText.isEmpty()) {
            com.example.core.AnchorContext("", "")
        } else {
            AnnotationAnchorEngine.extractContext(sourceSectionText, startOffset, endOffset)
        }
        val now = System.currentTimeMillis()
        val noteSearch = PersianTextNormalizer.normalizeForSearch(
            listOfNotNull(noteText, tagsCsv, selectedQuote).joinToString(" ")
        )
        return annotationDao.insert(
            AnnotationEntity(
                uuid = UUID.randomUUID().toString(),
                messageId = messageId,
                revisionId = message.currentRevisionId,
                sectionType = sectionType.name,
                kind = kind.name,
                colorKey = color.key,
                startOffset = startOffset,
                endOffset = endOffset,
                selectedQuote = selectedQuote,
                prefixContext = ctx.prefixContext,
                suffixContext = ctx.suffixContext,
                anchorStatus = AnchorStatus.EXACT.name,
                noteText = noteText,
                noteSearchNormalized = noteSearch,
                tagsCsv = tagsCsv,
                isPinned = isPinned,
                isDeleted = false,
                createdAt = now,
                updatedAt = now
            )
        )
    }

    suspend fun updateAnnotationContent(
        annotationId: Long,
        noteText: String?,
        tagsCsv: String,
        color: HighlightColor? = null,
        kind: AnnotationKind? = null,
        isPinned: Boolean? = null
    ) {
        val existing = annotationDao.getById(annotationId) ?: return
        val newNote = noteText
        val newColor = color?.key ?: existing.colorKey
        val newKind = kind?.name ?: existing.kind
        val newPinned = isPinned ?: existing.isPinned
        val searchNorm = PersianTextNormalizer.normalizeForSearch(
            listOfNotNull(newNote, tagsCsv, existing.selectedQuote).joinToString(" ")
        )
        annotationDao.update(
            existing.copy(
                noteText = newNote,
                tagsCsv = tagsCsv,
                colorKey = newColor,
                kind = newKind,
                isPinned = newPinned,
                noteSearchNormalized = searchNorm,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    /** Removes color ONLY; if a note is attached, converts cleanly to NOTE without losing text! */
    suspend fun removeHighlightColor(annotationId: Long) {
        val existing = annotationDao.getById(annotationId) ?: return
        if (!existing.noteText.isNullOrBlank()) {
            annotationDao.update(
                existing.copy(
                    colorKey = HighlightColor.NONE.key,
                    kind = AnnotationKind.NOTE.name,
                    updatedAt = System.currentTimeMillis()
                )
            )
        } else {
            annotationDao.setDeleted(annotationId, true, System.currentTimeMillis())
        }
    }

    suspend fun setAnnotationColor(annotationId: Long, color: HighlightColor) {
        val existing = annotationDao.getById(annotationId) ?: return
        annotationDao.update(
            existing.copy(
                colorKey = color.key,
                kind = if (existing.kind == AnnotationKind.NOTE.name && color != HighlightColor.NONE) {
                    AnnotationKind.HIGHLIGHT.name
                } else {
                    existing.kind
                },
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun setAnnotationPinned(annotationId: Long, pinned: Boolean) =
        annotationDao.setPinned(annotationId, pinned, System.currentTimeMillis())

    suspend fun softDeleteAnnotation(annotationId: Long) =
        annotationDao.setDeleted(annotationId, true, System.currentTimeMillis())

    suspend fun restoreAnnotation(annotationId: Long) =
        annotationDao.setDeleted(annotationId, false, System.currentTimeMillis())

    /** Manual re-attachment for NEEDS_REVIEW annotations. */
    suspend fun manuallyReattachAnnotation(
        annotationId: Long,
        newStartOffset: Int,
        newEndOffset: Int,
        newBodyText: String
    ) {
        val existing = annotationDao.getById(annotationId) ?: return
        val msg = messageDao.getById(existing.messageId) ?: return
        val safeStart = newStartOffset.coerceIn(0, newBodyText.length)
        val safeEnd = newEndOffset.coerceIn(safeStart, newBodyText.length)
        val quote = newBodyText.substring(safeStart, safeEnd)
        val ctx = AnnotationAnchorEngine.extractContext(newBodyText, safeStart, safeEnd)
        annotationDao.update(
            existing.copy(
                revisionId = msg.currentRevisionId,
                startOffset = safeStart,
                endOffset = safeEnd,
                selectedQuote = quote,
                prefixContext = ctx.prefixContext,
                suffixContext = ctx.suffixContext,
                anchorStatus = AnchorStatus.EXACT.name,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    // --- Offline Search ---

    suspend fun searchOffline(rawQuery: String): List<SearchResultItem> {
        val normQuery = PersianTextNormalizer.normalizeForSearch(rawQuery)
        if (normQuery.length < 2) return emptyList()

        val results = mutableListOf<SearchResultItem>()
        val seenMessageIds = mutableSetOf<Long>()

        val matchingMessages = messageDao.searchMessages(normQuery)
        for (msg in matchingMessages) {
            val rev = revisionDao.getCurrentRevision(msg.id)
            val titleSnippet = PersianTextNormalizer.extractSnippet(msg.displayTitle, rawQuery)
                ?: PersianTextNormalizer.extractSnippet(msg.title, rawQuery)
            val leadSnippet = PersianTextNormalizer.extractSnippet(msg.lead, rawQuery)
            val bodySnippet = PersianTextNormalizer.extractSnippet(rev?.bodyText, rawQuery)
            val preTitleSnippet = PersianTextNormalizer.extractSnippet(msg.preTitle, rawQuery)

            val (label, snippet, offset) = when {
                bodySnippet != null -> Triple(
                    "متن پیام",
                    bodySnippet,
                    PersianTextNormalizer.findFirstMatchOffset(rev?.bodyText, rawQuery)
                )
                titleSnippet != null -> Triple("عنوان", titleSnippet, null)
                leadSnippet != null -> Triple("توضیحات", leadSnippet, null)
                preTitleSnippet != null -> Triple("روتیتر", preTitleSnippet, null)
                else -> Triple("متن پیام", msg.displayTitle, null)
            }
            seenMessageIds.add(msg.id)
            results.add(
                SearchResultItem(
                    message = msg,
                    matchSourceLabel = label,
                    snippet = snippet,
                    matchOffsetInBody = offset
                )
            )
        }

        // Also search inside notes and quotes
        val matchingNotes = annotationDao.searchAnnotations(normQuery, rawQuery.trim())
        for (ann in matchingNotes) {
            val msg = messageDao.getById(ann.messageId) ?: continue
            val snippet = PersianTextNormalizer.extractSnippet(ann.noteText, rawQuery)
                ?: PersianTextNormalizer.extractSnippet(ann.selectedQuote, rawQuery)
                ?: ann.noteText.orEmpty().ifBlank { ann.selectedQuote }
            results.add(
                SearchResultItem(
                    message = msg,
                    matchSourceLabel = "یادداشت",
                    snippet = snippet,
                    matchOffsetInBody = if (ann.sectionType == AnnotationSection.BODY.name) ann.startOffset else null,
                    matchedAnnotationId = ann.id
                )
            )
        }

        return results
    }

    /** Used by BackupManager when importing JSON safely. */
    suspend fun getAnnotationByUuid(uuid: String): AnnotationEntity? = annotationDao.getByUuid(uuid)

    suspend fun insertRawAnnotation(entity: AnnotationEntity): Long = annotationDao.insert(entity)

    suspend fun updateRawAnnotation(entity: AnnotationEntity) = annotationDao.update(entity)

    suspend fun ensureMessageStubForImport(
        sourceKey: String,
        canonicalUrl: String,
        title: String,
        dateFormatted: String
    ): MessageEntity {
        messageDao.getBySourceKey(sourceKey)?.let { return it }
        val jalali = JalaliCalendar.parse(dateFormatted)
        val now = System.currentTimeMillis()
        val id = messageDao.insert(
            MessageEntity(
                sourceKey = sourceKey,
                cid = sourceKey.substringAfter("rahbar.ir:", "").takeIf { it.isNotBlank() && it.all(Char::isDigit) },
                canonicalUrl = canonicalUrl,
                title = title,
                jalaliYear = jalali?.year,
                jalaliMonth = jalali?.month,
                jalaliDay = jalali?.day,
                sortKey = jalali?.sortKey ?: 0,
                dateFormatted = jalali?.formatPersian() ?: dateFormatted,
                seasonCode = jalali?.season?.code,
                dateNeedsReview = jalali == null,
                contentStatus = ContentStatus.PENDING.name,
                firstSeenAt = now,
                updatedAt = now,
                searchTextNormalized = PersianTextNormalizer.normalizeForSearch(title)
            )
        )
        queueDao.upsert(
            DownloadQueueEntity(
                messageId = id,
                priority = 0,
                status = QueueStatus.QUEUED.name,
                createdAt = now,
                updatedAt = now
            )
        )
        return messageDao.getById(id)!!
    }

    companion object {
        const val MAX_AUTO_RETRIES = 4

        fun computeBackoffMs(attempts: Int): Long {
            val baseMs = 4_000L
            val multiplier = 1L shl (attempts - 1).coerceIn(0, 5)
            return (baseMs * multiplier).coerceAtMost(120_000L)
        }

        fun sha256(input: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }

        fun aiArchiveDocId(question: String, createdAt: Long): String =
            sha256("$createdAt|${question.trim()}").take(40)
    }
}
