package com.moonvpn.freedom

import android.app.Application
import com.moonvpn.freedom.data.license.LicenseRepository

class App : Application() {

    override fun onCreate() {
        super.onCreate()

        initializeApp()

    }

    private fun initializeApp() {

        LicenseRepository.initialize(this)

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
