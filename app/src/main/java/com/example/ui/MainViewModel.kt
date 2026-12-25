package com.example.ui

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.GoftarkhaniApp
import com.example.core.PersianDigits
import com.example.core.PersianSeason
import com.example.data.ai.AiAccuracyLevel
import com.example.data.ai.AiAnswerUiState
import com.example.data.ai.AiModelOption
import com.example.data.ai.MessageChatTurn
import com.example.data.ai.verifyAiPin
import com.example.data.backup.BackupImportReport
import com.example.data.cloud.CloudBackupRepository
import com.example.data.cloud.CloudBackupWorker
import com.example.data.cloud.CloudPreferencesRecord
import com.example.data.sync.ArchiveRepository
import java.util.UUID
import com.example.data.db.AnnotationEntity
import com.example.data.db.AnnotationKind
import com.example.data.db.AnnotationSection
import com.example.data.db.AnnotationWithMessage
import com.example.data.db.ArchiveCounts
import com.example.data.db.HighlightColor
import com.example.data.db.MessageEntity
import com.example.data.db.MessageRevisionEntity
import com.example.data.db.SavedAiQaEntity
import com.example.data.db.SeasonFolderRow
import com.example.data.db.SyncLogEntity
import com.example.data.db.SyncStatusEntity
import com.example.data.ai.GroundedSourceRef
import org.json.JSONArray
import org.json.JSONObject
import com.example.data.prefs.AppThemeMode
import com.example.data.prefs.ReaderSettings
import com.example.data.sync.SearchResultItem
import com.example.data.sync.SyncUiState
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class MainTab(val routeKey: String) {
    LIBRARY("library"),
    SEARCH("search"),
    NOTES("notes"),
    ASSISTANT("assistant")
}

enum class NotesContentFilter(val labelFa: String) {
    ALL("همه"),
    BOOKMARKS("نشان‌ها"),
    HIGHLIGHTS("هایلایت‌ها"),
    UNDERLINES("زیرخط‌ها"),
    NOTES("یادداشت‌ها")
}

data class CloudBackupUiState(
    val isSyncing: Boolean = false,
    val lastBackupAtMs: Long? = null,
    val lastStatusMessageFa: String? = null,
    val lastErrorFa: String? = null
)

data class SeasonFolderUi(
    val key: String,
    val year: Int?,
    val season: PersianSeason?,
    val dateNeedsReview: Boolean,
    val title: String,
    val totalCount: Int,
    val unreadCount: Int
)

enum class SeasonFilter {
    ALL,
    UNREAD,
    BOOKMARKED
}

data class ReaderJumpTarget(
    val messageId: Long,
    val offsetInBody: Int? = null,
    val highlightAnnotationId: Long? = null,
    val highlightQuery: String? = null,
    val nonce: Long = System.nanoTime()
)

sealed interface HighlightsDigestUiState {
    data object Idle : HighlightsDigestUiState
    data object Loading : HighlightsDigestUiState
    data class Ready(
        val formattedText: String,
        val usedAi: Boolean,
        val noteFa: String? = null
    ) : HighlightsDigestUiState
}

data class NoteDraftState(
    val annotationId: Long? = null,
    val messageId: Long,
    val sectionType: AnnotationSection = AnnotationSection.BODY,
    val startOffset: Int = 0,
    val endOffset: Int = 0,
    val selectedQuote: String = "",
    val sourceSectionText: String = "",
    val noteText: String = "",
    val tagsCsv: String = "",
    val color: HighlightColor = HighlightColor.YELLOW,
    val kind: AnnotationKind = AnnotationKind.NOTE,
    val isPinned: Boolean = false
)

sealed interface AnnotationUndoAction {
    val messageId: Long

