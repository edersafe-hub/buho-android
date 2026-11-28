package com.eder.buho

import android.app.Application
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform

/** Arranca Python (Chaquopy) una sola vez, antes de abrir cualquier pantalla. */
class BuhoApp : Application() {
    override fun onCreate() {
        super.onCreate()
        if (!Python.isStarted()) {
            Python.start(AndroidPlatform(this))
        }
    }
}
