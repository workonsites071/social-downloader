package com.example

import android.app.Application
import com.example.data.download.DownloadService
import com.example.data.download.TurboDownloadEngine
import com.example.data.local.DownloadRepository
import com.example.data.local.PulseDatabase
import com.example.data.local.SettingsRepository
import com.example.data.network.StrategyMemory

class PulseDLApp : Application() {
    lateinit var database: PulseDatabase
        private set
    lateinit var downloadRepository: DownloadRepository
        private set
    lateinit var settingsRepository: SettingsRepository
        private set
    lateinit var downloadEngine: TurboDownloadEngine
        private set

    override fun onCreate() {
        super.onCreate()
        StrategyMemory.init(this)
        database = PulseDatabase.getInstance(this)
        downloadRepository = DownloadRepository(database.downloadDao())
        settingsRepository = SettingsRepository(this)
        downloadEngine = TurboDownloadEngine(this, downloadRepository, settingsRepository)
        DownloadService.ensureChannels(this)
    }
}
