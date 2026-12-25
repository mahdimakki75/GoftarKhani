package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.configureAppCheck
import com.example.data.cloud.authStateFlow
import com.example.data.cloud.launchInteractiveGoogleSignIn
import com.example.data.cloud.signOutFromGoogle
import com.example.data.db.MessageEntity
import com.example.ui.MainTab
import com.example.ui.MainViewModel
import com.example.ui.components.FloatingGlassBottomBar
import com.example.ui.components.GlassSideNavigationRail
import com.example.ui.components.NoteEditorBottomSheet
import com.example.ui.screens.AiAssistantScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.NotesScreen
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.ReaderScreen
import com.example.ui.screens.SearchScreen
import com.example.ui.screens.SeasonMessagesScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.WelcomeScreen
import com.example.ui.theme.GoftarkhaniTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.flow.collectLatest

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        // MUST run before setContent or accessing ViewModels/Firebase AI/Firestore
        configureAppCheck(this, intent)

        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()

            GoftarkhaniTheme(
                themeMode = settings.themeMode,
                uiFontScale = settings.uiFontScale,
                reduceTransparency = settings.reduceTransparency,
                reduceMotion = settings.reduceMotion
            ) {
                GoftarkhaniRoot(viewModel = viewModel)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Trigger non-blocking foreground refresh check (coalesced & mutex-protected)
        viewModel.onAppForeground()
    }
}

