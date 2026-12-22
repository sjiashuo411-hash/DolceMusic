package com.sjiashuo.dolcemusic

import android.app.Application

class DolceApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.applyTheme(this)
    }
}
