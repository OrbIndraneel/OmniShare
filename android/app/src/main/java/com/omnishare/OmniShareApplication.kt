package com.omnishare

import android.app.Application
import com.omnishare.di.AppContainer

/**
 * Application entry point for OmniShare.
 * Hosts shared [AppContainer] dependencies without background telemetry.
 */
class OmniShareApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
