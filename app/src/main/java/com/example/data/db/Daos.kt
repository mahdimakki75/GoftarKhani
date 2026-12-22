package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE sourceKey = :sourceKey LIMIT 1")
    suspend fun getBySourceKey(sourceKey: String): MessageEntity?

    @Query("SELECT * FROM messages WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): MessageEntity?

    @Query("SELECT * FROM messages WHERE id = :id LIMIT 1")
    fun observeById(id: Long): Flow<MessageEntity?>

    @Query("SELECT * FROM messages WHERE sourceKey = :sourceKey LIMIT 1")
    fun observeBySourceKey(sourceKey: String): Flow<MessageEntity?>

    @Query("SELECT * FROM messages ORDER BY dateNeedsReview ASC, sortKey DESC, listOrderIndex ASC")
    suspend fun getAllMessages(): List<MessageEntity>

    @Query("SELECT * FROM messages ORDER BY dateNeedsReview ASC, sortKey DESC, listOrderIndex ASC")
    fun observeAllMessages(): Flow<List<MessageEntity>>

    @Query(
        """
        SELECT jalaliYear, seasonCode, dateNeedsReview,
               COUNT(*) AS totalCount,
               SUM(CASE WHEN isRead = 0 THEN 1 ELSE 0 END) AS unreadCount
        FROM messages
        GROUP BY jalaliYear, seasonCode, dateNeedsReview
        ORDER BY dateNeedsReview ASC, jalaliYear DESC, seasonCode DESC
        """
    )
    fun observeSeasonFolders(): Flow<List<SeasonFolderRow>>

    @Query(
        """
        SELECT * FROM messages
        WHERE (:dateNeedsReview = 1 AND dateNeedsReview = 1)
           OR (:dateNeedsReview = 0 AND dateNeedsReview = 0 AND jalaliYear = :year AND seasonCode = :seasonCode)
        ORDER BY sortKey DESC, listOrderIndex ASC
        """
    )
    fun observeMessagesInFolder(
        year: Int?,
        seasonCode: Int?,
        dateNeedsReview: Boolean
    ): Flow<List<MessageEntity>>

    @Query(
        """
        SELECT * FROM messages
        WHERE isBookmarked = 1
        ORDER BY dateNeedsReview ASC, sortKey DESC, listOrderIndex ASC
        """
    )
    fun observeBookmarkedMessages(): Flow<List<MessageEntity>>

    @Query(
        """
        SELECT * FROM messages
        WHERE lastReadAt IS NOT NULL
        ORDER BY lastReadAt DESC
        LIMIT 1
        """
    )
    fun observeLastReadMessage(): Flow<MessageEntity?>

    @Query(
        """
        SELECT COUNT(*) AS totalCount,
               SUM(CASE WHEN contentStatus = 'SAVED' THEN 1 ELSE 0 END) AS savedCount,
               SUM(CASE WHEN contentStatus IN ('PENDING', 'FETCHING') THEN 1 ELSE 0 END) AS pendingCount,
               SUM(CASE WHEN contentStatus IN ('FAILED', 'NEEDS_REVIEW') THEN 1 ELSE 0 END) AS failedCount,
               SUM(CASE WHEN isRead = 0 THEN 1 ELSE 0 END) AS unreadCount,
               SUM(CASE WHEN dateNeedsReview = 1 THEN 1 ELSE 0 END) AS needsReviewCount
        FROM messages
        """
    )
    fun observeArchiveCounts(): Flow<ArchiveCounts>

    @Query("SELECT * FROM messages WHERE searchTextNormalized LIKE '%' || :normalizedQuery || '%' ORDER BY dateNeedsReview ASC, sortKey DESC, listOrderIndex ASC LIMIT 200")
    suspend fun searchMessages(normalizedQuery: String): List<MessageEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(message: MessageEntity): Long

    @Update
    suspend fun update(message: MessageEntity)

    @Query("UPDATE messages SET isBookmarked = :bookmarked, updatedAt = :updatedAt WHERE id = :messageId")
    suspend fun setBookmarked(messageId: Long, bookmarked: Boolean, updatedAt: Long)

    @Query("UPDATE messages SET isRead = :isRead, updatedAt = :updatedAt WHERE id = :messageId")
    suspend fun setRead(messageId: Long, isRead: Boolean, updatedAt: Long)

    @Query("UPDATE messages SET customTitle = :customTitle, searchTextNormalized = :searchTextNormalized, updatedAt = :updatedAt WHERE id = :messageId")
    suspend fun setCustomTitle(messageId: Long, customTitle: String?, searchTextNormalized: String, updatedAt: Long)

    @Query(
        """
        UPDATE messages
        SET readingParagraphIndex = :paragraphIndex,
            readingCharOffset = :charOffset,
            readingProgressFraction = :progressFraction,
            lastReadAt = :readAt
        WHERE id = :messageId
        """
    )
    suspend fun updateReadingPosition(
        messageId: Long,
        paragraphIndex: Int,
        charOffset: Int,
        progressFraction: Float,
        readAt: Long
    )

    @Query("UPDATE messages SET contentStatus = :status, lastError = :error, updatedAt = :updatedAt WHERE id = :messageId")
    suspend fun updateContentStatus(messageId: Long, status: String, error: String?, updatedAt: Long)

    @Query("SELECT * FROM messages WHERE sortKey <= :sortKey AND dateNeedsReview = :dateNeedsReview ORDER BY sortKey DESC, listOrderIndex ASC")
    suspend fun getNeighborsCandidate(sortKey: Int, dateNeedsReview: Boolean): List<MessageEntity>
}

