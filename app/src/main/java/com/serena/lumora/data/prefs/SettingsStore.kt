package com.serena.lumora.data.prefs

import android.content.Context

/** Lightweight persisted settings. */
class SettingsStore(ctx: Context) {
    private val sp = ctx.getSharedPreferences("lumora.settings", Context.MODE_PRIVATE)

    var aspect: String
        get() = sp.getString("aspect", "4:3") ?: "4:3"
        set(v) = sp.edit().putString("aspect", v).apply()

    var grid: String // thirds | phi | off
        get() = sp.getString("grid", "thirds") ?: "thirds"
        set(v) = sp.edit().putString("grid", v).apply()

    var horizonLevel: Boolean
        get() = sp.getBoolean("horizon", true)
        set(v) = sp.edit().putBoolean("horizon", v).apply()

    var timerSec: Int
        get() = sp.getInt("timer", 0)
        set(v) = sp.edit().putInt("timer", v).apply()

    var saveMediaStore: Boolean
        get() = sp.getBoolean("mediastore", true)
        set(v) = sp.edit().putBoolean("mediastore", v).apply()

    var seoSeeded: Boolean
        get() = sp.getBoolean("seeded", false)
        set(v) = sp.edit().putBoolean("seeded", v).apply()

    var lastPresetId: Long
        get() = sp.getLong("lastPreset", -1)
        set(v) = sp.edit().putLong("lastPreset", v).apply()

    var tourSeen: Boolean
        get() = sp.getBoolean("tour", false)
        set(v) = sp.edit().putBoolean("tour", v).apply()
}
