package com.example

import android.app.Application
import com.example.data.ai.ArchiveAiRepository
import com.example.data.backup.BackupManager
import com.example.data.cloud.CloudBackupRepository
import com.example.data.cloud.CloudBackupSummary
import com.example.data.cloud.CloudBackupWorker
import com.example.data.cloud.CloudPreferencesRecord
import com.example.data.db.AppDatabase
import com.example.data.network.DirectRahbarHttpClient
import com.example.data.network.RahbarNetworkClient
import com.example.data.prefs.SettingsDataStore
import com.example.data.sync.ArchiveRepository
import com.example.data.sync.ArchiveSyncWorker
import com.example.data.sync.NetworkConnectivityObserver
import com.example.data.sync.SyncCoordinator
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class AppContainer(private val application: Application) {
    val database: AppDatabase = AppDatabase.create(application)
    val repository: ArchiveRepository = ArchiveRepository(database)
    val settingsStore: SettingsDataStore = SettingsDataStore(application)
    val backupManager: BackupManager = BackupManager(repository)
    val networkClient: RahbarNetworkClient = DirectRahbarHttpClient()
    val aiRepository: ArchiveAiRepository by lazy { ArchiveAiRepository() }
    val cloudBackupRepository: CloudBackupRepository by lazy { CloudBackupRepository(application) }

    val cloudBackupMutex = Mutex()
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var connectivityObserver: NetworkConnectivityObserver
        private set

    val syncCoordinator: SyncCoordinator by lazy {
        SyncCoordinator(
            repository = repository,
            networkClient = networkClient,
            isNetworkAvailable = { connectivityObserver.isCurrentlyConnected() },
            scheduleBackgroundContinuation = { ArchiveSyncWorker.schedule(application) }
        )
    }

    init {
        connectivityObserver = NetworkConnectivityObserver(
            context = application,
            onConnected = {
                syncCoordinator.triggerSyncAsync(userInitiated = false)
                appScope.launch {
                    val user = Firebase.auth.currentUser ?: return@launch
                    val settings = settingsStore.settings.first()
                    if (settings.autoCloudBackupEnabled && settingsStore.hasPendingCloudBackup()) {
                        performCloudBackupPush(user.uid)
                    }
                }
            }
        )
        connectivityObserver.start()
    }

    suspend fun pushCloudBackupSnapshot(userId: String): Result<CloudBackupSummary> {
        val annotations = repository.getAllAnnotationsIncludingDeleted()
        val messages = repository.getAllMessages()
        val savedAiQa = repository.getAllSavedAiQa()
        val deletedAiIds = settingsStore.getDeletedAiArchiveIds()
        val previouslySyncedKeys = settingsStore.getSyncedMessageSourceKeys()
        val currentSettings = settingsStore.settings.first()
        val prefRecord = if (currentSettings.settingsUpdatedAtMs > 0L) {
            CloudPreferencesRecord(
                themeMode = currentSettings.themeMode.key,
                fontSizeSp = currentSettings.fontSizeSp,
                uiFontScale = currentSettings.uiFontScale,
                lineHeightMultiplier = currentSettings.lineHeightMultiplier,
                horizontalMarginDp = currentSettings.horizontalMarginDp,
                reduceTransparency = currentSettings.reduceTransparency,
                reduceMotion = currentSettings.reduceMotion,
                ttsSpeedRate = currentSettings.ttsSpeedRate,
                ttsTonePreset = currentSettings.ttsTonePreset,
                aiModelId = currentSettings.aiModelId,
                aiThinkingLevel = currentSettings.aiThinkingLevel,
                clientUpdatedAtMs = currentSettings.settingsUpdatedAtMs
            )
        } else {
            null
        }
        val messagesById = messages.associateBy { it.id }
        val res = cloudBackupRepository.pushBackup(
            userId = userId,
            annotations = annotations,
            messagesById = messagesById,
            allMessages = messages,
            savedAiQa = savedAiQa,
            deletedAiArchiveIds = deletedAiIds,
            previouslySyncedSourceKeys = previouslySyncedKeys,
            preferences = prefRecord,
            autoBackupEnabled = currentSettings.autoCloudBackupEnabled
        )
        res.onSuccess { summary ->
            if (summary.syncedSourceKeys.isNotEmpty()) {
                settingsStore.addSyncedMessageSourceKeys(summary.syncedSourceKeys)
            }
            settingsStore.setPendingCloudBackup(false)
        }.onFailure {
            settingsStore.setPendingCloudBackup(true)
            CloudBackupWorker.schedule(application)
        }
        return res
    }

    suspend fun performCloudBackupPush(userId: String): Boolean {
        return cloudBackupMutex.withLock {
            if (Firebase.auth.currentUser?.uid != userId) return@withLock true
            if (!connectivityObserver.isCurrentlyConnected()) {
                settingsStore.setPendingCloudBackup(true)
                CloudBackupWorker.schedule(application)
                return@withLock false
            }
            pushCloudBackupSnapshot(userId).isSuccess
        }
    }
}

class GoftarkhaniApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
