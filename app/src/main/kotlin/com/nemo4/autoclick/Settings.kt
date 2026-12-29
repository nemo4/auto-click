package com.nemo4.autoclick

import android.content.Context
import androidx.core.content.edit
import com.nemo4.autoclick.engine.RunLimits

class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var consented: Boolean
        get() = prefs.getBoolean("consented", false)
        set(value) = prefs.edit { putBoolean("consented", value) }

    var minGapMs: Long
        get() = prefs.getLong("minGapMs", 100).coerceIn(MIN_GAP_MS)
        set(value) = prefs.edit { putLong("minGapMs", value) }

    var maxRunMinutes: Long
        get() = prefs.getLong("maxRunMinutes", 30).coerceIn(MAX_RUN_MINUTES)
        set(value) = prefs.edit { putLong("maxRunMinutes", value) }

    val limits get() = RunLimits(minGapMs, maxRunMinutes * 60_000)

    companion object {
        val MIN_GAP_MS = 50L..10_000L
        val MAX_RUN_MINUTES = 1L..1_440L
    }
}
