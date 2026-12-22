package id.botolarus.app.data

import android.content.Context
import id.botolarus.app.BuildConfig
import id.botolarus.app.core.AppSettings
import id.botolarus.app.core.Corridors
import id.botolarus.app.core.Protocol

class SettingsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun load(): AppSettings {
        val origin = prefs.getString(KEY_ORIGIN, "kep-seribu").orEmpty().takeIf { Corridors.isValid(it) } ?: "kep-seribu"
        val current = prefs.getString(KEY_CURRENT, "kep-seribu").orEmpty().takeIf { Corridors.isValid(it) } ?: "kep-seribu"
        return AppSettings(
            serverUrl = prefs.getString(KEY_SERVER_URL, BuildConfig.DEFAULT_SERVER_URL)?.trim().orEmpty()
                .ifBlank { BuildConfig.DEFAULT_SERVER_URL },
            storageQuotaMb = prefs.getInt(KEY_QUOTA_MB, 50).coerceIn(10, 200),
            minBatteryPct = prefs.getInt(KEY_MIN_BATTERY, 20).coerceIn(10, 50),
            allowCellular = prefs.getBoolean(KEY_ALLOW_CELLULAR, false),
            ttlDays = prefs.getInt(KEY_TTL_DAYS, Protocol.DEFAULT_TTL_DAYS).coerceIn(7, Protocol.MAX_TTL_DAYS),
            originCorridor = origin,
            currentCorridor = current,
        )
    }

    fun save(settings: AppSettings) {
        prefs.edit()
            .putString(KEY_SERVER_URL, settings.serverUrl.trim().trimEnd('/'))
            .putInt(KEY_QUOTA_MB, settings.storageQuotaMb.coerceIn(10, 200))
            .putInt(KEY_MIN_BATTERY, settings.minBatteryPct.coerceIn(10, 50))
            .putBoolean(KEY_ALLOW_CELLULAR, settings.allowCellular)
            .putInt(KEY_TTL_DAYS, settings.ttlDays.coerceIn(7, Protocol.MAX_TTL_DAYS))
            .putString(KEY_ORIGIN, settings.originCorridor.takeIf { Corridors.isValid(it) } ?: "kep-seribu")
            .putString(KEY_CURRENT, settings.currentCorridor.takeIf { Corridors.isValid(it) } ?: "kep-seribu")
            .apply()
    }

    companion object {
        private const val KEY_SERVER_URL = "server_url"
        private const val KEY_QUOTA_MB = "storage_quota_mb"
        private const val KEY_MIN_BATTERY = "min_battery_pct"
        private const val KEY_ALLOW_CELLULAR = "allow_cellular"
        private const val KEY_TTL_DAYS = "ttl_days"
        private const val KEY_ORIGIN = "origin_corridor"
        private const val KEY_CURRENT = "current_corridor"
    }
}
