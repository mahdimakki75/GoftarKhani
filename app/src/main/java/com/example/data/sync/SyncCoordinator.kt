package com.example.data.sync

import com.example.core.SafeUrlValidator
import com.example.data.db.SyncStatusEntity
import com.example.data.network.ArchiveParseResult
import com.example.data.network.DetailParseResult
import com.example.data.network.NetworkFetchResult
import com.example.data.network.ParsedArchiveItem
import com.example.data.network.RahbarHtmlParser
import com.example.data.network.RahbarNetworkClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex

enum class SyncPhase {
    IDLE,
    CHECKING_LIST,
    DOWNLOADING_DETAILS,
    UP_TO_DATE,
    OFFLINE,
    ERROR,
    RATE_LIMITED,
    ACCESS_DENIED,
    INVALID_STRUCTURE
}

data class SyncUiState(
    val phase: SyncPhase = SyncPhase.IDLE,
    val isRunning: Boolean = false,
    val lastErrorFa: String? = null,
    val lastErrorDetail: String? = null,
    val lastSuccessfulListCheckAt: Long? = null,
    val pendingInRun: Int = 0,
    val completedInRun: Int = 0,
    val totalInRun: Int = 0
)

/**
 * Shared coordinator guaranteeing:
 * - Single active sync via Mutex (merges concurrent triggers cleanly).
 * - Full pagination traversal with visited-URL loop protection.
 * - Does NOT stop at the first known message.
 * - 304 on the archive list NEVER prevents draining unfinished detail downloads.
 * - Max 2 concurrent detail fetches with short pacing delay between request starts.
 * - Stops gracefully on 403/429 honoring Retry-After.
 * - Never wipes local data or falsely shows "up to date" on errors or invalid HTML.
 */
