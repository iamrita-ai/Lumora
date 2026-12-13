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

    // ── LMC-style engine defaults (persisted across launches) ───────────────
    var burstFrames: Int               // 1..9
        get() = sp.getInt("burstFrames", 5)
        set(v) = sp.edit().putInt("burstFrames", v.coerceIn(1, 9)).apply()

    var hdrQuick: String               // hdr1 | hdr2 | off
        get() = sp.getString("hdrQuick", "hdr2") ?: "hdr2"
        set(v) = sp.edit().putString("hdrQuick", v).apply()

    var awbQuick: String               // auto | incandescent | daylight | cloudy | custom
        get() = sp.getString("awbQuick", "auto") ?: "auto"
        set(v) = sp.edit().putString("awbQuick", v).apply()

    var resQuick: String               // native | up1 | up2
        get() = sp.getString("resQuick", "native") ?: "native"
        set(v) = sp.edit().putString("resQuick", v).apply()

    var colorTransform: Boolean
        get() = sp.getBoolean("colorTransform", true)
        set(v) = sp.edit().putBoolean("colorTransform", v).apply()

    var tuningJson: String
        get() = sp.getString("tuningJson", "") ?: ""
        set(v) = sp.edit().putString("tuningJson", v).apply()
}