@Dao
interface MessageRevisionDao {
    @Query("SELECT * FROM message_revisions WHERE messageId = :messageId AND isCurrent = 1 LIMIT 1")
    fun observeCurrentRevision(messageId: Long): Flow<MessageRevisionEntity?>

    @Query("SELECT * FROM message_revisions WHERE messageId = :messageId AND isCurrent = 1 LIMIT 1")
    suspend fun getCurrentRevision(messageId: Long): MessageRevisionEntity?

    @Query("SELECT * FROM message_revisions WHERE messageId = :messageId ORDER BY revisionNumber DESC")
    suspend fun getRevisionsForMessage(messageId: Long): List<MessageRevisionEntity>

    @Query("SELECT MAX(revisionNumber) FROM message_revisions WHERE messageId = :messageId")
    suspend fun getMaxRevisionNumber(messageId: Long): Int?

    @Query("UPDATE message_revisions SET isCurrent = 0 WHERE messageId = :messageId")
    suspend fun clearCurrentFlags(messageId: Long)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(revision: MessageRevisionEntity): Long
}

@Dao
interface DownloadQueueDao {
    @Query("SELECT * FROM download_queue WHERE messageId = :messageId LIMIT 1")
    suspend fun getByMessageId(messageId: Long): DownloadQueueEntity?

    @Query(
        """
        SELECT * FROM download_queue
        WHERE status IN ('QUEUED', 'FAILED') AND nextRetryAtMs <= :nowMs
        ORDER BY priority DESC, createdAt ASC
        LIMIT :limit
        """
    )
    suspend fun getNextBatch(nowMs: Long, limit: Int): List<DownloadQueueEntity>

    @Query("SELECT COUNT(*) FROM download_queue WHERE status IN ('QUEUED', 'IN_PROGRESS')")
    suspend fun getPendingCount(): Int

    @Query("SELECT COUNT(*) FROM download_queue WHERE status = 'FAILED'")
    suspend fun getFailedCount(): Int

    @Query("SELECT * FROM download_queue WHERE status IN ('QUEUED', 'IN_PROGRESS', 'FAILED', 'PAUSED_BLOCKED')")
    fun observeActiveQueue(): Flow<List<DownloadQueueEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: DownloadQueueEntity)

    @Query("UPDATE download_queue SET status = 'QUEUED', attempts = 0, nextRetryAtMs = 0, lastError = NULL, updatedAt = :nowMs WHERE status IN ('FAILED', 'PAUSED_BLOCKED') OR (status = 'QUEUED' AND nextRetryAtMs > 0)")
    suspend fun resetFailedAndBlocked(nowMs: Long)

    @Query("UPDATE download_queue SET status = 'QUEUED', priority = :priority, nextRetryAtMs = 0, updatedAt = :nowMs WHERE messageId = :messageId")
    suspend fun prioritize(messageId: Long, priority: Int, nowMs: Long)

    @Query("UPDATE download_queue SET status = 'QUEUED', nextRetryAtMs = 0, updatedAt = :nowMs WHERE status = 'IN_PROGRESS'")
    suspend fun recoverInProgress(nowMs: Long)

    @Query("UPDATE download_queue SET status = 'PAUSED_BLOCKED', lastError = :reason, updatedAt = :nowMs WHERE status IN ('QUEUED', 'IN_PROGRESS')")
    suspend fun pauseAllBlocked(reason: String, nowMs: Long)
}

@Dao
interface AnnotationDao {
    @Query("SELECT * FROM annotations WHERE messageId = :messageId AND isDeleted = 0 ORDER BY isPinned DESC, startOffset ASC, createdAt ASC")
    fun observeForMessage(messageId: Long): Flow<List<AnnotationEntity>>