@Composable
private fun GoftarkhaniRoot(viewModel: MainViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val authFlow = remember { Firebase.auth.authStateFlow() }
    val currentUser by authFlow.collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)

    var isSigningIn by remember { mutableStateOf(false) }
    var authErrorFa by remember { mutableStateOf<String?>(null) }

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val syncState by viewModel.syncState.collectAsStateWithLifecycle()
    val syncStatusEntity by viewModel.syncStatusEntity.collectAsStateWithLifecycle()
    val syncLogs by viewModel.syncLogs.collectAsStateWithLifecycle()
    val archiveCounts by viewModel.archiveCounts.collectAsStateWithLifecycle()
    val lastReadMessage by viewModel.lastReadMessage.collectAsStateWithLifecycle()
    val allMessages by viewModel.allMessages.collectAsStateWithLifecycle()
    val messageNumbers by viewModel.messageNumbers.collectAsStateWithLifecycle()
    val folders by viewModel.seasonFolders.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarkedMessages.collectAsStateWithLifecycle()
    val allAnnotations by viewModel.allAnnotations.collectAsStateWithLifecycle()
    val annotationUndoStack by viewModel.annotationUndoStack.collectAsStateWithLifecycle()
    val savedAiArchive by viewModel.savedAiQaList.collectAsStateWithLifecycle()

    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val selectedFolder by viewModel.selectedFolder.collectAsStateWithLifecycle()
    val seasonFilter by viewModel.seasonFilter.collectAsStateWithLifecycle()
    val activeMessageId by viewModel.activeMessageId.collectAsStateWithLifecycle()
    val jumpTarget by viewModel.readerJumpTarget.collectAsStateWithLifecycle()
    val showSettings by viewModel.showSettings.collectAsStateWithLifecycle()
    val showOnboardingReplay by viewModel.showOnboardingReplay.collectAsStateWithLifecycle()

    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val searchResults by viewModel.searchResults.collectAsStateWithLifecycle()
    val isSearching by viewModel.isSearching.collectAsStateWithLifecycle()

    val notesContentFilter by viewModel.notesContentFilter.collectAsStateWithLifecycle()
    val notesQuery by viewModel.notesQuery.collectAsStateWithLifecycle()
    val notesYearFilter by viewModel.notesYearFilter.collectAsStateWithLifecycle()
    val notesSeasonFilter by viewModel.notesSeasonFilter.collectAsStateWithLifecycle()
    val notesColorFilter by viewModel.notesColorFilter.collectAsStateWithLifecycle()
    val notesTagFilter by viewModel.notesTagFilter.collectAsStateWithLifecycle()
    val notesOnlyNeedsReview by viewModel.notesOnlyNeedsReview.collectAsStateWithLifecycle()
    val activeNoteDraft by viewModel.activeNoteDraft.collectAsStateWithLifecycle()
    val backupReport by viewModel.backupReport.collectAsStateWithLifecycle()
    val lastDeletedId by viewModel.lastDeletedAnnotationId.collectAsStateWithLifecycle()

    val aiPrompt by viewModel.aiPrompt.collectAsStateWithLifecycle()
    val aiState by viewModel.aiState.collectAsStateWithLifecycle()
    val aiAdvancedUnlocked by viewModel.aiAdvancedUnlocked.collectAsStateWithLifecycle()
    val savedIdForCurrentAnswer by viewModel.savedIdForCurrentAnswer.collectAsStateWithLifecycle()
    val selectedAiModel by viewModel.selectedAiModel.collectAsStateWithLifecycle()
    val selectedAiLevel by viewModel.selectedAiLevel.collectAsStateWithLifecycle()
    val highlightsDigestState by viewModel.highlightsDigestState.collectAsStateWithLifecycle()
    val messageChatTurns by viewModel.messageChatTurns.collectAsStateWithLifecycle()
    val messageChatGenerating by viewModel.messageChatGenerating.collectAsStateWithLifecycle()
    val messageChatStreamingText by viewModel.messageChatStreamingText.collectAsStateWithLifecycle()
    val messageChatError by viewModel.messageChatError.collectAsStateWithLifecycle()
    val cloudState by viewModel.cloudBackupState.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }

    // Scope automatic debounced cloud backup strictly to the currently signed-in Google user
    val activeUid = currentUser?.uid
    key(activeUid) {
        val annotationsMutationSignature = remember(allAnnotations) {
            allAnnotations.map { "${it.id}:${it.updatedAt}:${it.isPinned}:${it.colorKey}:${it.kind}:${it.noteText.hashCode()}" }
        }
        val messagesMutationSignature = remember(allMessages) {
            allMessages.filter {
                it.isRead || it.isBookmarked || !it.customTitle.isNullOrBlank() || it.readingProgressFraction > 0.01f
            }.map {
                "${it.id}:${it.isRead}:${it.isBookmarked}:${it.customTitle.orEmpty()}:${(it.readingProgressFraction * 100).toInt()}"
            }
        }
        val aiArchiveSignature = remember(savedAiArchive) {
            savedAiArchive.map { "${it.id}:${it.createdAt}" }
        }
        val combinedSignature = remember(
            annotationsMutationSignature,
            messagesMutationSignature,
            aiArchiveSignature,
            settings.settingsUpdatedAtMs
        ) {
            listOf(
                annotationsMutationSignature.joinToString("|"),
                messagesMutationSignature.joinToString("|"),
                aiArchiveSignature.joinToString("|"),
                settings.settingsUpdatedAtMs.toString()
            ).joinToString("#")
        }
        var lastSeenSignature by remember(activeUid) { mutableStateOf<String?>(null) }

        LaunchedEffect(activeUid, settings.autoCloudBackupEnabled, combinedSignature) {
            if (activeUid == null || !settings.autoCloudBackupEnabled) {
                lastSeenSignature = null
                return@LaunchedEffect
            }
            val previous = lastSeenSignature
            lastSeenSignature = combinedSignature
            // Skip initial snapshot right after launch/sign-in; only push when user actually modifies data!
            if (previous != null && previous != combinedSignature) {
                viewModel.scheduleAutoCloudBackup(activeUid)
            }
        }
    }

    // SAF file pickers (zero storage permission required!)
    val exportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> uri?.let { viewModel.exportJsonToUri(it) } }

    val importJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let { viewModel.importJsonFromUri(it) } }

    val exportMarkdownLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/markdown")
    ) { uri -> uri?.let { viewModel.exportMarkdownToUri(it) } }

    LaunchedEffect(Unit) {
        viewModel.toastMessage.collectLatest { msg ->
            if (msg == "حاشیه حذف شد" && lastDeletedId != null) {
                val res = snackbarHostState.showSnackbar(
                    message = msg,
                    actionLabel = "بازگردانی",
                    duration = SnackbarDuration.Long
                )
                if (res == SnackbarResult.ActionPerformed) {
                    viewModel.undoLastDelete()
                }
            } else {
                snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
            }
        }
    }

    // Cold-start Welcome Screen
    if (!settings.hasEnteredApp) {
        WelcomeScreen(
            onEnterClicked = { viewModel.enterApp() }
        )
        return
    }

    // First-launch step-by-step Onboarding Tutorial (or manual replay from Settings)
    if (!settings.hasCompletedOnboarding || showOnboardingReplay) {
        OnboardingScreen(
            onComplete = { dontShowAgain -> viewModel.completeOnboarding(dontShowAgain) },
            onSkip = { viewModel.skipOnboarding() }
        )
        return
    }

    // Proper BackHandler stack for secondary screens
    BackHandler(enabled = activeNoteDraft != null) {
        viewModel.saveAndCloseNoteDraft()
    }
    BackHandler(enabled = activeNoteDraft == null && showSettings) {
        viewModel.closeSettings()
    }
    BackHandler(enabled = activeNoteDraft == null && !showSettings && activeMessageId != null) {
        viewModel.closeReader()
    }
    BackHandler(enabled = activeNoteDraft == null && !showSettings && activeMessageId == null && selectedFolder != null) {
        viewModel.closeFolder()
    }
    BackHandler(enabled = activeNoteDraft == null && !showSettings && activeMessageId == null && selectedFolder == null && selectedTab != MainTab.LIBRARY) {
        viewModel.selectTab(MainTab.LIBRARY)
    }

    val activeMessageFlow = remember(activeMessageId) {
        activeMessageId?.let { viewModel.observeMessage(it) }
    }
    val activeMessage by activeMessageFlow?.collectAsState(initial = null)
        ?: remember { mutableStateOf(null) }

    val activeRevisionFlow = remember(activeMessageId) {
        activeMessageId?.let { viewModel.observeCurrentRevision(it) }
    }
    val activeRevision by activeRevisionFlow?.collectAsState(initial = null)
        ?: remember { mutableStateOf(null) }

    val activeAnnotationsFlow = remember(activeMessageId) {
        activeMessageId?.let { viewModel.observeAnnotationsForMessage(it) }
    }
    val activeAnnotations by activeAnnotationsFlow?.collectAsState(initial = emptyList())
        ?: remember { mutableStateOf(emptyList()) }

    var prevNewerMsg by remember(activeMessage?.id) { mutableStateOf<MessageEntity?>(null) }
    var nextOlderMsg by remember(activeMessage?.id) { mutableStateOf<MessageEntity?>(null) }
    LaunchedEffect(activeMessage?.id) {
        val current = activeMessage ?: return@LaunchedEffect
        val (newer, older) = viewModel.getNeighborMessages(current)
        prevNewerMsg = newer
        nextOlderMsg = older
    }

    val folderMessagesFlow = remember(selectedFolder?.key) {
        selectedFolder?.let { viewModel.observeMessagesInFolder(it) }
    }
    val folderMessages by folderMessagesFlow?.collectAsState(initial = emptyList())
        ?: remember { mutableStateOf(emptyList()) }

    val handleSignInGoogle: () -> Unit = {
        authErrorFa = null
        isSigningIn = true
        launchInteractiveGoogleSignIn(
            context = context,
            credentialManager = credentialManager,
            scope = scope,
            onAuthSuccess = { user ->
                isSigningIn = false
                authErrorFa = null
                user?.uid?.let { uid ->
                    viewModel.onGoogleSignedInAutoSync(uid)
                }
            },
            onAuthCancelled = {
                isSigningIn = false
            },
            onAuthError = { err ->
                isSigningIn = false
                authErrorFa = err
            }
        )
    }

    val handleSignOutGoogle: () -> Unit = {
        signOutFromGoogle(
            credentialManager = credentialManager,
            scope = scope,
            onBeforeSignOut = {
                viewModel.resetCloudBackupState()
            },
            onComplete = {
                authErrorFa = null
            }
        )
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.padding(bottom = 84.dp)
            )
        }
    ) { _ ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            val isLandscapeOrWide = maxWidth >= 640.dp
            val showInlineNotesPanel = maxWidth >= 1040.dp
            val compactHeader = maxHeight < 500.dp

            val bottomNavPadding = if (isLandscapeOrWide) 8.dp else 82.dp

            if (showSettings) {
                SettingsScreen(
                    settings = settings,
                    archiveCounts = archiveCounts,
                    syncState = syncState,
                    syncStatusEntity = syncStatusEntity,
                    syncLogs = syncLogs,
                    backupReport = backupReport,
                    currentUser = currentUser,
                    cloudState = cloudState,
                    isSigningIn = isSigningIn,
                    authErrorFa = authErrorFa,
                    onBack = { viewModel.closeSettings() },
                    onChangeThemeMode = viewModel::setThemeMode,
                    onChangeFontSize = viewModel::setFontSizeSp,
                    onChangeUiFontScale = viewModel::setUiFontScale,
                    onChangeLineHeight = viewModel::setLineHeightMultiplier,
                    onChangeMargin = viewModel::setHorizontalMarginDp,
                    onChangeReduceTransparency = viewModel::setReduceTransparency,
                    onChangeReduceMotion = viewModel::setReduceMotion,
                    onSignInGoogle = handleSignInGoogle,
                    onSignOutGoogle = handleSignOutGoogle,
                    onToggleAutoCloudBackup = viewModel::setAutoCloudBackupEnabled,
                    onCloudBackupNow = { activeUid?.let { viewModel.backupNowToCloud(it) } },
                    onCloudRestoreNow = { activeUid?.let { viewModel.restoreFromCloud(it) } },
                    onSyncNow = viewModel::triggerManualSync,
                    onRecheckAllTexts = viewModel::recheckAllTexts,
                    onRetryFailed = viewModel::retryFailedDownloads,
                    onExportJson = { exportJsonLauncher.launch("goftarkhani-backup.json") },
                    onImportJson = { importJsonLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                    onExportMarkdown = { exportMarkdownLauncher.launch("goftarkhani-notes.md") },
                    onDismissBackupReport = viewModel::clearBackupReport,
                    onReplayOnboarding = viewModel::openOnboardingReplay,
                    onOpenExternalUrl = { url -> viewModel.openSourceUrl(context, url) }
                )
            } else {
                val currentMsg = activeMessage
                if (activeMessageId != null && currentMsg != null) {
                // Always full-screen when a message is open (both portrait AND landscape/tablet!)
                ReaderScreen(
                    message = currentMsg,
                    messageNumber = messageNumbers[currentMsg.id],
                    revision = activeRevision,
                    annotations = activeAnnotations,
                    prevNewerMessage = prevNewerMsg,
                    nextOlderMessage = nextOlderMsg,
                    settings = settings,
                    jumpTarget = jumpTarget,
                    showInlineSideNotesPanel = showInlineNotesPanel,
                    activeNoteDraft = activeNoteDraft,
                    highlightsDigestState = highlightsDigestState,
                    canUndoAnnotation = annotationUndoStack.any { it.messageId == currentMsg.id },
                    annotationUndoCount = annotationUndoStack.count { it.messageId == currentMsg.id },
                    onJumpTargetConsumed = viewModel::consumeJumpTarget,
                    onBack = { viewModel.closeReader() },
                    onUndoAnnotation = { viewModel.undoLastAnnotationAction(currentMsg.id) },
                    onToggleBookmark = { viewModel.toggleBookmark(currentMsg) },
                    onToggleRead = { viewModel.toggleRead(currentMsg) },
                    onUpdateCustomTitle = { newTitle -> viewModel.updateMessageCustomTitle(currentMsg.id, newTitle) },
                    onOpenMessage = { viewModel.openMessage(it) },
                    onPrioritizeDownload = { viewModel.prioritizeMessageDownload(currentMsg.id) },
                    onSaveReadingPosition = { p, c, f ->
                        viewModel.saveReadingPosition(currentMsg.id, p, c, f)
                    },
                    onCreateQuickHighlight = { kind, color, s, e, q, src ->
                        viewModel.createQuickHighlight(
                            currentMsg.id,
                            com.example.data.db.AnnotationSection.BODY,
                            kind, color, s, e, q, src
                        )
                    },
                    onChangeAnnotationColor = viewModel::changeAnnotationColor,
                    onOpenNewNote = { sec, s, e, q, src ->
                        viewModel.openNewNoteEditor(currentMsg.id, sec, s, e, q, src)
                    },
                    onOpenExistingNote = viewModel::openExistingNoteEditor,
                    onUpdateNoteDraft = viewModel::updateNoteDraft,
                    onSaveAndCloseNoteDraft = viewModel::saveAndCloseNoteDraft,
                    onDismissNoteDraft = viewModel::dismissNoteDraft,
                    onRemoveColorOnly = viewModel::removeHighlightColor,
                    onDeleteAnnotation = viewModel::deleteAnnotationWithUndo,
                    onManuallyReattach = viewModel::manuallyReattachAnnotation,
                    onGenerateHighlightsDigest = { viewModel.generateHighlightsDigest(currentMsg, activeAnnotations) },
                    onDismissHighlightsDigest = viewModel::dismissHighlightsDigest,
                    onCopyRaw = { txt -> viewModel.copyRawToClipboard(txt) },
                    onShareRaw = { txt ->
                        val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(android.content.Intent.EXTRA_TEXT, txt)
                        }
                        context.startActivity(android.content.Intent.createChooser(intent, "اشتراک‌گذاری"))
                    },
                    onCopy = { text, withSource -> viewModel.copyText(text, currentMsg, withSource) },
                    onShare = { text -> viewModel.shareQuote(context, text, currentMsg) },
                    onOpenSource = { url -> viewModel.openSourceUrl(context, url) },
                    onChangeThemeMode = viewModel::setThemeMode,
                    onChangeFontSize = viewModel::setFontSizeSp,
                    onChangeLineHeight = viewModel::setLineHeightMultiplier,
                    onChangeMargin = viewModel::setHorizontalMarginDp,
                    initialTtsSpeed = settings.ttsSpeedRate,
                    initialTtsToneKey = settings.ttsTonePreset,
                    onTtsSpeedChanged = viewModel::setTtsSpeedRate,
                    onTtsToneChanged = viewModel::setTtsTonePreset,
                    messageChatTurns = messageChatTurns,
                    messageChatGenerating = messageChatGenerating,
                    messageChatStreamingText = messageChatStreamingText,
                    messageChatError = messageChatError,
                    onSendMessageAiPrompt = { bodyText, promptText ->
                        viewModel.sendMessageAiPrompt(currentMsg, bodyText, promptText)
                    },
                    onArchiveMessageChatTurn = { turn ->
                        viewModel.archiveMessageChatTurn(currentMsg, turn)
                    },
                    onClearMessageAiChat = viewModel::clearMessageAiChat
                )
            } else {
                Box(modifier = Modifier.fillMaxSize()) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        if (isLandscapeOrWide) {
                            GlassSideNavigationRail(
                                selectedTab = selectedTab,
                                onSelectTab = { tab ->
                                    viewModel.selectTab(tab)
                                    if (tab == MainTab.LIBRARY) viewModel.closeFolder()
                                }
                            )
                        }

                        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                            when (selectedTab) {
                                MainTab.LIBRARY -> {
                                    val folder = selectedFolder
                                    if (folder != null) {
                                        SeasonMessagesScreen(
                                            folder = folder,
                                            messages = folderMessages,
                                            filter = seasonFilter,
                                            selectedMessageId = activeMessageId,
                                            messageNumbers = messageNumbers,
                                            bottomContentPadding = bottomNavPadding,
                                            onFilterChanged = viewModel::setSeasonFilter,
                                            onBack = { viewModel.closeFolder() },
                                            onOpenMessage = { viewModel.openMessage(it.id) }
                                        )
                                    } else {
                                        LibraryScreen(
                                            folders = folders,
                                            allMessages = allMessages,
                                            messageNumbers = messageNumbers,
                                            archiveCounts = archiveCounts,
                                            syncState = syncState,
                                            lastReadMessage = lastReadMessage,
                                            compactHeader = compactHeader,
                                            bottomContentPadding = bottomNavPadding,
                                            onRefresh = viewModel::triggerManualSync,
                                            onRetryFailed = viewModel::retryFailedDownloads,
                                            onOpenSettings = viewModel::openSettings,
                                            onOpenFolder = viewModel::openFolder,
                                            onOpenMessage = { viewModel.openMessage(it) },
                                            onToggleRead = viewModel::toggleRead,
                                            onContinueReading = { viewModel.openMessage(it.id) }
                                        )
                                    }
                                }
                                MainTab.SEARCH -> SearchScreen(
                                    query = searchQuery,
                                    results = searchResults,
                                    isSearching = isSearching,
                                    messageNumbers = messageNumbers,
                                    bottomContentPadding = bottomNavPadding,
                                    onQueryChanged = viewModel::updateSearchQuery,
                                    onOpenResult = { item ->
                                        viewModel.openMessage(
                                            messageId = item.message.id,
                                            offsetInBody = item.matchOffsetInBody,
                                            highlightAnnotationId = item.matchedAnnotationId,
                                            highlightQuery = if (item.matchedAnnotationId == null) searchQuery else null
                                        )
                                    }
                                )
                                MainTab.NOTES -> NotesScreen(
                                    annotations = allAnnotations,
                                    bookmarkedMessages = bookmarks,
                                    contentFilter = notesContentFilter,
                                    query = notesQuery,
                                    yearFilter = notesYearFilter,
                                    seasonFilter = notesSeasonFilter,
                                    colorFilter = notesColorFilter,
                                    tagFilter = notesTagFilter,
                                    onlyNeedsReview = notesOnlyNeedsReview,
                                    bottomContentPadding = bottomNavPadding,
                                    onContentFilterChanged = viewModel::setNotesContentFilter,
                                    onQueryChanged = viewModel::setNotesQuery,
                                    onYearFilterChanged = viewModel::setNotesYearFilter,
                                    onSeasonFilterChanged = viewModel::setNotesSeasonFilter,
                                    onColorFilterChanged = viewModel::setNotesColorFilter,
                                    onTagFilterChanged = viewModel::setNotesTagFilter,
                                    onNeedsReviewFilterChanged = viewModel::setNotesOnlyNeedsReview,
                                    onJumpToAnnotation = { ann ->
                                        viewModel.openMessage(
                                            messageId = ann.messageId,
                                            offsetInBody = ann.startOffset,
                                            highlightAnnotationId = ann.id
                                        )
                                    },
                                    onOpenBookmarkedMessage = { viewModel.openMessage(it.id) },
                                    onToggleBookmark = viewModel::toggleBookmark,
                                    onTogglePin = viewModel::toggleAnnotationPin,
                                    onShareAnnotation = { ann ->
                                        val payload = buildString {
                                            if (ann.selectedQuote.isNotBlank()) append("«${ann.selectedQuote}»")
                                            if (!ann.noteText.isNullOrBlank()) {
                                                if (isNotEmpty()) append("\n\n")
                                                append(ann.noteText)
                                            }
                                            append("\n\n— ${ann.messageTitle}")
                                            if (ann.messageDateFormatted.isNotBlank()) append(" (${ann.messageDateFormatted})")
                                            append("\n${ann.messageUrl}")
                                        }
                                        val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(android.content.Intent.EXTRA_TEXT, payload)
                                        }
                                        context.startActivity(android.content.Intent.createChooser(intent, "اشتراک‌گذاری"))
                                    },
                                    onDeleteWithUndo = viewModel::deleteAnnotationWithUndo
                                )
                                MainTab.ASSISTANT -> AiAssistantScreen(
                                    prompt = aiPrompt,
                                    selectedModel = selectedAiModel,
                                    selectedLevel = selectedAiLevel,
                                    aiAdvancedUnlocked = aiAdvancedUnlocked,
                                    aiState = aiState,
                                    savedIdForCurrentAnswer = savedIdForCurrentAnswer,
                                    savedArchive = savedAiArchive,
                                    savedMessagesCount = archiveCounts.savedCount,
                                    bottomContentPadding = bottomNavPadding,
                                    onPromptChanged = viewModel::setAiPrompt,
                                    onModelSelected = viewModel::setAiModel,
                                    onLevelSelected = viewModel::setAiLevel,
                                    onTryUnlockAdvanced = viewModel::tryUnlockAiAdvanced,
                                    onLockAdvanced = viewModel::lockAiAdvanced,
                                    onAsk = viewModel::askAi,
                                    onQuickPrompt = viewModel::askAiQuickPrompt,
                                    onSaveCurrentToArchive = viewModel::saveCurrentAiAnswerToArchive,
                                    onDeleteFromArchive = viewModel::deleteSavedAiQa,
                                    onCopyAnswer = { viewModel.copyRawToClipboard(it) },
                                    onOpenSourceMessage = { viewModel.openMessage(it) }
                                )
                            }
                        }
                    }

                    if (!isLandscapeOrWide) {
                        FloatingGlassBottomBar(
                            selectedTab = selectedTab,
                            onSelectTab = { tab ->
                                viewModel.selectTab(tab)
                                if (tab == MainTab.LIBRARY) viewModel.closeFolder()
                            },
                            modifier = Modifier.align(Alignment.BottomCenter)
                        )
                    }
                }
            }
            }
        }
    }

    // Bottom sheet note editor when NOT rendered inline in wide-tablet side panel
    val draft = activeNoteDraft
    val useInlinePanel = activeMessageId != null && showSettings.not()
    if (draft != null && !useInlinePanel) {
        NoteEditorBottomSheet(
            draft = draft,
            onUpdateDraft = viewModel::updateNoteDraft,
            onSaveAndClose = viewModel::saveAndCloseNoteDraft,
            onDismiss = viewModel::dismissNoteDraft,
            onRemoveColorOnly = {
                draft.annotationId?.let { viewModel.removeHighlightColor(it) }
                    ?: viewModel.updateNoteDraft { it.copy(color = com.example.data.db.HighlightColor.NONE) }
            },
            onDelete = draft.annotationId?.let { id -> { viewModel.deleteAnnotationWithUndo(id) } }
        )
    } else if (draft != null && activeMessageId != null) {
        BoxWithConstraints {
            if (maxWidth < 1040.dp) {
                NoteEditorBottomSheet(
                    draft = draft,
                    onUpdateDraft = viewModel::updateNoteDraft,
                    onSaveAndClose = viewModel::saveAndCloseNoteDraft,
                    onDismiss = viewModel::dismissNoteDraft,
                    onRemoveColorOnly = {
                        draft.annotationId?.let { viewModel.removeHighlightColor(it) }
                            ?: viewModel.updateNoteDraft { it.copy(color = com.example.data.db.HighlightColor.NONE) }
                    },
                    onDelete = draft.annotationId?.let { id -> { viewModel.deleteAnnotationWithUndo(id) } }
                )
            }
        }
    }
}