    data class Created(override val messageId: Long, val annotationId: Long) : AnnotationUndoAction
    data class Deleted(override val messageId: Long, val annotationId: Long) : AnnotationUndoAction
    data class ColorChanged(
        override val messageId: Long,
        val annotationId: Long,
        val previousColor: HighlightColor,
        val previousKind: AnnotationKind
    ) : AnnotationUndoAction
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as GoftarkhaniApp).container
    val repository = container.repository
    val settingsStore = container.settingsStore
    val backupManager = container.backupManager
    val syncCoordinator = container.syncCoordinator
    val aiRepository = container.aiRepository
    val cloudBackupRepository: CloudBackupRepository = container.cloudBackupRepository

    val settings: StateFlow<ReaderSettings> = settingsStore.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, ReaderSettings())

    val syncState: StateFlow<SyncUiState> = syncCoordinator.state

    val syncStatusEntity: StateFlow<SyncStatusEntity?> = repository.observeSyncStatus()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val syncLogs: StateFlow<List<SyncLogEntity>> = repository.observeSyncLogs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val archiveCounts: StateFlow<ArchiveCounts> = repository.observeArchiveCounts()
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            ArchiveCounts(0, 0, 0, 0, 0, 0)
        )

    val lastReadMessage: StateFlow<MessageEntity?> = repository.observeLastReadMessage()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val allMessages: StateFlow<List<MessageEntity>> = repository.observeAllMessages()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /**
     * Chronological 1-based numbering across the archive: oldest/first message = 1, newest = N.
     */
    val messageNumbers: StateFlow<Map<Long, Int>> = allMessages
        .map { list ->
            val chronological = list.sortedWith(
                compareBy<MessageEntity> { if (it.dateNeedsReview || it.sortKey <= 0) 1 else 0 }
                    .thenBy { it.sortKey }
                    .thenByDescending { it.listOrderIndex }
                    .thenBy { it.id }
            )
            chronological.mapIndexed { idx, msg -> msg.id to (idx + 1) }.toMap()
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val bookmarkedMessages: StateFlow<List<MessageEntity>> = repository.observeBookmarkedMessages()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allAnnotations: StateFlow<List<AnnotationWithMessage>> = repository.observeAllAnnotations()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val savedAiQaList: StateFlow<List<SavedAiQaEntity>> = repository.observeSavedAiQa()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val seasonFolders: StateFlow<List<SeasonFolderUi>> = repository.observeSeasonFolders()
        .map { rows -> rows.map { it.toUi() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Navigation & UI state surviving configuration changes (rotation / split-screen)
    private val _selectedTab = MutableStateFlow(MainTab.LIBRARY)
    val selectedTab: StateFlow<MainTab> = _selectedTab.asStateFlow()

    private val _selectedFolder = MutableStateFlow<SeasonFolderUi?>(null)
    val selectedFolder: StateFlow<SeasonFolderUi?> = _selectedFolder.asStateFlow()

    private val _seasonFilter = MutableStateFlow(SeasonFilter.ALL)
    val seasonFilter: StateFlow<SeasonFilter> = _seasonFilter.asStateFlow()

    private val _activeMessageId = MutableStateFlow<Long?>(null)
    val activeMessageId: StateFlow<Long?> = _activeMessageId.asStateFlow()

    private val _readerJumpTarget = MutableStateFlow<ReaderJumpTarget?>(null)
    val readerJumpTarget: StateFlow<ReaderJumpTarget?> = _readerJumpTarget.asStateFlow()

    private val _showSettings = MutableStateFlow(false)
    val showSettings: StateFlow<Boolean> = _showSettings.asStateFlow()

    private val _showOnboardingReplay = MutableStateFlow(false)
    val showOnboardingReplay: StateFlow<Boolean> = _showOnboardingReplay.asStateFlow()

    // Search state surviving rotation
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _searchResults = MutableStateFlow<List<SearchResultItem>>(emptyList())
    val searchResults: StateFlow<List<SearchResultItem>> = _searchResults.asStateFlow()

    private val _isSearching = MutableStateFlow(false)
    val isSearching: StateFlow<Boolean> = _isSearching.asStateFlow()

    // Notes filter state surviving rotation
    private val _notesContentFilter = MutableStateFlow(NotesContentFilter.ALL)
    val notesContentFilter: StateFlow<NotesContentFilter> = _notesContentFilter.asStateFlow()

    private val _notesQuery = MutableStateFlow("")
    val notesQuery: StateFlow<String> = _notesQuery.asStateFlow()

    private val _notesYearFilter = MutableStateFlow<Int?>(null)
    val notesYearFilter: StateFlow<Int?> = _notesYearFilter.asStateFlow()

    private val _notesSeasonFilter = MutableStateFlow<PersianSeason?>(null)
    val notesSeasonFilter: StateFlow<PersianSeason?> = _notesSeasonFilter.asStateFlow()

    private val _notesColorFilter = MutableStateFlow<HighlightColor?>(null)
    val notesColorFilter: StateFlow<HighlightColor?> = _notesColorFilter.asStateFlow()

    private val _notesTagFilter = MutableStateFlow<String?>(null)
    val notesTagFilter: StateFlow<String?> = _notesTagFilter.asStateFlow()

    private val _notesOnlyNeedsReview = MutableStateFlow(false)
    val notesOnlyNeedsReview: StateFlow<Boolean> = _notesOnlyNeedsReview.asStateFlow()

    // Active note editor draft surviving rotation
    private val _activeNoteDraft = MutableStateFlow<NoteDraftState?>(null)
    val activeNoteDraft: StateFlow<NoteDraftState?> = _activeNoteDraft.asStateFlow()

    // Grounded Gemini AI Assistant state
    private val _aiPrompt = MutableStateFlow("")
    val aiPrompt: StateFlow<String> = _aiPrompt.asStateFlow()

    private val _aiState = MutableStateFlow<AiAnswerUiState>(AiAnswerUiState.Idle)
    val aiState: StateFlow<AiAnswerUiState> = _aiState.asStateFlow()

    private val _lastAskedQuestion = MutableStateFlow("")
    val lastAskedQuestion: StateFlow<String> = _lastAskedQuestion.asStateFlow()

    private val _savedIdForCurrentAnswer = MutableStateFlow<Long?>(null)
    val savedIdForCurrentAnswer: StateFlow<Long?> = _savedIdForCurrentAnswer.asStateFlow()

    private val _highlightsDigestState = MutableStateFlow<HighlightsDigestUiState>(HighlightsDigestUiState.Idle)
    val highlightsDigestState: StateFlow<HighlightsDigestUiState> = _highlightsDigestState.asStateFlow()

    val aiAdvancedUnlocked: StateFlow<Boolean> = settings
        .map { it.aiAdvancedUnlocked }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val selectedAiModel: StateFlow<AiModelOption> = settings
        .map {
            if (!it.aiAdvancedUnlocked) AiModelOption.FLASH_LITE
            else AiModelOption.fromId(it.aiModelId)
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, AiModelOption.FLASH_LITE)

    val selectedAiLevel: StateFlow<AiAccuracyLevel> = settings
        .map {
            if (!it.aiAdvancedUnlocked) AiAccuracyLevel.MINIMAL
            else {
                val model = AiModelOption.fromId(it.aiModelId)
                model.coerceLevel(AiAccuracyLevel.fromKey(it.aiThinkingLevel))
            }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, AiAccuracyLevel.MINIMAL)

    private var aiJob: Job? = null
    private var digestJob: Job? = null

    // Per-message AI chat sheet state (cleared automatically when sheet closes)
    private val _messageChatTurns = MutableStateFlow<List<MessageChatTurn>>(emptyList())
    val messageChatTurns: StateFlow<List<MessageChatTurn>> = _messageChatTurns.asStateFlow()

    private val _messageChatGenerating = MutableStateFlow(false)
    val messageChatGenerating: StateFlow<Boolean> = _messageChatGenerating.asStateFlow()

    private val _messageChatStreamingText = MutableStateFlow("")
    val messageChatStreamingText: StateFlow<String> = _messageChatStreamingText.asStateFlow()

    private val _messageChatError = MutableStateFlow<String?>(null)
    val messageChatError: StateFlow<String?> = _messageChatError.asStateFlow()

    private var messageChatJob: Job? = null

    // Cloud Backup state (strictly gated behind Google Sign-In)
    private val _cloudBackupState = MutableStateFlow(CloudBackupUiState())
    val cloudBackupState: StateFlow<CloudBackupUiState> = _cloudBackupState.asStateFlow()

    private val cloudMutex = container.cloudBackupMutex
    private var debouncedAutoBackupJob: Job? = null

    // One-shot snackbar events
    private val _toastMessage = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val toastMessage: SharedFlow<String> = _toastMessage.asSharedFlow()

    private val _lastDeletedAnnotationId = MutableStateFlow<Long?>(null)
    val lastDeletedAnnotationId: StateFlow<Long?> = _lastDeletedAnnotationId.asStateFlow()

    private val _annotationUndoStack = MutableStateFlow<List<AnnotationUndoAction>>(emptyList())
    val annotationUndoStack: StateFlow<List<AnnotationUndoAction>> = _annotationUndoStack.asStateFlow()

    private fun pushUndoAction(action: AnnotationUndoAction) {
        val next = (_annotationUndoStack.value + action).takeLast(30)
        _annotationUndoStack.value = next
    }

    private val _backupReport = MutableStateFlow<BackupImportReport?>(null)
    val backupReport: StateFlow<BackupImportReport?> = _backupReport.asStateFlow()

    // Start non-blocking check right on cold start (even before pressing enter button!)
    init {
        syncCoordinator.triggerSyncAsync(userInitiated = false)
    }

    fun onAppForeground() {
        syncCoordinator.triggerSyncAsync(userInitiated = false)
        val uid = Firebase.auth.currentUser?.uid
        if (uid != null && settings.value.autoCloudBackupEnabled) {
            viewModelScope.launch(Dispatchers.IO) {
                if (settingsStore.hasPendingCloudBackup()) {
                    if (container.connectivityObserver.isCurrentlyConnected()) {
                        container.performCloudBackupPush(uid)
                    } else {
                        CloudBackupWorker.schedule(getApplication())
                    }
                }
            }
        }
    }

    fun triggerManualSync() {
        syncCoordinator.triggerSyncAsync(userInitiated = true)
    }

    fun retryFailedDownloads() {
        syncCoordinator.triggerSyncAsync(retryFailed = true, userInitiated = true)
    }

    fun recheckAllTexts() {
        syncCoordinator.triggerSyncAsync(forceRecheckTexts = true, userInitiated = true)
    }

    fun enterApp() {
        viewModelScope.launch {
            settingsStore.setHasEnteredApp(true)
        }
    }

    fun completeOnboarding(dontShowAgain: Boolean) {
        _showOnboardingReplay.value = false
        if (dontShowAgain) {
            viewModelScope.launch {
                settingsStore.setHasCompletedOnboarding(true)
            }
        }
    }

    fun skipOnboarding() {
        _showOnboardingReplay.value = false
        viewModelScope.launch {
            settingsStore.setHasCompletedOnboarding(true)
        }
    }

    fun openOnboardingReplay() {
        _showSettings.value = false
        _showOnboardingReplay.value = true
    }

    fun selectTab(tab: MainTab) {
        _selectedTab.value = tab
        _showSettings.value = false
    }

    fun openFolder(folder: SeasonFolderUi) {
        _selectedFolder.value = folder
        _seasonFilter.value = SeasonFilter.ALL
        _showSettings.value = false
    }

    fun closeFolder() {
        _selectedFolder.value = null
    }

    fun setSeasonFilter(filter: SeasonFilter) {
        _seasonFilter.value = filter
    }

    fun observeMessagesInFolder(folder: SeasonFolderUi): Flow<List<MessageEntity>> =
        repository.observeMessagesInFolder(folder.year, folder.season?.code, folder.dateNeedsReview)

    fun openMessage(
        messageId: Long,
        offsetInBody: Int? = null,
        highlightAnnotationId: Long? = null,
        highlightQuery: String? = null
    ) {
        _activeMessageId.value = messageId
        _showSettings.value = false
        _readerJumpTarget.value = if (offsetInBody != null || highlightAnnotationId != null || !highlightQuery.isNullOrBlank()) {
            ReaderJumpTarget(
                messageId = messageId,
                offsetInBody = offsetInBody,
                highlightAnnotationId = highlightAnnotationId,
                highlightQuery = highlightQuery?.trim()?.takeIf { it.length >= 2 }
            )
        } else {
            null
        }
        viewModelScope.launch {
            val msg = repository.getMessageById(messageId)
            if (msg != null && msg.contentStatus != com.example.data.db.ContentStatus.SAVED.name) {
                syncCoordinator.prioritizeAndTriggerMessage(messageId)
            }
        }
    }

    fun consumeJumpTarget() {
        _readerJumpTarget.value = null
    }

    fun closeReader() {
        _activeMessageId.value = null
        _readerJumpTarget.value = null
    }

    fun openSettings() {
        _showSettings.value = true
    }

    fun closeSettings() {
        _showSettings.value = false
    }

    fun observeMessage(messageId: Long): Flow<MessageEntity?> = repository.observeMessage(messageId)

    fun observeCurrentRevision(messageId: Long): Flow<MessageRevisionEntity?> =
        repository.observeCurrentRevision(messageId)

    fun observeAnnotationsForMessage(messageId: Long): Flow<List<AnnotationEntity>> =
        repository.observeAnnotationsForMessage(messageId)

    fun toggleBookmark(message: MessageEntity) {
        viewModelScope.launch {
            repository.setBookmarked(message.id, !message.isBookmarked)
            _toastMessage.emit(
                if (!message.isBookmarked) "به نشان‌ها افزوده شد" else "از نشان‌ها برداشته شد"
            )
        }
    }

    fun toggleRead(message: MessageEntity) {
        viewModelScope.launch {
            repository.setRead(message.id, !message.isRead)
        }
    }

    fun updateMessageCustomTitle(messageId: Long, newTitle: String?) {
        viewModelScope.launch {
            repository.setCustomTitle(messageId, newTitle)
            Firebase.auth.currentUser?.uid?.let { uid ->
                scheduleAutoCloudBackup(uid)
            }
            _toastMessage.emit(
                if (newTitle.isNullOrBlank()) "عنوان اصلی بازیابی شد" else "عنوان پیام ویرایش شد"
            )
        }
    }

    fun saveReadingPosition(
        messageId: Long,
        paragraphIndex: Int,
        charOffset: Int,
        progressFraction: Float
    ) {
        viewModelScope.launch {
            repository.updateReadingPosition(messageId, paragraphIndex, charOffset, progressFraction)
        }
    }

    fun prioritizeMessageDownload(messageId: Long) {
        syncCoordinator.prioritizeAndTriggerMessage(messageId)
    }

    suspend fun getNeighborMessages(message: MessageEntity): Pair<MessageEntity?, MessageEntity?> =
        repository.getNeighbors(message)

    // --- Annotations & Note Editor ---

    fun createQuickHighlight(
        messageId: Long,
        sectionType: AnnotationSection,
        kind: AnnotationKind,
        color: HighlightColor,
        startOffset: Int,
        endOffset: Int,
        selectedQuote: String,
        sourceSectionText: String
    ) {
        if (selectedQuote.isBlank()) return
        viewModelScope.launch {
            val newId = repository.createAnnotation(
                messageId = messageId,
                sectionType = sectionType,
                kind = kind,
                color = color,
                startOffset = startOffset,
                endOffset = endOffset,
                selectedQuote = selectedQuote,
                sourceSectionText = sourceSectionText
            )
            pushUndoAction(AnnotationUndoAction.Created(messageId = messageId, annotationId = newId))
            _toastMessage.emit(
                if (kind == AnnotationKind.UNDERLINE) "زیرخط ثبت شد" else "هایلایت ذخیره شد"
            )
        }
    }

    fun openNewNoteEditor(
        messageId: Long,
        sectionType: AnnotationSection,
        startOffset: Int,
        endOffset: Int,
        selectedQuote: String,
        sourceSectionText: String
    ) {
        _activeNoteDraft.value = NoteDraftState(
            annotationId = null,
            messageId = messageId,
            sectionType = sectionType,
            startOffset = startOffset,
            endOffset = endOffset,
            selectedQuote = selectedQuote,
            sourceSectionText = sourceSectionText,
            noteText = "",
            tagsCsv = "",
            color = if (sectionType == AnnotationSection.MESSAGE) HighlightColor.NONE else HighlightColor.YELLOW,
            kind = if (sectionType == AnnotationSection.MESSAGE) AnnotationKind.NOTE else AnnotationKind.HIGHLIGHT,
            isPinned = false
        )
    }

    fun openExistingNoteEditor(annotation: AnnotationEntity) {
        _activeNoteDraft.value = NoteDraftState(
            annotationId = annotation.id,
            messageId = annotation.messageId,
            sectionType = runCatching { AnnotationSection.valueOf(annotation.sectionType) }.getOrDefault(AnnotationSection.BODY),
            startOffset = annotation.startOffset,
            endOffset = annotation.endOffset,
            selectedQuote = annotation.selectedQuote,
            sourceSectionText = "",
            noteText = annotation.noteText.orEmpty(),
            tagsCsv = annotation.tagsCsv,
            color = HighlightColor.fromKey(annotation.colorKey),
            kind = runCatching { AnnotationKind.valueOf(annotation.kind) }.getOrDefault(AnnotationKind.NOTE),
            isPinned = annotation.isPinned
        )
    }

    fun updateNoteDraft(transform: (NoteDraftState) -> NoteDraftState) {
        val current = _activeNoteDraft.value ?: return
        val updated = transform(current)
        _activeNoteDraft.value = updated
        // Auto-save edits to existing annotations safely
        if (updated.annotationId != null) {
            viewModelScope.launch {
                repository.updateAnnotationContent(
                    annotationId = updated.annotationId,
                    noteText = updated.noteText,
                    tagsCsv = updated.tagsCsv,
                    color = updated.color,
                    kind = updated.kind,
                    isPinned = updated.isPinned
                )
            }
        }
    }

    fun saveAndCloseNoteDraft() {
        val draft = _activeNoteDraft.value ?: return
        viewModelScope.launch {
            if (draft.annotationId == null) {
                if (draft.noteText.isNotBlank() || draft.selectedQuote.isNotBlank()) {
                    val newId = repository.createAnnotation(
                        messageId = draft.messageId,
                        sectionType = draft.sectionType,
                        kind = if (draft.color == HighlightColor.NONE) AnnotationKind.NOTE else draft.kind,
                        color = draft.color,
                        startOffset = draft.startOffset,
                        endOffset = draft.endOffset,
                        selectedQuote = draft.selectedQuote,
                        sourceSectionText = draft.sourceSectionText,
                        noteText = draft.noteText.takeIf { it.isNotBlank() },
                        tagsCsv = draft.tagsCsv,
                        isPinned = draft.isPinned
                    )
                    pushUndoAction(AnnotationUndoAction.Created(messageId = draft.messageId, annotationId = newId))
                    _toastMessage.emit("یادداشت ذخیره شد")
                }
            } else {
                repository.updateAnnotationContent(
                    annotationId = draft.annotationId,
                    noteText = draft.noteText.takeIf { it.isNotBlank() },
                    tagsCsv = draft.tagsCsv,
                    color = draft.color,
                    kind = draft.kind,
                    isPinned = draft.isPinned
                )
                _toastMessage.emit("تغییرات ذخیره شد")
            }
            _activeNoteDraft.value = null
        }
    }

    fun dismissNoteDraft() {
        _activeNoteDraft.value = null
    }

    fun removeHighlightColor(annotationId: Long) {
        viewModelScope.launch {
            val prev = repository.getAllActiveAnnotations().firstOrNull { it.id == annotationId }
            if (prev != null) {
                pushUndoAction(
                    AnnotationUndoAction.ColorChanged(
                        messageId = prev.messageId,
                        annotationId = annotationId,
                        previousColor = HighlightColor.fromKey(prev.colorKey),
                        previousKind = runCatching { AnnotationKind.valueOf(prev.kind) }.getOrDefault(AnnotationKind.HIGHLIGHT)
                    )
                )
            }
            repository.removeHighlightColor(annotationId)
            if (_activeNoteDraft.value?.annotationId == annotationId) {
                _activeNoteDraft.value = _activeNoteDraft.value?.copy(
                    color = HighlightColor.NONE,
                    kind = AnnotationKind.NOTE
                )
            }
            _toastMessage.emit("رنگ هایلایت حذف شد")
        }
    }

    fun changeAnnotationColor(annotationId: Long, color: HighlightColor) {
        viewModelScope.launch {
            val prev = repository.getAllActiveAnnotations().firstOrNull { it.id == annotationId }
            if (prev != null) {
                pushUndoAction(
                    AnnotationUndoAction.ColorChanged(
                        messageId = prev.messageId,
                        annotationId = annotationId,
                        previousColor = HighlightColor.fromKey(prev.colorKey),
                        previousKind = runCatching { AnnotationKind.valueOf(prev.kind) }.getOrDefault(AnnotationKind.HIGHLIGHT)
                    )
                )
            }
            repository.setAnnotationColor(annotationId, color)
            if (_activeNoteDraft.value?.annotationId == annotationId) {
                _activeNoteDraft.value = _activeNoteDraft.value?.copy(color = color)
            }
        }
    }

    fun toggleAnnotationPin(annotationId: Long, pinned: Boolean) {
        viewModelScope.launch {
            repository.setAnnotationPinned(annotationId, pinned)
        }
    }

    fun deleteAnnotationWithUndo(annotationId: Long) {
        viewModelScope.launch {
            val prev = repository.getAllActiveAnnotations().firstOrNull { it.id == annotationId }
            repository.softDeleteAnnotation(annotationId)
            _lastDeletedAnnotationId.value = annotationId
            if (prev != null) {
                pushUndoAction(AnnotationUndoAction.Deleted(messageId = prev.messageId, annotationId = annotationId))
            }
            if (_activeNoteDraft.value?.annotationId == annotationId) {
                _activeNoteDraft.value = null
            }
            _toastMessage.emit("حاشیه حذف شد")
        }
    }

    fun undoLastDelete() {
        val id = _lastDeletedAnnotationId.value ?: return
        viewModelScope.launch {
            repository.restoreAnnotation(id)
            _lastDeletedAnnotationId.value = null
            _annotationUndoStack.value = _annotationUndoStack.value.filterNot {
                it is AnnotationUndoAction.Deleted && it.annotationId == id
            }
            _toastMessage.emit("حاشیه بازگردانی شد")
        }
    }

    fun undoLastAnnotationAction(messageId: Long) {
        val stack = _annotationUndoStack.value
        val idx = stack.indexOfLast { it.messageId == messageId }
        if (idx < 0) return
        val action = stack[idx]
        _annotationUndoStack.value = stack.toMutableList().also { it.removeAt(idx) }
        viewModelScope.launch {
            when (action) {
                is AnnotationUndoAction.Created -> {
                    repository.softDeleteAnnotation(action.annotationId)
                    if (_activeNoteDraft.value?.annotationId == action.annotationId) {
                        _activeNoteDraft.value = null
                    }
                    _toastMessage.emit("آخرین علامت‌گذاری برگردانده شد")
                }
                is AnnotationUndoAction.Deleted -> {
                    repository.restoreAnnotation(action.annotationId)
                    if (_lastDeletedAnnotationId.value == action.annotationId) {
                        _lastDeletedAnnotationId.value = null
                    }
                    _toastMessage.emit("حاشیه بازگردانی شد")
                }
                is AnnotationUndoAction.ColorChanged -> {
                    val current = repository.getAllActiveAnnotations().firstOrNull { it.id == action.annotationId }
                    if (current != null) {
                        repository.updateAnnotationContent(
                            annotationId = action.annotationId,
                            noteText = current.noteText,
                            tagsCsv = current.tagsCsv,
                            color = action.previousColor,
                            kind = action.previousKind,
                            isPinned = current.isPinned
                        )
                    }
                    _toastMessage.emit("رنگ قبلی بازگردانی شد")
                }
            }
        }
    }

    fun manuallyReattachAnnotation(
        annotationId: Long,
        newStartOffset: Int,
        newEndOffset: Int,
        bodyText: String
    ) {
        viewModelScope.launch {
            repository.manuallyReattachAnnotation(annotationId, newStartOffset, newEndOffset, bodyText)
            _toastMessage.emit("حاشیه به محل جدید متصل شد")
        }
    }

    // --- Search ---

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
        if (query.trim().length < 2) {
            _searchResults.value = emptyList()
            _isSearching.value = false
            return
        }
        viewModelScope.launch {
            _isSearching.value = true
            val found = withContext(Dispatchers.IO) {
                repository.searchOffline(query)
            }
            if (_searchQuery.value == query) {
                _searchResults.value = found
                _isSearching.value = false
            }
        }
    }

    // --- Notes filters ---

    fun setNotesContentFilter(f: NotesContentFilter) { _notesContentFilter.value = f }
    fun setNotesQuery(q: String) { _notesQuery.value = q }
    fun setNotesYearFilter(y: Int?) { _notesYearFilter.value = y }
    fun setNotesSeasonFilter(s: PersianSeason?) { _notesSeasonFilter.value = s }
    fun setNotesColorFilter(c: HighlightColor?) { _notesColorFilter.value = c }
    fun setNotesTagFilter(t: String?) { _notesTagFilter.value = t }
    fun setNotesOnlyNeedsReview(only: Boolean) { _notesOnlyNeedsReview.value = only }

    // --- Grounded Gemini AI Assistant ---

    fun setAiPrompt(text: String) {
        _aiPrompt.value = text
    }

    fun setAiModel(option: AiModelOption) {
        if (!aiAdvancedUnlocked.value && option != AiModelOption.FLASH_LITE) return
        val nextLevel = if (!aiAdvancedUnlocked.value) AiAccuracyLevel.MINIMAL else option.coerceLevel(selectedAiLevel.value)
        viewModelScope.launch {
            settingsStore.setAiModel(option.modelId, nextLevel.key)
        }
    }

    fun setAiLevel(level: AiAccuracyLevel) {
        if (!aiAdvancedUnlocked.value && level != AiAccuracyLevel.MINIMAL) return
        val currentModel = selectedAiModel.value
        val safeLevel = currentModel.coerceLevel(level)
        viewModelScope.launch {
            settingsStore.setAiModel(currentModel.modelId, safeLevel.key)
        }
    }

    fun tryUnlockAiAdvanced(rawPin: String): Boolean {
        return if (verifyAiPin(rawPin)) {
            viewModelScope.launch {
                settingsStore.setAiAdvancedUnlocked(true)
                _toastMessage.emit("مدل‌ها و سطوح دقت پیشرفته باز شد.")
            }
            true
        } else {
            false
        }
    }

    fun lockAiAdvanced() {
        viewModelScope.launch {
            settingsStore.setAiAdvancedUnlocked(false)
            _toastMessage.emit("حالت سریع پیش‌فرض فعال و قفل شد.")
        }
    }

    fun askAiQuickPrompt(sample: String) {
        _aiPrompt.value = sample
        askAi()
    }

    fun saveCurrentAiAnswerToArchive() {
        val success = _aiState.value as? AiAnswerUiState.Success ?: return
        val q = _lastAskedQuestion.value.ifBlank { _aiPrompt.value }.trim()
        if (q.isBlank() || _savedIdForCurrentAnswer.value != null) return
        viewModelScope.launch(Dispatchers.IO) {
            val sourcesArray = JSONArray()
            success.sources.forEach { src ->
                sourcesArray.put(
                    JSONObject().apply {
                        put("messageId", src.messageId)
                        put("title", src.title)
                        put("dateFormatted", src.dateFormatted)
                        put("excerpt", src.excerpt)
                    }
                )
            }
            val id = repository.saveAiQa(
                SavedAiQaEntity(
                    question = q,
                    answerText = success.answerText,
                    modelLabel = success.usedModelLabel,
                    sourcesJson = sourcesArray.toString()
                )
            )
            _savedIdForCurrentAnswer.value = id
            _toastMessage.emit("پرسش و پاسخ به آرشیو افزوده شد.")
        }
    }

    fun deleteSavedAiQa(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            val existing = repository.getAllSavedAiQa().firstOrNull { it.id == id }
            if (existing != null) {
                settingsStore.addDeletedAiArchiveId(
                    ArchiveRepository.aiArchiveDocId(existing.question, existing.createdAt)
                )
            }
            repository.deleteSavedAiQa(id)
            if (_savedIdForCurrentAnswer.value == id) {
                _savedIdForCurrentAnswer.value = null
            }
            _messageChatTurns.value = _messageChatTurns.value.map { turn ->
                if (turn.savedArchiveId == id) turn.copy(savedArchiveId = null) else turn
            }
            _toastMessage.emit("از آرشیو حذف شد.")
        }
    }

    fun sendMessageAiPrompt(message: MessageEntity, bodyText: String, rawPrompt: String) {
        val prompt = rawPrompt.trim()
        if (prompt.isEmpty() || _messageChatGenerating.value) return
        if (bodyText.isBlank()) {
            _messageChatError.value = "متن کامل این پیام هنوز روی دستگاه ذخیره نشده است."
            return
        }
        val historySnapshot = _messageChatTurns.value
        val userTurn = MessageChatTurn(
            id = UUID.randomUUID().toString(),
            isUser = true,
            text = prompt
        )
        _messageChatTurns.value = historySnapshot + userTurn
        _messageChatError.value = null
        _messageChatStreamingText.value = ""
        _messageChatGenerating.value = true

        messageChatJob?.cancel()
        messageChatJob = viewModelScope.launch {
            val model = selectedAiModel.value
            val level = model.coerceLevel(selectedAiLevel.value)
            val result = aiRepository.chatAboutMessageStream(
                messageTitle = message.displayTitle,
                messageDate = message.dateFormatted,
                messageBody = bodyText,
                history = historySnapshot,
                userPrompt = prompt,
                modelOption = model,
                requestedLevel = level,
                onPartialUpdate = { partial, _ ->
                    _messageChatStreamingText.value = partial
                }
            )
            result.fold(
                onSuccess = { (text, usedFallback) ->
                    val label = if (usedFallback) {
                        "${AiModelOption.FLASH_LITE.displayName} • جایگزین سریع"
                    } else {
                        "${model.displayName} • ${level.labelFa}"
                    }
                    _messageChatTurns.value = _messageChatTurns.value + MessageChatTurn(
                        id = UUID.randomUUID().toString(),
                        isUser = false,
                        text = text,
                        questionForArchive = prompt,
                        modelLabel = label
                    )
                },
                onFailure = { err ->
                    _messageChatError.value = err.localizedMessage?.takeIf { it.isNotBlank() }
                        ?: "در ارتباط با سرویس هوش مصنوعی خطایی رخ داد."
                }
            )
            _messageChatStreamingText.value = ""
            _messageChatGenerating.value = false
        }
    }

    fun archiveMessageChatTurn(message: MessageEntity, turn: MessageChatTurn) {
        if (turn.isUser || turn.text.isBlank() || turn.savedArchiveId != null) return
        viewModelScope.launch(Dispatchers.IO) {
            val qLabel = buildString {
                append("دربارهٔ پیام «")
                append(message.displayTitle)
                append("»: ")
                append(turn.questionForArchive.ifBlank { "پرسش دربارهٔ متن پیام" })
            }
            val sourcesArray = JSONArray().apply {
                put(
                    JSONObject().apply {
                        put("messageId", message.id)
                        put("title", message.displayTitle)
                        put("dateFormatted", message.dateFormatted)
                        put("excerpt", turn.text.take(160))
                    }
                )
            }
            val id = repository.saveAiQa(
                SavedAiQaEntity(
                    question = qLabel,
                    answerText = turn.text,
                    modelLabel = turn.modelLabel.ifBlank { selectedAiModel.value.displayName },
                    sourcesJson = sourcesArray.toString()
                )
            )
            _messageChatTurns.value = _messageChatTurns.value.map {
                if (it.id == turn.id) it.copy(savedArchiveId = id) else it
            }
            _toastMessage.emit("به آرشیو هوش مصنوعی افزوده شد.")
        }
    }

    fun clearMessageAiChat() {
        messageChatJob?.cancel()
        messageChatJob = null
        _messageChatTurns.value = emptyList()
        _messageChatGenerating.value = false
        _messageChatStreamingText.value = ""
        _messageChatError.value = null
    }

    fun askAi() {
        val question = _aiPrompt.value.trim()
        if (question.length < 3) return
        _lastAskedQuestion.value = question
        _savedIdForCurrentAnswer.value = null
        aiJob?.cancel()
        aiJob = viewModelScope.launch {
            _aiState.value = AiAnswerUiState.Loading
            val model = selectedAiModel.value
            val level = model.coerceLevel(selectedAiLevel.value)
            val grounded = withContext(Dispatchers.IO) {
                val msgs = repository.getAllMessages()
                val revisions = repository.getRevisionMapForAllSaved()
                aiRepository.buildGroundedContext(
                    question = question,
                    messages = msgs,
                    revisionsByMessageId = revisions,
                    modelOption = model,
                    requestedLevel = level
                )
            }
            val result = aiRepository.askQuestionStream(
                question = question,
                modelOption = model,
                requestedLevel = level,
                grounded = grounded,
                onPartialUpdate = { partial, label ->
                    _aiState.value = AiAnswerUiState.Streaming(
                        partialText = partial,
                        sources = grounded.sources,
                        usedModelLabel = label
                    )
                }
            )
            result.fold(
                onSuccess = { (text, usedFallback) ->
                    val label = if (usedFallback) {
                        "${AiModelOption.FLASH_LITE.displayName} • جایگزین سریع"
                    } else {
                        "${model.displayName} • ${level.labelFa}"
                    }
                    _aiState.value = AiAnswerUiState.Success(
                        answerText = text,
                        sources = grounded.sources,
                        usedModelLabel = label,
                        usedFallback = usedFallback
                    )
                },
                onFailure = { err ->
                    val friendly = err.localizedMessage?.takeIf { it.isNotBlank() }
                        ?: "در ارتباط با سرویس هوش مصنوعی خطایی رخ داد."
                    _aiState.value = AiAnswerUiState.Error(friendly)
                }
            )
        }
    }

    // --- End-of-Message Highlights Digest Synthesis ---

    fun generateHighlightsDigest(message: MessageEntity, annotations: List<AnnotationEntity>) {
        val quotes = annotations.map { it.selectedQuote.trim() }.filter { it.isNotEmpty() }.distinct()
        if (quotes.isEmpty()) {
            viewModelScope.launch {
                _toastMessage.emit("ابتدا بخشی از متن را هایلایت یا خط‌دار کنید.")
            }
            return
        }
        digestJob?.cancel()
        digestJob = viewModelScope.launch {
            _highlightsDigestState.value = HighlightsDigestUiState.Loading
            val number = messageNumbers.value[message.id]
            val result = aiRepository.synthesizeHighlightsToText(
                messageTitle = message.displayTitle,
                messageDate = message.dateFormatted,
                messageNumber = number,
                highlights = quotes,
                modelOption = selectedAiModel.value,
                requestedLevel = selectedAiLevel.value
            )
            val digestState = result.fold(
                onSuccess = { (formatted, usedFallback) ->
                    copyRawToClipboard(formatted, "گزیدهٔ هایلایت‌ها در کلیپ‌بورد کپی شد.")
                    HighlightsDigestUiState.Ready(
                        formattedText = formatted,
                        usedAi = true,
                        noteFa = if (usedFallback) "با مدل سریع آماده و در کلیپ‌بورد کپی شد." else "متن آماده و در کلیپ‌بورد کپی شد."
                    )
                },
                onFailure = {
                    val fallbackText = buildLocalFormattedHighlightsDigest(message, number, quotes)
                    copyRawToClipboard(fallbackText, "ارتباط با هوش مصنوعی برقرار نشد؛ قالب مستقیم هایلایت‌ها کپی شد.")
                    HighlightsDigestUiState.Ready(
                        formattedText = fallbackText,
                        usedAi = false,
                        noteFa = "به‌دلیل عدم دسترسی موقت به هوش مصنوعی، تمام هایلایت‌ها با قالب مرتب مستقیم تنظیم و کپی شدند."
                    )
                }
            )
            _highlightsDigestState.value = digestState
        }
    }

    fun dismissHighlightsDigest() {
        digestJob?.cancel()
        _highlightsDigestState.value = HighlightsDigestUiState.Idle
    }

    fun copyRawToClipboard(text: String, toastFa: String = "متن در کلیپ‌بورد کپی شد.") {
        val ctx = getApplication<Application>()
        val clipboard = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("گفتارخوانی", text))
        viewModelScope.launch { _toastMessage.emit(toastFa) }
    }

    private fun buildLocalFormattedHighlightsDigest(
        message: MessageEntity,
        messageNumber: Int?,
        quotes: List<String>
    ): String = buildString {
        append("✦ گزیدهٔ «")
        append(message.displayTitle)
        appendLine("»")
        val meta = buildList {
            if (messageNumber != null) add("پیام ${PersianDigits.toPersian(messageNumber)}")
            if (message.dateFormatted.isNotBlank()) add(message.dateFormatted)
        }
        if (meta.isNotEmpty()) {
            appendLine(meta.joinToString(" • "))
        }
        appendLine("─────────────────")
        appendLine()
        quotes.forEach { q ->
            append("• «")
            append(q)
            appendLine("»")
            appendLine()
        }
        appendLine("─────────────────")
        append("✦ گفتارخوانی")
    }

    // --- Google Cloud Backup (Private per-user Firestore) ---

    fun setAutoCloudBackupEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.setAutoCloudBackupEnabled(enabled)
        }
    }

    fun resetCloudBackupState() {
        debouncedAutoBackupJob?.cancel()
        _cloudBackupState.value = CloudBackupUiState()
    }

    fun scheduleAutoCloudBackup(userId: String) {
        if (!settings.value.autoCloudBackupEnabled) return
        if (Firebase.auth.currentUser?.uid != userId) return
        debouncedAutoBackupJob?.cancel()
        debouncedAutoBackupJob = viewModelScope.launch {
            // Persist pending flag immediately so edits are never lost if offline or app closes
            settingsStore.setPendingCloudBackup(true)
            if (!container.connectivityObserver.isCurrentlyConnected()) {
                CloudBackupWorker.schedule(getApplication())
                _cloudBackupState.value = _cloudBackupState.value.copy(
                    isSyncing = false,
                    lastStatusMessageFa = "تغییرات ذخیره شد؛ به‌محض اتصال اینترنت به‌صورت خودکار روی گوگل بکاپ گرفته می‌شود.",
                    lastErrorFa = null
                )
                return@launch
            }
            // Short debounce so rapid consecutive edits batch cleanly into one fast background upload
            delay(1_000L)
            if (Firebase.auth.currentUser?.uid == userId && settings.value.autoCloudBackupEnabled) {
                if (container.connectivityObserver.isCurrentlyConnected()) {
                    backupNowToCloud(userId, silent = true)
                } else {
                    CloudBackupWorker.schedule(getApplication())
                }
            }
        }
    }

    fun onGoogleSignedInAutoSync(userId: String) {
        if (Firebase.auth.currentUser?.uid != userId) return
        viewModelScope.launch {
            cloudMutex.withLock {
                if (Firebase.auth.currentUser?.uid != userId) return@withLock
                // Always restore existing cloud data FIRST so a fresh install never overwrites cloud state.
                val restoredOk = restoreCloudBackupInternal(userId, forceApply = true, silent = false)
                if (restoredOk && settings.value.autoCloudBackupEnabled && Firebase.auth.currentUser?.uid == userId) {
                    pushCloudBackupInternal(userId, silent = true)
                }
            }
        }
    }

    fun backupNowToCloud(userId: String, silent: Boolean = false) {
        if (Firebase.auth.currentUser?.uid != userId) return
        viewModelScope.launch {
            cloudMutex.withLock {
                if (Firebase.auth.currentUser?.uid != userId) return@withLock
                pushCloudBackupInternal(userId, silent)
            }
        }
    }

    fun restoreFromCloud(userId: String, forceApply: Boolean = true, silent: Boolean = false) {
        if (Firebase.auth.currentUser?.uid != userId) return
        viewModelScope.launch {
            cloudMutex.withLock {
                if (Firebase.auth.currentUser?.uid != userId) return@withLock
                restoreCloudBackupInternal(userId, forceApply, silent)
            }
        }
    }

    private suspend fun pushCloudBackupInternal(userId: String, silent: Boolean): Boolean {
        if (!container.connectivityObserver.isCurrentlyConnected()) {
            settingsStore.setPendingCloudBackup(true)
            CloudBackupWorker.schedule(getApplication())
            val offlineMsg = "اینترنت در دسترس نیست؛ به‌محض اتصال، بکاپ خودکار روی گوگل انجام می‌شود."
            _cloudBackupState.value = _cloudBackupState.value.copy(
                isSyncing = false,
                lastStatusMessageFa = offlineMsg,
                lastErrorFa = null
            )
            if (!silent) _toastMessage.emit(offlineMsg)
            return false
        }
        _cloudBackupState.value = _cloudBackupState.value.copy(
            isSyncing = true,
            lastErrorFa = null
        )
        val res = container.pushCloudBackupSnapshot(userId)
        return res.fold(
            onSuccess = { summary ->
                val hasChanges = summary.uploadedAnnotations > 0 ||
                    summary.uploadedMessageStates > 0 ||
                    summary.uploadedAiArchive > 0 ||
                    summary.uploadedPreferences
                val statusMsg = if (!hasChanges) {
                    "همهٔ اطلاعات (مطالعه‌شده‌ها، حاشیه‌ها، آرشیو و تنظیمات) به‌روز هستند."
                } else {
                    "پشتیبان ابری به‌روزرسانی شد (${PersianDigits.toPersian(summary.uploadedAnnotations)} حاشیه، ${PersianDigits.toPersian(summary.uploadedMessageStates)} وضعیت پیام، ${PersianDigits.toPersian(summary.uploadedAiArchive)} آرشیو هوش مصنوعی)."
                }
                _cloudBackupState.value = CloudBackupUiState(
                    isSyncing = false,
                    lastBackupAtMs = summary.syncedAtMs,
                    lastStatusMessageFa = statusMsg,
                    lastErrorFa = null
                )
                if (!silent) _toastMessage.emit(statusMsg)
                true
            },
            onFailure = { err ->
                val msg = "بکاپ ابری در صف انتظار قرار گرفت و پس از برقراری اتصال انجام می‌شود (${err.localizedMessage ?: "عدم دسترسی موقت"})."
                _cloudBackupState.value = _cloudBackupState.value.copy(
                    isSyncing = false,
                    lastStatusMessageFa = msg,
                    lastErrorFa = if (silent) null else msg
                )
                if (!silent) _toastMessage.emit(msg)
                false
            }
        )
    }

    private suspend fun restoreCloudBackupInternal(
        userId: String,
        forceApply: Boolean,
        silent: Boolean
    ): Boolean {
        _cloudBackupState.value = _cloudBackupState.value.copy(
            isSyncing = true,
            lastErrorFa = null
        )
        val fetched = cloudBackupRepository.fetchBackup(userId)
        return fetched.fold(
            onSuccess = { payload ->
                val summary = withContext(Dispatchers.IO) {
                    repository.applyCloudRestore(
                        cloudAnnotations = payload.annotations,
                        cloudStates = payload.messageStates,
                        cloudAiArchive = payload.aiArchive,
                        forceApply = forceApply
                    )
                }
                if (payload.messageStates.isNotEmpty()) {
                    settingsStore.addSyncedMessageSourceKeys(payload.messageStates.map { it.sourceKey })
                }
                var restoredPrefs = false
                val pref = payload.preferences
                if (pref != null && (forceApply || pref.clientUpdatedAtMs > settings.value.settingsUpdatedAtMs)) {
                    settingsStore.applyCloudSettings(
                        themeMode = AppThemeMode.fromKey(pref.themeMode),
                        fontSizeSp = pref.fontSizeSp,
                        uiFontScale = pref.uiFontScale,
                        lineHeightMultiplier = pref.lineHeightMultiplier,
                        horizontalMarginDp = pref.horizontalMarginDp,
                        reduceTransparency = pref.reduceTransparency,
                        reduceMotion = pref.reduceMotion,
                        ttsSpeedRate = pref.ttsSpeedRate,
                        ttsTonePreset = pref.ttsTonePreset,
                        aiModelId = pref.aiModelId,
                        aiThinkingLevel = pref.aiThinkingLevel,
                        clientUpdatedAtMs = pref.clientUpdatedAtMs
                    )
                    restoredPrefs = true
                }
                val prefNote = if (restoredPrefs) " و تنظیمات" else ""
                val msg = "بازیابی کامل شد (${PersianDigits.toPersian(summary.restoredAnnotations)} حاشیهٔ جدید، ${PersianDigits.toPersian(summary.updatedAnnotations)} به‌روزرسانی، ${PersianDigits.toPersian(summary.restoredMessageStates)} وضعیت پیام، ${PersianDigits.toPersian(summary.restoredAiArchive)} آرشیو هوش مصنوعی$prefNote)."
                _cloudBackupState.value = CloudBackupUiState(
                    isSyncing = false,
                    lastBackupAtMs = summary.syncedAtMs,
                    lastStatusMessageFa = msg,
                    lastErrorFa = null
                )
                if (!silent) _toastMessage.emit(msg)
                true
            },
            onFailure = { err ->
                val msg = "خطا در بازیابی ابری: ${err.localizedMessage ?: "اتصال برقرار نشد"}"
                _cloudBackupState.value = _cloudBackupState.value.copy(
                    isSyncing = false,
                    lastErrorFa = msg
                )
                if (!silent) _toastMessage.emit(msg)
                false
            }
        )
    }

    // --- Clipboard & Share ---

    fun copyText(text: String, message: MessageEntity? = null, withSource: Boolean = false) {
        val ctx = getApplication<Application>()
        val clipboard = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val finalText = if (withSource && message != null) {
            buildString {
                append(text)
                append("\n\n— ")
                append(message.displayTitle)
                if (message.dateFormatted.isNotBlank()) {
                    append(" (")
                    append(message.dateFormatted)
                    append(")")
                }
                append("\n")
                append(message.canonicalUrl)
            }
        } else {
            text
        }
        clipboard.setPrimaryClip(ClipData.newPlainText("گفتارخوانی", finalText))
        viewModelScope.launch {
            _toastMessage.emit(
                if (withSource) "متن همراه با منبع رونوشت شد" else "متن رونوشت شد"
            )
        }
    }

    fun shareQuote(context: Context, text: String, message: MessageEntity) {
        val payload = buildString {
            append(text)
            append("\n\n— ")
            append(message.displayTitle)
            if (message.dateFormatted.isNotBlank()) {
                append(" (")
                append(message.dateFormatted)
                append(")")
            }
            append("\n")
            append(message.canonicalUrl)
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, payload)
        }
        context.startActivity(Intent.createChooser(intent, "اشتراک‌گذاری"))
    }

    fun openSourceUrl(context: Context, url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    // --- Settings ---

    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch { settingsStore.setThemeMode(mode) }
    }

    fun setFontSizeSp(sizeSp: Float) {
        viewModelScope.launch { settingsStore.setFontSizeSp(sizeSp) }
    }

    fun setUiFontScale(scale: Float) {
        viewModelScope.launch { settingsStore.setUiFontScale(scale) }
    }

    fun setLineHeightMultiplier(mult: Float) {
        viewModelScope.launch { settingsStore.setLineHeightMultiplier(mult) }
    }

    fun setHorizontalMarginDp(marginDp: Int) {
        viewModelScope.launch { settingsStore.setHorizontalMarginDp(marginDp) }
    }

    fun setReduceTransparency(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setReduceTransparency(enabled) }
    }

    fun setReduceMotion(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setReduceMotion(enabled) }
    }

    fun setTtsSpeedRate(rate: Float) {
        viewModelScope.launch { settingsStore.setTtsSpeedRate(rate) }
    }

    fun setTtsTonePreset(presetKey: String) {
        viewModelScope.launch { settingsStore.setTtsTonePreset(presetKey) }
    }

    // --- Backup & Export (SAF) ---

    fun exportJsonToUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val json = backupManager.exportJson()
                getApplication<Application>().contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(json.toByteArray(Charsets.UTF_8))
                }
                _toastMessage.emit("پشتیبان JSON با موفقیت ذخیره شد.")
            } catch (e: Exception) {
                _toastMessage.emit("خطا در ذخیرهٔ فایل پشتیبان.")
            }
        }
    }

    fun exportMarkdownToUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val md = backupManager.exportMarkdown()
                getApplication<Application>().contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(md.toByteArray(Charsets.UTF_8))
                }
                _toastMessage.emit("خروجی Markdown با موفقیت ذخیره شد.")
            } catch (e: Exception) {
                _toastMessage.emit("خطا در ذخیرهٔ فایل Markdown.")
            }
        }
    }

    fun importJsonFromUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val content = getApplication<Application>().contentResolver.openInputStream(uri)
                    ?.bufferedReader(Charsets.UTF_8)
                    ?.use { it.readText() }
                    .orEmpty()
                val report = backupManager.importJson(content)
                _backupReport.value = report
            } catch (e: Exception) {
                _backupReport.value = BackupImportReport(0, 0, 0, 0, "خواندن فایل انتخاب‌شده ناموفق بود.")
            }
        }
    }

    fun clearBackupReport() {
        _backupReport.value = null
    }

    private fun SeasonFolderRow.toUi(): SeasonFolderUi {
        if (dateNeedsReview || jalaliYear == null || seasonCode == null) {
            return SeasonFolderUi(
                key = "needs_review",
                year = null,
                season = null,
                dateNeedsReview = true,
                title = "نیازمند بررسی تاریخ",
                totalCount = totalCount,
                unreadCount = unreadCount
            )
        }
        val season = PersianSeason.fromCode(seasonCode) ?: PersianSeason.AUTUMN
        return SeasonFolderUi(
            key = "${jalaliYear}_${season.code}",
            year = jalaliYear,
            season = season,
            dateNeedsReview = false,
            title = "${season.labelFa} ${PersianDigits.toPersian(jalaliYear)}",
            totalCount = totalCount,
            unreadCount = unreadCount
        )
    }
}
