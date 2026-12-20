package com.ken.fittrack

import android.app.Application

/**
 * Loads the saved backend URL before any screen or widget runs, so a
 * backend chosen in-app (Dashboard → gear icon) survives restarts and is
 * also used by the home-screen Quick Log widget.
 */
class FitTrackApp : Application() {

    override fun onCreate() {
        super.onCreate()
        Settings.load(this)
    }
}