    @Query("SELECT * FROM annotations WHERE messageId = :messageId AND isDeleted = 0")
    suspend fun getActiveForMessage(messageId: Long): List<AnnotationEntity>

    @Query("SELECT * FROM annotations WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): AnnotationEntity?

    @Query("SELECT * FROM annotations WHERE uuid = :uuid LIMIT 1")
    suspend fun getByUuid(uuid: String): AnnotationEntity?

    @Query("SELECT * FROM annotations WHERE isDeleted = 0 ORDER BY updatedAt DESC")
    suspend fun getAllActive(): List<AnnotationEntity>

    @Query("SELECT * FROM annotations ORDER BY updatedAt DESC")
    suspend fun getAllIncludingDeleted(): List<AnnotationEntity>

    @Query(
        """
        SELECT a.id, a.uuid, a.messageId, m.sourceKey, COALESCE(NULLIF(m.customTitle, ''), m.title) AS messageTitle,
               m.dateFormatted AS messageDateFormatted, m.jalaliYear AS messageYear,
               m.seasonCode AS messageSeasonCode, m.canonicalUrl AS messageUrl,
               a.sectionType, a.kind, a.colorKey, a.startOffset, a.endOffset,
               a.selectedQuote, a.prefixContext, a.suffixContext, a.anchorStatus,
               a.noteText, a.tagsCsv, a.isPinned, a.createdAt, a.updatedAt
        FROM annotations a
        INNER JOIN messages m ON m.id = a.messageId
        WHERE a.isDeleted = 0
        ORDER BY a.isPinned DESC, a.updatedAt DESC
        """
    )
    fun observeAllWithMessages(): Flow<List<AnnotationWithMessage>>

    @Query(
        """
        SELECT a.id, a.uuid, a.messageId, m.sourceKey, COALESCE(NULLIF(m.customTitle, ''), m.title) AS messageTitle,
               m.dateFormatted AS messageDateFormatted, m.jalaliYear AS messageYear,
               m.seasonCode AS messageSeasonCode, m.canonicalUrl AS messageUrl,
               a.sectionType, a.kind, a.colorKey, a.startOffset, a.endOffset,
               a.selectedQuote, a.prefixContext, a.suffixContext, a.anchorStatus,
               a.noteText, a.tagsCsv, a.isPinned, a.createdAt, a.updatedAt
        FROM annotations a
        INNER JOIN messages m ON m.id = a.messageId
        WHERE a.isDeleted = 0
          AND (a.noteSearchNormalized LIKE '%' || :normalizedQuery || '%'
               OR a.selectedQuote LIKE '%' || :rawQuery || '%')
        ORDER BY a.isPinned DESC, a.updatedAt DESC
        LIMIT 200
        """
    )
    suspend fun searchAnnotations(normalizedQuery: String, rawQuery: String): List<AnnotationWithMessage>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(annotation: AnnotationEntity): Long

    @Update
    suspend fun update(annotation: AnnotationEntity)

    @Query("UPDATE annotations SET isDeleted = :deleted, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setDeleted(id: Long, deleted: Boolean, updatedAt: Long)

    @Query("UPDATE annotations SET colorKey = :colorKey, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setColor(id: Long, colorKey: String, updatedAt: Long)

    @Query("UPDATE annotations SET isPinned = :pinned, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setPinned(id: Long, pinned: Boolean, updatedAt: Long)
}

@Dao
interface SyncDao {
    @Query("SELECT * FROM sync_status WHERE id = 1 LIMIT 1")
    fun observeStatus(): Flow<SyncStatusEntity?>

    @Query("SELECT * FROM sync_status WHERE id = 1 LIMIT 1")
    suspend fun getStatus(): SyncStatusEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStatus(status: SyncStatusEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertLog(log: SyncLogEntity)

    @Query("SELECT * FROM sync_logs ORDER BY createdAt DESC LIMIT 120")
    fun observeLogs(): Flow<List<SyncLogEntity>>

    @Query("DELETE FROM sync_logs WHERE id NOT IN (SELECT id FROM sync_logs ORDER BY createdAt DESC LIMIT 200)")
    suspend fun trimOldLogs()
}

@Dao
interface SavedAiQaDao {
    @Query("SELECT * FROM saved_ai_qa ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<SavedAiQaEntity>>

    @Query("SELECT * FROM saved_ai_qa ORDER BY createdAt DESC")
    suspend fun getAll(): List<SavedAiQaEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: SavedAiQaEntity): Long

    @Query("DELETE FROM saved_ai_qa WHERE id = :id")
    suspend fun deleteById(id: Long)
}
