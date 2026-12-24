package com.ghost.assistant

import android.app.Application

class GhostApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        GhostServiceLocator.init(this)
    }
}
