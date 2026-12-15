package com.example.player

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings

class AppBehaviorPreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE,
    )

    fun isAutoMonitorFoldersEnabled(): Boolean =
        prefs.getBoolean(KEY_AUTO_MONITOR_FOLDERS, true)

    fun setAutoMonitorFoldersEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_MONITOR_FOLDERS, enabled).apply()
    }

    fun isKeepBackgroundSessionEnabled(): Boolean =
        prefs.getBoolean(KEY_KEEP_BACKGROUND_SESSION, true)

    fun setKeepBackgroundSessionEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_KEEP_BACKGROUND_SESSION, enabled).apply()
    }

    companion object {
        private const val PREFS_NAME = "ondacast_behavior_prefs"
        private const val KEY_AUTO_MONITOR_FOLDERS = "auto_monitor_folders_enabled"
        private const val KEY_KEEP_BACKGROUND_SESSION = "keep_background_session_enabled"
    }
}

object BackgroundProtectionHelper {
    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
        val powerManager = context.getSystemService(PowerManager::class.java) ?: return false
        return powerManager.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun openBatteryOptimizationSettings(context: Context) {
        val packageUri = Uri.fromParts("package", context.packageName, null)
        val candidates = listOf(
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
        )
        for (intent in candidates) {
            try {
                context.startActivity(intent)
                return
            } catch (_: Exception) {
                // Fall back to next settings screen
            }
        }
    }
}
