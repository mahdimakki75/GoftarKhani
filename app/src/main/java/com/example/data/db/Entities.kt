package com.example.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

enum class ContentStatus {
    PENDING,
    FETCHING,
    SAVED,
    FAILED,
    NEEDS_REVIEW
}

enum class QueueStatus {
    QUEUED,
    IN_PROGRESS,
    COMPLETED,
    FAILED,
    PAUSED_BLOCKED
}

enum class AnnotationSection {
    PRE_TITLE,
    TITLE,
    LEAD,
    BODY,
    MESSAGE
}

enum class AnnotationKind {
    HIGHLIGHT,
    UNDERLINE,
    NOTE
}

enum class HighlightColor(val key: String, val labelFa: String) {
    NONE("NONE", "بدون رنگ"),
    YELLOW("YELLOW", "زرد"),
    MINT("MINT", "نعنایی"),
    BLUE("BLUE", "آبی"),
    PINK("PINK", "صورتی"),
    PURPLE("PURPLE", "بنفش");

    companion object {
        fun fromKey(key: String?): HighlightColor =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: NONE

        val selectableColors: List<HighlightColor> = listOf(YELLOW, MINT, BLUE, PINK, PURPLE)
    }
}

enum class AnchorStatus {
    EXACT,
    RELOCATED,
    NEEDS_REVIEW
}

@Entity(
    tableName = "messages",
    indices = [
        Index(value = ["sourceKey"], unique = true),
        Index(value = ["sortKey", "listOrderIndex"]),
        Index(value = ["jalaliYear", "seasonCode"]),
        Index(value = ["dateNeedsReview"]),
        Index(value = ["isBookmarked"]),
        Index(value = ["isRead"])
    ]
)
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sourceKey: String,
    val cid: String? = null,
    val canonicalUrl: String,
    val preTitle: String? = null,
    val title: String,
    val lead: String? = null,
    val jalaliYear: Int? = null,
    val jalaliMonth: Int? = null,
    val jalaliDay: Int? = null,
    val sortKey: Int = 0,
    val dateFormatted: String = "",
    val seasonCode: Int? = null,
    val dateNeedsReview: Boolean = false,
    val dateConflictNote: String? = null,
    val listOrderIndex: Int = 0,
    val listSignature: String = "",
    val etag: String? = null,
    val lastModified: String? = null,
    val isRead: Boolean = false,
    val isBookmarked: Boolean = false,
    val contentStatus: String = ContentStatus.PENDING.name,
    val lastError: String? = null,
    val retryCount: Int = 0,
    val lastFetchedAt: Long? = null,
    val firstSeenAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val currentRevisionId: Long? = null,
    val searchTextNormalized: String = "",
    val readingParagraphIndex: Int = 0,
    val readingCharOffset: Int = 0,
    val readingProgressFraction: Float = 0f,
    val lastReadAt: Long? = null,
    val customTitle: String? = null
) {
    val displayTitle: String
        get() = customTitle?.takeIf { it.isNotBlank() } ?: title
}

@Entity(
    tableName = "message_revisions",
    foreignKeys = [
        ForeignKey(
            entity = MessageEntity::class,
            parentColumns = ["id"],
            childColumns = ["messageId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["messageId", "revisionNumber"], unique = true),
        Index(value = ["messageId", "isCurrent"])
    ]
)
data class MessageRevisionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val messageId: Long,
    val revisionNumber: Int,
    val preTitle: String? = null,
    val title: String,
    val lead: String? = null,
    val bodyText: String,
    val contentHash: String,
    val capturedAt: Long = System.currentTimeMillis(),
    val isCurrent: Boolean = true
)

@Entity(
    tableName = "download_queue",
    foreignKeys = [
        ForeignKey(
            entity = MessageEntity::class,
            parentColumns = ["id"],
            childColumns = ["messageId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["status", "priority", "nextRetryAtMs"])
    ]
)
data class DownloadQueueEntity(
    @PrimaryKey val messageId: Long,
    val priority: Int = 0,
    val status: String = QueueStatus.QUEUED.name,
    val attempts: Int = 0,
    val nextRetryAtMs: Long = 0L,
    val lastError: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "annotations",
    foreignKeys = [
        ForeignKey(
            entity = MessageEntity::class,
            parentColumns = ["id"],
            childColumns = ["messageId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["uuid"], unique = true),
        Index(value = ["messageId", "isDeleted"]),
        Index(value = ["isDeleted", "isPinned", "updatedAt"])
    ]
)
data class AnnotationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uuid: String,
    val messageId: Long,
    val revisionId: Long? = null,
    val sectionType: String = AnnotationSection.BODY.name,
    val kind: String = AnnotationKind.HIGHLIGHT.name,
    val colorKey: String = HighlightColor.YELLOW.key,
    val startOffset: Int = 0,
    val endOffset: Int = 0,
    val selectedQuote: String = "",
    val prefixContext: String = "",
    val suffixContext: String = "",
    val anchorStatus: String = AnchorStatus.EXACT.name,
    val noteText: String? = null,
    val noteSearchNormalized: String = "",
    val tagsCsv: String = "",
    val isPinned: Boolean = false,
    val isDeleted: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "sync_logs")
data class SyncLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val eventType: String,
    val message: String,
    val details: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "sync_status")
data class SyncStatusEntity(
    @PrimaryKey val id: Int = 1,
    val lastSuccessfulListCheckAt: Long? = null,
    val lastAttemptAt: Long? = null,
    val listEtag: String? = null,
    val listLastModified: String? = null,
    val lastState: String = "IDLE",
    val lastErrorMessage: String? = null,
    val lastErrorDetail: String? = null,
    val totalInLastList: Int = 0,
    val conflictsCount: Int = 0
)

@Entity(
    tableName = "saved_ai_qa",
    indices = [
        Index(value = ["createdAt"])
    ]
)
data class SavedAiQaEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val question: String,
    val answerText: String,
    val modelLabel: String,
    val sourcesJson: String = "[]",
    val createdAt: Long = System.currentTimeMillis()
)

/** Query projection for dynamic season folders. */
data class SeasonFolderRow(
    val jalaliYear: Int?,
    val seasonCode: Int?,
    val dateNeedsReview: Boolean,
    val totalCount: Int,
    val unreadCount: Int
)

/** Query projection joining annotations with parent message metadata. */
data class AnnotationWithMessage(
    val id: Long,
    val uuid: String,
    val messageId: Long,
    val sourceKey: String,
    val messageTitle: String,
    val messageDateFormatted: String,
    val messageYear: Int?,
    val messageSeasonCode: Int?,
    val messageUrl: String,
    val sectionType: String,
    val kind: String,
    val colorKey: String,
    val startOffset: Int,
    val endOffset: Int,
    val selectedQuote: String,
    val prefixContext: String,
    val suffixContext: String,
    val anchorStatus: String,
    val noteText: String?,
    val tagsCsv: String,
    val isPinned: Boolean,
    val createdAt: Long,
    val updatedAt: Long
)

/** Query projection for content status counts. */
data class ArchiveCounts(
    val totalCount: Int,
    val savedCount: Int,
    val pendingCount: Int,
    val failedCount: Int,
    val unreadCount: Int,
    val needsReviewCount: Int
)
