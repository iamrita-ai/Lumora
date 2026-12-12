package com.serena.lumora

import android.app.Application
import com.serena.lumora.data.db.LumoraDb
import com.serena.lumora.data.prefs.SettingsStore
import com.serena.lumora.ui.camera.CameraVm

class LumoraApplication : Application() {
    lateinit var db: LumoraDb
        private set
    lateinit var settings: SettingsStore
        private set

    /** Shared camera state; profiles apply into this store so the camera tab reflects changes. */
    lateinit var cameraVm: CameraVm

    override fun onCreate() {
        super.onCreate()
        db = LumoraDb.build(this)
        settings = SettingsStore(this)
    }
}
