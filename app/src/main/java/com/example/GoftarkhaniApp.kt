package com.example

import android.app.Application
import com.example.data.ai.ArchiveAiRepository
import com.example.data.backup.BackupManager
import com.example.data.cloud.CloudBackupRepository
import com.example.data.db.AppDatabase
import com.example.data.network.DirectRahbarHttpClient
import com.example.data.network.RahbarNetworkClient
import com.example.data.prefs.SettingsDataStore
import com.example.data.sync.ArchiveRepository
import com.example.data.sync.ArchiveSyncWorker
import com.example.data.sync.NetworkConnectivityObserver
import com.example.data.sync.SyncCoordinator

class AppContainer(application: Application) {
    val database: AppDatabase = AppDatabase.create(application)
    val repository: ArchiveRepository = ArchiveRepository(database)
    val settingsStore: SettingsDataStore = SettingsDataStore(application)
    val backupManager: BackupManager = BackupManager(repository)
    val networkClient: RahbarNetworkClient = DirectRahbarHttpClient()
    val aiRepository: ArchiveAiRepository by lazy { ArchiveAiRepository() }
    val cloudBackupRepository: CloudBackupRepository by lazy { CloudBackupRepository(application) }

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
            }
        )
        connectivityObserver.start()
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
