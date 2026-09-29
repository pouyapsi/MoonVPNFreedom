package com.moonvpn.freedom

import android.app.Application
import com.moonvpn.freedom.data.auth.AuthSessionRepository
import com.moonvpn.freedom.data.license.LicenseRepository
import com.moonvpn.freedom.data.repository.ServerRepository
import com.moonvpn.freedom.data.ssh.SshHostKeyPolicy
import com.moonvpn.freedom.data.sync.AccountServerSyncService
import com.moonvpn.freedom.installer.InstallationCheckpointRepository

class App : Application() {

    override fun onCreate() {
        super.onCreate()

        initializeApp()

    }

    private fun initializeApp() {

        LicenseRepository.initialize(this)
        AuthSessionRepository.initialize(this)
        SshHostKeyPolicy.initialize(this)
        ServerRepository.initialize(this)
        AccountServerSyncService.initialize()
        InstallationCheckpointRepository.initialize(this)

        // TODO
        // Language
        // Theme
        // Logger
        // Database
        // Preferences
        // Plugin Engine
        // TON Billing
        // Crash Handler

    }

}
