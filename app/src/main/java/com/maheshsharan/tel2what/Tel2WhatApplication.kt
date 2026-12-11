package com.maheshsharan.tel2what

import android.app.Application
import android.os.StrictMode
import android.util.Log
import com.maheshsharan.tel2what.data.local.AppPreferences
import com.maheshsharan.tel2what.di.AppContainer

class Tel2WhatApplication : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        AppPreferences(this).applyTheme()
        container = AppContainer(this)

        if (BuildConfig.DEBUG) {
            setupStrictMode()
        }
    }

    private fun setupStrictMode() {
        Log.w("Tel2What:Validation", "🔥 Strict Mode Enabled for Media & JNI Profiling")

        // Track UI thread blocks & latency
        StrictMode.setThreadPolicy(
            StrictMode.ThreadPolicy.Builder()
                .detectDiskReads()
                .detectDiskWrites()
                .detectNetwork()
                .detectCustomSlowCalls() // Native encoding shouldn't block main
                .penaltyLog()
                .penaltyFlashScreen() // Obvious visual indicator on dev builds
                .build()
        )

        // Track Memory Boundaries, IO handles and Native Object lifecycles
        StrictMode.setVmPolicy(
            StrictMode.VmPolicy.Builder()
                .detectLeakedSqlLiteObjects()
                .detectLeakedClosableObjects()      // Specifically looking for MediaCodec/Surface/FileDescriptors
                .detectActivityLeaks()
                .detectLeakedRegistrationObjects()
                .detectCleartextNetwork()
                .penaltyLog()
                // .penaltyDeath() // We'll disable death until the stress test finishes otherwise it halts the batch
                .build()
        )
    }
}
