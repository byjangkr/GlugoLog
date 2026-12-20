package com.glucolog.app.data.settings

import android.content.Context
import com.glucolog.app.model.DEFAULT_FASTING_THRESHOLD
import com.glucolog.app.model.DEFAULT_ONE_HOUR_THRESHOLD
import com.glucolog.app.model.DEFAULT_TWO_HOUR_THRESHOLD
import com.glucolog.app.model.ThresholdConfig
import com.glucolog.app.model.ThresholdViewMode

interface ThresholdSettingsStore {
    fun load(): ThresholdConfig
    fun save(config: ThresholdConfig)
}

class InMemoryThresholdSettingsStore(
    private var current: ThresholdConfig = ThresholdConfig()
) : ThresholdSettingsStore {
    override fun load(): ThresholdConfig = current
    override fun save(config: ThresholdConfig) {
        current = config
    }
}

class SharedPrefsThresholdSettingsStore(context: Context) : ThresholdSettingsStore {
    private val prefs = context.applicationContext
        .getSharedPreferences("glucolog_threshold_prefs", Context.MODE_PRIVATE)

    override fun load(): ThresholdConfig {
        val oneHour = prefs.getInt(KEY_ONE_HOUR, DEFAULT_ONE_HOUR_THRESHOLD)
        val twoHour = prefs.getInt(KEY_TWO_HOUR, DEFAULT_TWO_HOUR_THRESHOLD)
        val fasting = prefs.getInt(KEY_FASTING, DEFAULT_FASTING_THRESHOLD)
        val modeName = prefs.getString(KEY_MODE, ThresholdViewMode.ONE_HOUR.name)
        val mode = runCatching { ThresholdViewMode.valueOf(modeName ?: "") }
            .getOrDefault(ThresholdViewMode.ONE_HOUR)
        return ThresholdConfig(
            oneHourLimitMgDl = oneHour,
            twoHourLimitMgDl = twoHour,
            fastingLimitMgDl = fasting,
            activeMode = mode
        )
    }

    override fun save(config: ThresholdConfig) {
        prefs.edit()
            .putInt(KEY_ONE_HOUR, config.oneHourLimitMgDl)
            .putInt(KEY_TWO_HOUR, config.twoHourLimitMgDl)
            .putInt(KEY_FASTING, config.fastingLimitMgDl)
            .putString(KEY_MODE, config.activeMode.name)
            .apply()
    }

    private companion object {
        const val KEY_ONE_HOUR = "one_hour_limit"
        const val KEY_TWO_HOUR = "two_hour_limit"
        const val KEY_FASTING = "fasting_limit"
        const val KEY_MODE = "active_mode"
    }
}

