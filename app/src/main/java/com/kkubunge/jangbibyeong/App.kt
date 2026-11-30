package com.kkubunge.jangbibyeong

import android.app.Application
import com.kkubunge.jangbibyeong.data.GearRepository
import com.kkubunge.jangbibyeong.update.AppUpdater

class App : Application() {
    lateinit var repository: GearRepository
        private set

    lateinit var updater: AppUpdater
        private set

    override fun onCreate() {
        super.onCreate()
        repository = GearRepository(applicationContext)
        updater = AppUpdater(applicationContext)

        if (repository.snapshot.value.settings.autoCheckUpdateOnLaunch) {
            updater.checkForUpdate(silentIfUpToDate = true)
        }
    }
}
