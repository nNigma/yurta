package dev.rgb.yurta

import android.app.Application

class YurtaApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.load(this)
        Yurta.init(this)
        ShizukuBridge.init(this)
    }
}
