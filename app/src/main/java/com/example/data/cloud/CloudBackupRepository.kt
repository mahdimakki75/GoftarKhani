package com.example.data.cloud

import android.content.Context
import android.util.Log
import com.example.R
import com.example.data.db.AnnotationEntity
import com.example.data.db.MessageEntity
import com.example.data.sync.ArchiveRepository
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write"),
}

fun handleFirestoreError(
    exception: Throwable,
    operationType: OperationType,
    path: String?
): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception

    val currentUser = runCatching { FirebaseAuth.getInstance().currentUser }.getOrNull()
    val providerInfoList = currentUser?.providerData?.map { provider ->
        JSONObject().apply {
            put("providerId", provider.providerId)
            put("email", provider.email)
        }
    } ?: emptyList()

    val authInfoJson = JSONObject().apply {
        put("userId", currentUser?.uid)
        put("email", currentUser?.email)
        put("emailVerified", currentUser?.isEmailVerified)
        put("tenantId", currentUser?.tenantId)
        put("providerInfo", JSONArray(providerInfoList))
    }

    val errorInfoJson = JSONObject().apply {
        put("error", rootError.message ?: rootError.toString())
        put("operationType", operationType.value)
        put("path", path)
        put("authInfo", authInfoJson)
    }

    val jsonString = errorInfoJson.toString()
    Log.e("FirestoreError", "Firestore Error: $jsonString")
    return jsonString
}

data class CloudAnnotationRecord(
    val uuid: String,
    val sourceKey: String,
    val sectionType: String,
    val kind: String,
    val colorKey: String,
    val startOffset: Int,
    val endOffset: Int,
    val selectedQuote: String,
    val prefixContext: String,
    val suffixContext: String,
    val noteText: String?,
    val tagsCsv: String,
    val pinned: Boolean,
    val deleted: Boolean,
    val clientUpdatedAtMs: Long
)

data class CloudMessageStateRecord(
    val stateId: String,
    val sourceKey: String,
    val canonicalUrl: String,
    val title: String,
    val customTitle: String? = null,
    val dateFormatted: String,
    val read: Boolean,
    val bookmarked: Boolean,
    val readingParagraphIndex: Int,
    val readingCharOffset: Int,
    val readingProgressFraction: Float,
    val clientUpdatedAtMs: Long
)

data class CloudAiArchiveRecord(
    val qaId: String,
    val question: String,
    val answerText: String,
    val modelLabel: String,
    val sourcesJson: String,
    val deleted: Boolean,
    val itemCreatedAtMs: Long,
    val clientUpdatedAtMs: Long
)

data class CloudPreferencesRecord(
    val themeMode: String,
    val fontSizeSp: Float,
    val uiFontScale: Float,
    val lineHeightMultiplier: Float,
    val horizontalMarginDp: Int,
    val reduceTransparency: Boolean,
    val reduceMotion: Boolean,
    val ttsSpeedRate: Float,
    val ttsTonePreset: String,
    val aiModelId: String?,
    val aiThinkingLevel: String?,
    val clientUpdatedAtMs: Long
)

data class CloudBackupPayload(
    val annotations: List<CloudAnnotationRecord>,
    val messageStates: List<CloudMessageStateRecord>,
    val aiArchive: List<CloudAiArchiveRecord>,
    val preferences: CloudPreferencesRecord?
)

data class CloudBackupSummary(
    val uploadedAnnotations: Int,
    val uploadedMessageStates: Int,
    val uploadedAiArchive: Int = 0,
    val uploadedPreferences: Boolean = false,
    val syncedSourceKeys: Set<String> = emptySet(),
    val syncedAtMs: Long
)

data class CloudRestoreSummary(
    val restoredAnnotations: Int,
    val updatedAnnotations: Int,
    val restoredMessageStates: Int,
    val restoredAiArchive: Int = 0,
    val restoredPreferences: Boolean = false,
    val syncedAtMs: Long
)

/**
 * Private per-user Firestore cloud backup repository.
 * Strictly gated behind Google Sign-In and scoped under `/users/{uid}/...`.
 * Always initialized with the named database ID from R.string.firestore_database_id.
 */
class CloudBackupRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireOwner(expectedUserId: String): String {
        val uid = auth.currentUser?.uid
            ?: error("ابتدا با حساب گوگل وارد شوید.")
        check(uid == expectedUserId) { "حساب کاربری تغییر کرده است." }
        return uid
    }

    /**
     * Uploads local annotations, message states (read / bookmarked / customTitle / reading progress),
     * saved AI archive items (plus tombstones for deleted items), and app preferences
     * to `/users/{uid}/...` preserving immutable `createdAt`, `userId`, and `sourceKey`.
     */
    suspend fun pushBackup(
        userId: String,
        annotations: List<AnnotationEntity>,
        messagesById: Map<Long, MessageEntity>,
        allMessages: List<MessageEntity>,
        savedAiQa: List<com.example.data.db.SavedAiQaEntity> = emptyList(),
        deletedAiArchiveIds: Set<String> = emptySet(),
        previouslySyncedSourceKeys: Set<String> = emptySet(),
        preferences: CloudPreferencesRecord? = null,
        autoBackupEnabled: Boolean
    ): Result<CloudBackupSummary> {
        val rootPath = "users/$userId"
        return try {
            val uid = requireOwner(userId)
            val userDocRef = db.collection("users").document(uid)
            val annCol = userDocRef.collection("annotations")
            val stateCol = userDocRef.collection("messageStates")
            val aiCol = userDocRef.collection("aiArchive")
            val prefDocRef = userDocRef.collection("preferences").document("app")

            var uploadedAnnotations = 0
            for (ann in annotations) {
                val msg = messagesById[ann.messageId] ?: continue
                val safeUuid = sanitizeDocId(ann.uuid)
                val safeSourceKey = msg.sourceKey.take(200)
                if (safeSourceKey.isBlank()) continue
                val safeStart = ann.startOffset.coerceIn(0, 2_000_000)
                val safeEnd = ann.endOffset.coerceIn(safeStart, 2_000_000)
                val docRef = annCol.document(safeUuid)
                val existing = docRef.get().await()

                val baseMap = mutableMapOf<String, Any>(
                    "sectionType" to allowedSection(ann.sectionType),
                    "kind" to allowedKind(ann.kind),
                    "colorKey" to allowedColor(ann.colorKey),
                    "startOffset" to safeStart,
                    "endOffset" to safeEnd,
                    "selectedQuote" to ann.selectedQuote.take(10_000),
                    "prefixContext" to ann.prefixContext.take(500),
                    "suffixContext" to ann.suffixContext.take(500),
                    "tagsCsv" to ann.tagsCsv.take(500),
                    "pinned" to ann.isPinned,
                    "deleted" to ann.isDeleted,
                    "clientUpdatedAtMs" to ann.updatedAt.coerceAtLeast(0L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                val note = ann.noteText?.take(20_000)
                if (note != null) {
                    baseMap["noteText"] = note
                }

                if (existing.exists()) {
                    val remoteUpdatedMs = existing.getLong("clientUpdatedAtMs") ?: 0L
                    val differs =
                        existing.getBoolean("deleted") != ann.isDeleted ||
                            existing.getBoolean("pinned") != ann.isPinned ||
                            existing.getString("colorKey") != allowedColor(ann.colorKey) ||
                            existing.getString("kind") != allowedKind(ann.kind) ||
                            existing.getString("noteText") != note
                    if (ann.updatedAt >= remoteUpdatedMs || differs) {
                        if (note == null && existing.contains("noteText")) {
                            baseMap["noteText"] = FieldValue.delete()
                        }
                        docRef.update(baseMap).await()
                        uploadedAnnotations++
                    }
                } else {
                    baseMap["userId"] = uid
                    baseMap["sourceKey"] = safeSourceKey
                    baseMap["createdAt"] = FieldValue.serverTimestamp()
                    docRef.set(baseMap).await()
                    uploadedAnnotations++
                }
            }

            // Push messages with user effort OR previously synced sourceKeys (so un-ticking isRead syncs!)
            val statefulMessages = allMessages.filter {
                it.isRead ||
                    it.isBookmarked ||
                    !it.customTitle.isNullOrBlank() ||
                    it.readingProgressFraction > 0.01f ||
                    it.readingParagraphIndex > 0 ||
                    it.sourceKey in previouslySyncedSourceKeys
            }
            val syncedSourceKeys = mutableSetOf<String>()
            var uploadedStates = 0
            for (msg in statefulMessages) {
                val stateId = ArchiveRepository.sha256(msg.sourceKey).take(40)
                val docRef = stateCol.document(stateId)
                val existing = docRef.get().await()
                val safeCustomTitle = msg.customTitle?.trim()?.take(400)?.takeIf { it.isNotEmpty() }

                val baseMap = mutableMapOf<String, Any>(
                    "canonicalUrl" to msg.canonicalUrl.take(400),
                    "title" to msg.title.take(400),
                    "dateFormatted" to msg.dateFormatted.take(64),
                    "read" to msg.isRead,
                    "bookmarked" to msg.isBookmarked,
                    "readingParagraphIndex" to msg.readingParagraphIndex.coerceIn(0, 50_000),
                    "readingCharOffset" to msg.readingCharOffset.coerceIn(0, 2_000_000),
                    "readingProgressFraction" to msg.readingProgressFraction.coerceIn(0f, 1f).toDouble(),
                    "clientUpdatedAtMs" to msg.updatedAt.coerceAtLeast(0L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (safeCustomTitle != null) {
                    baseMap["customTitle"] = safeCustomTitle
                }

                if (existing.exists()) {
                    val remoteRead = existing.getBoolean("read") ?: false
                    val remoteBookmarked = existing.getBoolean("bookmarked") ?: false
                    val remoteCustomTitle = existing.getString("customTitle")?.trim()?.takeIf { it.isNotEmpty() }
                    val remoteProgress = (existing.getDouble("readingProgressFraction") ?: 0.0).toFloat()
                    val remoteUpdatedMs = existing.getLong("clientUpdatedAtMs") ?: 0L
                    val differs =
                        remoteRead != msg.isRead ||
                            remoteBookmarked != msg.isBookmarked ||
                            remoteCustomTitle != safeCustomTitle ||
                            kotlin.math.abs(remoteProgress - msg.readingProgressFraction) > 0.01f
                    if (differs || msg.updatedAt > remoteUpdatedMs) {
                        if (differs && msg.updatedAt < remoteUpdatedMs) {
                            baseMap["clientUpdatedAtMs"] = remoteUpdatedMs + 1L
                        }
                        if (safeCustomTitle == null && existing.contains("customTitle")) {
                            baseMap["customTitle"] = FieldValue.delete()
                        }
                        docRef.update(baseMap).await()
                        uploadedStates++
                    }
                } else {
                    baseMap["userId"] = uid
                    baseMap["sourceKey"] = msg.sourceKey.take(200)
                    baseMap["createdAt"] = FieldValue.serverTimestamp()
                    docRef.set(baseMap).await()
                    uploadedStates++
                }
                syncedSourceKeys.add(msg.sourceKey)
            }

            // Push saved AI archive entries + tombstones for deleted ones
            var uploadedAiArchive = 0
            val activeQaIds = mutableSetOf<String>()
            for (qa in savedAiQa) {
                val qaId = ArchiveRepository.aiArchiveDocId(qa.question, qa.createdAt)
                activeQaIds.add(qaId)
                val docRef = aiCol.document(qaId)
                val existing = docRef.get().await()
                val baseMap = mutableMapOf<String, Any>(
                    "question" to qa.question.take(4_000),
                    "answerText" to qa.answerText.take(40_000),
                    "modelLabel" to qa.modelLabel.take(200),
                    "sourcesJson" to qa.sourcesJson.take(20_000),
                    "deleted" to false,
                    "itemCreatedAtMs" to qa.createdAt.coerceAtLeast(0L),
                    "clientUpdatedAtMs" to qa.createdAt.coerceAtLeast(0L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (!existing.exists()) {
                    baseMap["userId"] = uid
                    baseMap["createdAt"] = FieldValue.serverTimestamp()
                    docRef.set(baseMap).await()
                    uploadedAiArchive++
                } else if (existing.getBoolean("deleted") == true) {
                    docRef.update(baseMap).await()
                    uploadedAiArchive++
                }
            }
            for (deletedId in deletedAiArchiveIds) {
                if (deletedId in activeQaIds) continue
                val safeId = sanitizeDocId(deletedId)
                val docRef = aiCol.document(safeId)
                val existing = docRef.get().await()
                if (existing.exists() && existing.getBoolean("deleted") != true) {
                    docRef.update(
                        mapOf(
                            "deleted" to true,
                            "clientUpdatedAtMs" to System.currentTimeMillis(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                    uploadedAiArchive++
                }
            }

            // Push app preferences
            var uploadedPrefs = false
            if (preferences != null) {
                val existingPref = prefDocRef.get().await()
                val prefMap = mutableMapOf<String, Any>(
                    "themeMode" to allowedThemeMode(preferences.themeMode),
                    "fontSizeSp" to preferences.fontSizeSp.coerceIn(13f, 28f).toDouble(),
                    "uiFontScale" to preferences.uiFontScale.coerceIn(0.85f, 1.35f).toDouble(),
                    "lineHeightMultiplier" to preferences.lineHeightMultiplier.coerceIn(1.35f, 2.3f).toDouble(),
                    "horizontalMarginDp" to preferences.horizontalMarginDp.coerceIn(12, 40),
                    "reduceTransparency" to preferences.reduceTransparency,
                    "reduceMotion" to preferences.reduceMotion,
                    "ttsSpeedRate" to preferences.ttsSpeedRate.coerceIn(0.75f, 2.0f).toDouble(),
                    "ttsTonePreset" to preferences.ttsTonePreset.take(64),
                    "clientUpdatedAtMs" to preferences.clientUpdatedAtMs.coerceAtLeast(0L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (!preferences.aiModelId.isNullOrBlank()) {
                    prefMap["aiModelId"] = preferences.aiModelId.take(100)
                }
                if (!preferences.aiThinkingLevel.isNullOrBlank()) {
                    prefMap["aiThinkingLevel"] = preferences.aiThinkingLevel.take(40)
                }
                if (existingPref.exists()) {
                    val remoteUpdatedMs = existingPref.getLong("clientUpdatedAtMs") ?: 0L
                    if (preferences.clientUpdatedAtMs > remoteUpdatedMs) {
                        prefDocRef.update(prefMap).await()
                        uploadedPrefs = true
                    }
                } else {
                    prefMap["userId"] = uid
                    prefMap["createdAt"] = FieldValue.serverTimestamp()
                    prefDocRef.set(prefMap).await()
                    uploadedPrefs = true
                }
            }

            // Update metadata summary doc
            val metaSnap = userDocRef.get().await()
            val metaPayload = mutableMapOf<String, Any>(
                "autoBackupEnabled" to autoBackupEnabled,
                "lastBackupAt" to FieldValue.serverTimestamp(),
                "annotationsCount" to annotations.count { !it.isDeleted }.coerceIn(0, 100_000),
                "messageStatesCount" to statefulMessages.size.coerceIn(0, 100_000),
                "aiArchiveCount" to savedAiQa.size.coerceIn(0, 100_000),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (metaSnap.exists()) {
                userDocRef.update(metaPayload).await()
            } else {
                metaPayload["userId"] = uid
                metaPayload["createdAt"] = FieldValue.serverTimestamp()
                userDocRef.set(metaPayload).await()
            }

            Result.success(
                CloudBackupSummary(
                    uploadedAnnotations = uploadedAnnotations,
                    uploadedMessageStates = uploadedStates,
                    uploadedAiArchive = uploadedAiArchive,
                    uploadedPreferences = uploadedPrefs,
                    syncedSourceKeys = syncedSourceKeys,
                    syncedAtMs = System.currentTimeMillis()
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, rootPath)
            Result.failure(e)
        }
    }

    /** Reads all cloud backup records using ESTIMATE server timestamps and safe numeric coercion. */
    suspend fun fetchBackup(
        userId: String
    ): Result<CloudBackupPayload> {
        val annPath = "users/$userId/annotations"
        return try {
            val uid = requireOwner(userId)
            val userDocRef = db.collection("users").document(uid)

            val annSnap = userDocRef.collection("annotations").get().await()
            val cloudAnnotations = annSnap.documents.mapNotNull { doc ->
                val data = doc.data ?: return@mapNotNull null
                val sourceKey = (data["sourceKey"] as? String)?.takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                doc.getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                CloudAnnotationRecord(
                    uuid = doc.id,
                    sourceKey = sourceKey,
                    sectionType = allowedSection(data["sectionType"] as? String),
                    kind = allowedKind(data["kind"] as? String),
                    colorKey = allowedColor(data["colorKey"] as? String),
                    startOffset = (data["startOffset"] as? Number)?.toInt() ?: 0,
                    endOffset = (data["endOffset"] as? Number)?.toInt() ?: 0,
                    selectedQuote = data["selectedQuote"] as? String ?: "",
                    prefixContext = data["prefixContext"] as? String ?: "",
                    suffixContext = data["suffixContext"] as? String ?: "",
                    noteText = data["noteText"] as? String,
                    tagsCsv = data["tagsCsv"] as? String ?: "",
                    pinned = data["pinned"] as? Boolean ?: false,
                    deleted = data["deleted"] as? Boolean ?: false,
                    clientUpdatedAtMs = (data["clientUpdatedAtMs"] as? Number)?.toLong() ?: 0L
                )
            }

            val statesSnap = userDocRef.collection("messageStates").get().await()
            val cloudStates = statesSnap.documents.mapNotNull { doc ->
                val data = doc.data ?: return@mapNotNull null
                val sourceKey = (data["sourceKey"] as? String)?.takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                doc.getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                CloudMessageStateRecord(
                    stateId = doc.id,
                    sourceKey = sourceKey,
                    canonicalUrl = data["canonicalUrl"] as? String ?: "",
                    title = data["title"] as? String ?: "",
                    customTitle = data["customTitle"] as? String,
                    dateFormatted = data["dateFormatted"] as? String ?: "",
                    read = data["read"] as? Boolean ?: false,
                    bookmarked = data["bookmarked"] as? Boolean ?: false,
                    readingParagraphIndex = (data["readingParagraphIndex"] as? Number)?.toInt() ?: 0,
                    readingCharOffset = (data["readingCharOffset"] as? Number)?.toInt() ?: 0,
                    readingProgressFraction = ((data["readingProgressFraction"] as? Number)?.toFloat() ?: 0f)
                        .coerceIn(0f, 1f),
                    clientUpdatedAtMs = (data["clientUpdatedAtMs"] as? Number)?.toLong() ?: 0L
                )
            }

            val cloudAiArchive = runCatching {
                val aiSnap = userDocRef.collection("aiArchive").get().await()
                aiSnap.documents.mapNotNull { doc ->
                    val data = doc.data ?: return@mapNotNull null
                    val question = (data["question"] as? String)?.takeIf { it.isNotBlank() }
                        ?: return@mapNotNull null
                    doc.getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    CloudAiArchiveRecord(
                        qaId = doc.id,
                        question = question,
                        answerText = data["answerText"] as? String ?: "",
                        modelLabel = data["modelLabel"] as? String ?: "",
                        sourcesJson = data["sourcesJson"] as? String ?: "[]",
                        deleted = data["deleted"] as? Boolean ?: false,
                        itemCreatedAtMs = (data["itemCreatedAtMs"] as? Number)?.toLong() ?: 0L,
                        clientUpdatedAtMs = (data["clientUpdatedAtMs"] as? Number)?.toLong() ?: 0L
                    )
                }
            }.getOrDefault(emptyList())

            val cloudPrefs = runCatching {
                val prefSnap = userDocRef.collection("preferences").document("app").get().await()
                if (!prefSnap.exists()) null
                else {
                    val data = prefSnap.data ?: return@runCatching null
                    CloudPreferencesRecord(
                        themeMode = allowedThemeMode(data["themeMode"] as? String),
                        fontSizeSp = ((data["fontSizeSp"] as? Number)?.toFloat() ?: 17f).coerceIn(13f, 28f),
                        uiFontScale = ((data["uiFontScale"] as? Number)?.toFloat() ?: 1.0f).coerceIn(0.85f, 1.35f),
                        lineHeightMultiplier = ((data["lineHeightMultiplier"] as? Number)?.toFloat() ?: 1.75f).coerceIn(1.35f, 2.3f),
                        horizontalMarginDp = ((data["horizontalMarginDp"] as? Number)?.toInt() ?: 20).coerceIn(12, 40),
                        reduceTransparency = data["reduceTransparency"] as? Boolean ?: false,
                        reduceMotion = data["reduceMotion"] as? Boolean ?: false,
                        ttsSpeedRate = ((data["ttsSpeedRate"] as? Number)?.toFloat() ?: 1.0f).coerceIn(0.75f, 2.0f),
                        ttsTonePreset = data["ttsTonePreset"] as? String ?: "MALE_DEEP",
                        aiModelId = data["aiModelId"] as? String,
                        aiThinkingLevel = data["aiThinkingLevel"] as? String,
                        clientUpdatedAtMs = (data["clientUpdatedAtMs"] as? Number)?.toLong() ?: 0L
                    )
                }
            }.getOrNull()

            Result.success(
                CloudBackupPayload(
                    annotations = cloudAnnotations,
                    messageStates = cloudStates,
                    aiArchive = cloudAiArchive,
                    preferences = cloudPrefs
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, annPath)
            Result.failure(e)
        }
    }

    private fun sanitizeDocId(raw: String): String =
        raw.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(128).ifBlank { "id" }

    private fun allowedSection(raw: String?): String =
        if (raw in setOf("PRE_TITLE", "TITLE", "LEAD", "BODY", "MESSAGE")) raw!! else "BODY"

    private fun allowedKind(raw: String?): String =
        if (raw in setOf("HIGHLIGHT", "UNDERLINE", "NOTE")) raw!! else "HIGHLIGHT"

    private fun allowedColor(raw: String?): String =
        if (raw in setOf("NONE", "YELLOW", "MINT", "BLUE", "PINK", "PURPLE")) raw!! else "NONE"

    private fun allowedThemeMode(raw: String?): String =
        if (raw in setOf("SYSTEM", "LIGHT", "DARK", "PAPER")) raw!! else "LIGHT"
}