class SyncCoordinator(
    private val repository: ArchiveRepository,
    private val networkClient: RahbarNetworkClient,
    private val isNetworkAvailable: () -> Boolean,
    private val scheduleBackgroundContinuation: () -> Unit,
    private val maxConcurrentDetails: Int = 2,
    private val startDelayMs: Long = 220L,
    private val maxPagesPerRun: Int = 50
) {
    private val syncMutex = Mutex()
    private val coordinatorScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(SyncUiState())
    val state: StateFlow<SyncUiState> = _state.asStateFlow()

    companion object {
        const val AUTO_SYNC_INTERVAL_MS = 30L * 60L * 1000L

        internal fun shouldRunAutoSync(
            hasRunInitialAutoSync: Boolean,
            lastAutoCheckAtMs: Long,
            nowMs: Long,
            intervalMs: Long = AUTO_SYNC_INTERVAL_MS
        ): Boolean = !hasRunInitialAutoSync || (nowMs - lastAutoCheckAtMs >= intervalMs)
    }

    @Volatile
    private var hasRunInitialAutoSync: Boolean = false

    @Volatile
    private var lastAutoTriggerAtMs: Long = 0L

    fun triggerSyncAsync(
        forceRecheckTexts: Boolean = false,
        retryFailed: Boolean = false,
        userInitiated: Boolean = false
    ) {
        val now = System.currentTimeMillis()
        // Automatic checks only run once on app launch, or if 30+ minutes have passed since the last check.
        // Manual "Update" button always bypasses this throttle.
        if (!userInitiated && !forceRecheckTexts && !retryFailed) {
            if (!shouldRunAutoSync(hasRunInitialAutoSync, lastAutoTriggerAtMs, now)) {
                return
            }
            hasRunInitialAutoSync = true
        }
        lastAutoTriggerAtMs = now
        coordinatorScope.launch {
            runSync(
                forceRecheckTexts = forceRecheckTexts,
                retryFailed = retryFailed
            )
        }
    }

    fun prioritizeAndTriggerMessage(messageId: Long) {
        coordinatorScope.launch {
            repository.prioritizeMessage(messageId)
            runSync(forceRecheckTexts = false, retryFailed = false)
        }
    }

    /**
     * Executes a full coordinated sync pass. Safe to call from UI triggers or WorkManager.
     * Returns true if work finished cleanly (or no retry needed), false if transient retry should be scheduled.
     */
    suspend fun runSync(
        forceRecheckTexts: Boolean = false,
        retryFailed: Boolean = false
    ): Boolean {
        if (!syncMutex.tryLock()) {
            return true // Another sync is already running; merge into the active run.
        }
        try {
            val existingStatus = repository.getSyncStatus() ?: SyncStatusEntity()

            if (!isNetworkAvailable()) {
                _state.value = SyncUiState(
                    phase = SyncPhase.OFFLINE,
                    isRunning = false,
                    lastSuccessfulListCheckAt = existingStatus.lastSuccessfulListCheckAt,
                    lastErrorFa = null
                )
                scheduleBackgroundContinuation()
                return false
            }

            if (retryFailed || forceRecheckTexts) {
                repository.resetFailedAndBlocked()
            }
            repository.recoverInProgressQueue()

            val now = System.currentTimeMillis()
            repository.upsertSyncStatus(
                existingStatus.copy(
                    lastAttemptAt = now,
                    lastState = SyncPhase.CHECKING_LIST.name
                )
            )
            _state.value = SyncUiState(
                phase = SyncPhase.CHECKING_LIST,
                isRunning = true,
                lastSuccessfulListCheckAt = existingStatus.lastSuccessfulListCheckAt
            )

            // 1. Fetch & traverse archive listing pages (do NOT stop at first known item!)
            val listResult = fetchAllArchivePages(
                existingStatus = existingStatus,
                forceRecheckTexts = forceRecheckTexts
            )

            var statusAfterList = existingStatus
            var listHadHardFailure = false
            var shouldRetryLater = false

            when (listResult) {
                is ListSyncOutcome.Updated -> {
                    val upsertSummary = repository.upsertArchiveItems(
                        items = listResult.items,
                        forceQueueAllForRecheck = forceRecheckTexts
                    )
                    val doneAt = System.currentTimeMillis()
                    statusAfterList = existingStatus.copy(
                        lastSuccessfulListCheckAt = doneAt,
                        lastAttemptAt = doneAt,
                        listEtag = listResult.etag,
                        listLastModified = listResult.lastModified,
                        lastState = "LIST_OK",
                        lastErrorMessage = null,
                        lastErrorDetail = null,
                        totalInLastList = listResult.items.size
                    )
                    repository.upsertSyncStatus(statusAfterList)
                    repository.logEvent(
                        eventType = "LIST_SYNC",
                        message = "فهرست بررسی شد: ${listResult.items.size} پیام (${upsertSummary.newMessages} جدید، ${upsertSummary.queuedCount} در صف دریافت)."
                    )
                }

                is ListSyncOutcome.NotModified -> {
                    val doneAt = System.currentTimeMillis()
                    statusAfterList = existingStatus.copy(
                        lastSuccessfulListCheckAt = doneAt,
                        lastAttemptAt = doneAt,
                        listEtag = listResult.etag ?: existingStatus.listEtag,
                        listLastModified = listResult.lastModified ?: existingStatus.listLastModified,
                        lastState = "LIST_304",
                        lastErrorMessage = null,
                        lastErrorDetail = null
                    )
                    repository.upsertSyncStatus(statusAfterList)
                    if (forceRecheckTexts) {
                        // Force-recheck queues all existing messages even when list returns 304
                        val allMessages = repository.getAllMessages()
                        for (msg in allMessages) {
                            repository.prioritizeMessage(msg.id)
                        }
                    }
                    repository.logEvent(
                        eventType = "LIST_304",
                        message = "فهرست تغییری نداشت (۳۰۴)؛ بررسی صف دانلودهای ناتمام ادامه می‌یابد."
                    )
                }

                is ListSyncOutcome.Failed -> {
                    listHadHardFailure = true
                    shouldRetryLater = listResult.isTransient
                    statusAfterList = existingStatus.copy(
                        lastAttemptAt = System.currentTimeMillis(),
                        lastState = listResult.phase.name,
                        lastErrorMessage = listResult.userMessageFa,
                        lastErrorDetail = listResult.technicalDetail
                    )
                    repository.upsertSyncStatus(statusAfterList)
                    repository.logEvent(
                        eventType = "LIST_ERROR",
                        message = listResult.userMessageFa,
                        details = listResult.technicalDetail
                    )
                    if (listResult.phase == SyncPhase.ACCESS_DENIED) {
                        repository.pauseQueueBlocked(listResult.userMessageFa)
                        _state.value = SyncUiState(
                            phase = SyncPhase.ACCESS_DENIED,
                            isRunning = false,
                            lastErrorFa = listResult.userMessageFa,
                            lastErrorDetail = listResult.technicalDetail,
                            lastSuccessfulListCheckAt = existingStatus.lastSuccessfulListCheckAt
                        )
                        return true
                    }
                    if (listResult.phase == SyncPhase.RATE_LIMITED) {
                        _state.value = SyncUiState(
                            phase = SyncPhase.RATE_LIMITED,
                            isRunning = false,
                            lastErrorFa = listResult.userMessageFa,
                            lastErrorDetail = listResult.technicalDetail,
                            lastSuccessfulListCheckAt = existingStatus.lastSuccessfulListCheckAt
                        )
                        scheduleBackgroundContinuation()
                        return false
                    }
                    // On list error, still emit exact error and DO NOT claim "up to date"!
                    _state.value = SyncUiState(
                        phase = listResult.phase,
                        isRunning = false,
                        lastErrorFa = listResult.userMessageFa,
                        lastErrorDetail = listResult.technicalDetail,
                        lastSuccessfulListCheckAt = existingStatus.lastSuccessfulListCheckAt
                    )
                    if (shouldRetryLater) {
                        scheduleBackgroundContinuation()
                    }
                    return !shouldRetryLater
                }
            }

            // 2. Drain pending detail queue (runs even when archive list returned 304!)
            val queueOutcome = drainDetailQueue(statusAfterList.lastSuccessfulListCheckAt)
            if (queueOutcome.shouldRetryLater) {
                scheduleBackgroundContinuation()
            }

            val finalPending = repository.getPendingQueueCount()
            val finalFailed = repository.getFailedQueueCount()

            val finalPhase = when {
                queueOutcome.stoppedForAccessDenied -> SyncPhase.ACCESS_DENIED
                queueOutcome.stoppedForRateLimit -> SyncPhase.RATE_LIMITED
                listHadHardFailure -> SyncPhase.ERROR
                finalFailed > 0 -> SyncPhase.ERROR
                finalPending == 0 && finalFailed == 0 -> SyncPhase.UP_TO_DATE
                else -> SyncPhase.IDLE
            }

            repository.upsertSyncStatus(
                statusAfterList.copy(
                    lastState = finalPhase.name,
                    lastErrorMessage = queueOutcome.lastErrorFa,
                    lastErrorDetail = queueOutcome.lastErrorDetail
                )
            )
            _state.value = SyncUiState(
                phase = finalPhase,
                isRunning = false,
                lastErrorFa = queueOutcome.lastErrorFa,
                lastErrorDetail = queueOutcome.lastErrorDetail,
                lastSuccessfulListCheckAt = statusAfterList.lastSuccessfulListCheckAt,
                pendingInRun = finalPending,
                completedInRun = queueOutcome.completed,
                totalInRun = queueOutcome.completed + finalPending + finalFailed
            )

            return !queueOutcome.shouldRetryLater
        } finally {
            syncMutex.unlock()
        }
    }

    private sealed class ListSyncOutcome {
        data class Updated(
            val items: List<ParsedArchiveItem>,
            val etag: String?,
            val lastModified: String?
        ) : ListSyncOutcome()

        data class NotModified(
            val etag: String?,
            val lastModified: String?
        ) : ListSyncOutcome()

        data class Failed(
            val phase: SyncPhase,
            val userMessageFa: String,
            val technicalDetail: String?,
            val isTransient: Boolean
        ) : ListSyncOutcome()
    }

    private suspend fun fetchAllArchivePages(
        existingStatus: SyncStatusEntity,
        forceRecheckTexts: Boolean
    ): ListSyncOutcome {
        val visitedUrls = mutableSetOf<String>()
        val pagesQueue = ArrayDeque<String>()
        pagesQueue.add(SafeUrlValidator.ARCHIVE_ENTRY_URL)

        val seenSourceKeys = mutableSetOf<String>()
        val allItems = mutableListOf<ParsedArchiveItem>()
        var firstPageEtag: String? = null
        var firstPageLastMod: String? = null
        var orderCursor = 0
        var pageCount = 0

        while (pagesQueue.isNotEmpty() && pageCount < maxPagesPerRun) {
            val pageUrl = pagesQueue.removeFirst()
            if (!visitedUrls.add(pageUrl)) continue
            pageCount++

            val hasLocalMessages = pageCount == 1 && repository.getAllMessages().isNotEmpty()
            val useConditionalHeaders = pageCount == 1 && !forceRecheckTexts && hasLocalMessages
            val fetch = networkClient.fetchPage(
                url = pageUrl,
                etag = if (useConditionalHeaders) existingStatus.listEtag else null,
                lastModified = if (useConditionalHeaders) existingStatus.listLastModified else null
            )

            when (fetch) {
                is NetworkFetchResult.NotModified -> {
                    if (pageCount == 1) {
                        return ListSyncOutcome.NotModified(fetch.etag, fetch.lastModified)
                    }
                }

                is NetworkFetchResult.RateLimited -> {
                    return ListSyncOutcome.Failed(
                        phase = SyncPhase.RATE_LIMITED,
                        userMessageFa = fetch.userMessageFa,
                        technicalDetail = "HTTP ${fetch.statusCode}, Retry-After=${fetch.retryAfterSeconds}",
                        isTransient = true
                    )
                }

                is NetworkFetchResult.AccessDenied -> {
                    return ListSyncOutcome.Failed(
                        phase = SyncPhase.ACCESS_DENIED,
                        userMessageFa = fetch.userMessageFa,
                        technicalDetail = "HTTP ${fetch.statusCode}",
                        isTransient = false
                    )
                }

                is NetworkFetchResult.SecurityBlocked -> {
                    return ListSyncOutcome.Failed(
                        phase = SyncPhase.ERROR,
                        userMessageFa = fetch.userMessageFa,
                        technicalDetail = fetch.technicalDetail,
                        isTransient = false
                    )
                }

                is NetworkFetchResult.Error -> {
                    return ListSyncOutcome.Failed(
                        phase = SyncPhase.ERROR,
                        userMessageFa = fetch.userMessageFa,
                        technicalDetail = fetch.technicalDetail,
                        isTransient = fetch.isTransient
                    )
                }

                is NetworkFetchResult.Success -> {
                    if (pageCount == 1) {
                        firstPageEtag = fetch.etag
                        firstPageLastMod = fetch.lastModified
                    }
                    when (val parsed = RahbarHtmlParser.parseArchivePage(fetch.body, fetch.finalUrl, orderCursor)) {
                        is ArchiveParseResult.InvalidStructure -> {
                            return ListSyncOutcome.Failed(
                                phase = SyncPhase.INVALID_STRUCTURE,
                                userMessageFa = parsed.userMessageFa,
                                technicalDetail = parsed.technicalDetail,
                                isTransient = false
                            )
                        }

                        is ArchiveParseResult.Success -> {
                            if (parsed.skippedInvalidItems > 0) {
                                repository.logEvent(
                                    eventType = "SKIPPED_INVALID_LINK",
                                    message = "${parsed.skippedInvalidItems} ردیف فاقد پیوند معتبر در صفحهٔ فهرست رد شد.",
                                    details = fetch.finalUrl
                                )
                            }
                            for (item in parsed.items) {
                                if (seenSourceKeys.add(item.sourceKey)) {
                                    allItems.add(item.copy(listOrderIndex = orderCursor++))
                                }
                            }
                            for (nextUrl in parsed.nextPageUrls) {
                                if (nextUrl !in visitedUrls && !pagesQueue.contains(nextUrl)) {
                                    pagesQueue.addLast(nextUrl)
                                }
                            }
                        }
                    }
                }
            }
            if (pagesQueue.isNotEmpty() && startDelayMs > 0) {
                delay(startDelayMs)
            }
        }

        return if (allItems.isEmpty()) {
            ListSyncOutcome.Failed(
                phase = SyncPhase.INVALID_STRUCTURE,
                userMessageFa = "فهرست پیام‌ها خالی بود؛ داده‌های ذخیره‌شده حفظ شدند.",
                technicalDetail = "Empty combined archive result",
                isTransient = false
            )
        } else {
            ListSyncOutcome.Updated(allItems, firstPageEtag, firstPageLastMod)
        }
    }

    private data class QueueDrainOutcome(
        val completed: Int = 0,
        val shouldRetryLater: Boolean = false,
        val stoppedForRateLimit: Boolean = false,
        val stoppedForAccessDenied: Boolean = false,
        val lastErrorFa: String? = null,
        val lastErrorDetail: String? = null
    )

    private suspend fun drainDetailQueue(lastListCheckAt: Long?): QueueDrainOutcome = coroutineScope {
        var completed = 0
        var shouldRetryLater = false
        var lastErrorFa: String? = null
        var lastErrorDetail: String? = null

        val batchSize = maxConcurrentDetails.coerceIn(1, 2)

        while (true) {
            if (!isNetworkAvailable()) {
                return@coroutineScope QueueDrainOutcome(
                    completed = completed,
                    shouldRetryLater = true,
                    lastErrorFa = "ارتباط اینترنت قطع شد؛ دریافت باقی پیام‌ها پس از اتصال ادامه می‌یابد."
                )
            }

            val batch = repository.getNextQueueBatch(limit = batchSize)
            if (batch.isEmpty()) break

            val remainingPending = repository.getPendingQueueCount()
            _state.value = SyncUiState(
                phase = SyncPhase.DOWNLOADING_DETAILS,
                isRunning = true,
                lastSuccessfulListCheckAt = lastListCheckAt,
                pendingInRun = remainingPending,
                completedInRun = completed,
                totalInRun = completed + remainingPending
            )

            // Mark entries in-progress before launching concurrent calls
            batch.forEach { repository.markQueueInProgress(it) }

            var hitAccessDenied = false
            var hitRateLimit = false

            val jobs = batch.mapIndexed { idx, entry ->
                async {
                    if (idx > 0 && startDelayMs > 0) {
                        delay(startDelayMs * idx)
                    }
                    try {
                        processSingleDetail(entry.messageId)
                    } catch (ce: kotlinx.coroutines.CancellationException) {
                        throw ce
                    } catch (e: Exception) {
                        val errMsg = "خطای غیرمنتظره هنگام ذخیرهٔ متن پیام."
                        repository.markDetailFailure(entry.messageId, errMsg, isTransient = true)
                        repository.logEvent("DETAIL_EXCEPTION", errMsg, e.message)
                        SingleDetailOutcome.Failed(errMsg, e.message, isTransient = true)
                    }
                }
            }

            val results = jobs.awaitAll()
            for (res in results) {
                when (res) {
                    SingleDetailOutcome.Saved -> completed++
                    is SingleDetailOutcome.Failed -> {
                        lastErrorFa = res.errorFa
                        lastErrorDetail = res.detail
                        if (res.isTransient) shouldRetryLater = true
                    }
                    is SingleDetailOutcome.AccessDenied -> {
                        hitAccessDenied = true
                        lastErrorFa = res.errorFa
                        lastErrorDetail = res.detail
                    }
                    is SingleDetailOutcome.RateLimited -> {
                        hitRateLimit = true
                        shouldRetryLater = true
                        lastErrorFa = res.errorFa
                        lastErrorDetail = res.detail
                    }
                }
            }

            if (hitAccessDenied) {
                repository.pauseQueueBlocked(lastErrorFa ?: "دسترسی مسدود شد.")
                return@coroutineScope QueueDrainOutcome(
                    completed = completed,
                    shouldRetryLater = false,
                    stoppedForAccessDenied = true,
                    lastErrorFa = lastErrorFa,
                    lastErrorDetail = lastErrorDetail
                )
            }

            if (hitRateLimit) {
                return@coroutineScope QueueDrainOutcome(
                    completed = completed,
                    shouldRetryLater = true,
                    stoppedForRateLimit = true,
                    lastErrorFa = lastErrorFa,
                    lastErrorDetail = lastErrorDetail
                )
            }

            if (startDelayMs > 0) {
                delay(startDelayMs)
            }
        }

        QueueDrainOutcome(
            completed = completed,
            shouldRetryLater = shouldRetryLater,
            lastErrorFa = lastErrorFa,
            lastErrorDetail = lastErrorDetail
        )
    }

    private sealed class SingleDetailOutcome {
        data object Saved : SingleDetailOutcome()
        data class Failed(val errorFa: String, val detail: String?, val isTransient: Boolean) : SingleDetailOutcome()
        data class AccessDenied(val errorFa: String, val detail: String?) : SingleDetailOutcome()
        data class RateLimited(val errorFa: String, val detail: String?) : SingleDetailOutcome()
    }

    private suspend fun processSingleDetail(messageId: Long): SingleDetailOutcome {
        val message = repository.getMessageById(messageId)
            ?: return SingleDetailOutcome.Failed("پیام در پایگاه محلی یافت نشد.", "id=$messageId", false)

        val result = networkClient.fetchPage(
            url = message.canonicalUrl,
            etag = if (message.currentRevisionId != null) message.etag else null,
            lastModified = if (message.currentRevisionId != null) message.lastModified else null
        )

        return when (result) {
            is NetworkFetchResult.NotModified -> {
                repository.markDetailNotModified(messageId, result.etag, result.lastModified)
                SingleDetailOutcome.Saved
            }

            is NetworkFetchResult.AccessDenied -> {
                repository.markDetailFailure(messageId, result.userMessageFa, isTransient = false)
                repository.logEvent("DETAIL_403", result.userMessageFa, message.canonicalUrl)
                SingleDetailOutcome.AccessDenied(result.userMessageFa, "HTTP ${result.statusCode}")
            }

            is NetworkFetchResult.RateLimited -> {
                val delayMs = (result.retryAfterSeconds ?: 60L) * 1000L
                repository.markDetailFailure(
                    messageId = messageId,
                    errorFa = result.userMessageFa,
                    isTransient = true,
                    overrideDelayMs = delayMs
                )
                repository.logEvent("DETAIL_429", result.userMessageFa, "retryAfter=${result.retryAfterSeconds}s | ${message.canonicalUrl}")
                SingleDetailOutcome.RateLimited(result.userMessageFa, "HTTP ${result.statusCode}")
            }

            is NetworkFetchResult.SecurityBlocked -> {
                repository.markDetailFailure(messageId, result.userMessageFa, isTransient = false)
                repository.logEvent("SECURITY_BLOCKED", result.userMessageFa, result.technicalDetail)
                SingleDetailOutcome.Failed(result.userMessageFa, result.technicalDetail, false)
            }

            is NetworkFetchResult.Error -> {
                repository.markDetailFailure(messageId, result.userMessageFa, isTransient = result.isTransient)
                SingleDetailOutcome.Failed(result.userMessageFa, result.technicalDetail, result.isTransient)
            }

            is NetworkFetchResult.Success -> {
                when (val parsed = RahbarHtmlParser.parseDetailPage(result.body, result.finalUrl, fallbackTitle = message.title)) {
                    is DetailParseResult.Success -> {
                        repository.saveFetchedDetail(
                            messageId = messageId,
                            detail = parsed.detail,
                            etag = result.etag,
                            lastModified = result.lastModified
                        )
                        SingleDetailOutcome.Saved
                    }

                    is DetailParseResult.IncompleteBody -> {
                        repository.markDetailFailure(
                            messageId = messageId,
                            errorFa = parsed.userMessageFa,
                            isTransient = false,
                            isNeedsReview = true
                        )
                        repository.logEvent("DETAIL_INCOMPLETE", parsed.userMessageFa, message.canonicalUrl)
                        SingleDetailOutcome.Failed(parsed.userMessageFa, message.canonicalUrl, false)
                    }

                    is DetailParseResult.InvalidStructure -> {
                        repository.markDetailFailure(
                            messageId = messageId,
                            errorFa = parsed.userMessageFa,
                            isTransient = false,
                            isNeedsReview = true
                        )
                        repository.logEvent("DETAIL_INVALID_HTML", parsed.userMessageFa, parsed.technicalDetail)
                        SingleDetailOutcome.Failed(parsed.userMessageFa, parsed.technicalDetail, false)
                    }
                }
            }
        }
    }
}
