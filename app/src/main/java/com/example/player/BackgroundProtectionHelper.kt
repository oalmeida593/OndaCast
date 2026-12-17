package com.example.player

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import org.json.JSONArray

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

    fun isAutoCoverDownloadEnabled(): Boolean =
        prefs.getBoolean(KEY_AUTO_COVER_DOWNLOAD, true)

    fun setAutoCoverDownloadEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_COVER_DOWNLOAD, enabled).apply()
    }

    fun getAudiobookTargetFolder(): Pair<String, String> =
        prefs.getString(KEY_AUDIOBOOK_TARGET_URI, "").orEmpty() to
            prefs.getString(KEY_AUDIOBOOK_TARGET_NAME, "").orEmpty()

    fun setAudiobookTargetFolder(treeUri: String, displayName: String) {
        prefs.edit()
            .putString(KEY_AUDIOBOOK_TARGET_URI, treeUri)
            .putString(KEY_AUDIOBOOK_TARGET_NAME, displayName)
            .apply()
    }

    fun getPodcastTargetFolder(): Pair<String, String> =
        prefs.getString(KEY_PODCAST_TARGET_URI, "").orEmpty() to
            prefs.getString(KEY_PODCAST_TARGET_NAME, "").orEmpty()

    fun setPodcastTargetFolder(treeUri: String, displayName: String) {
        prefs.edit()
            .putString(KEY_PODCAST_TARGET_URI, treeUri)
            .putString(KEY_PODCAST_TARGET_NAME, displayName)
            .apply()
    }

    fun getMusicTargetFolder(): Pair<String, String> =
        prefs.getString(KEY_MUSIC_TARGET_URI, "").orEmpty() to
            prefs.getString(KEY_MUSIC_TARGET_NAME, "").orEmpty()

    fun setMusicTargetFolder(treeUri: String, displayName: String) {
        prefs.edit()
            .putString(KEY_MUSIC_TARGET_URI, treeUri)
            .putString(KEY_MUSIC_TARGET_NAME, displayName)
            .apply()
    }

    fun getManualTrackCategoryMap(): Map<String, String> {
        val raw = prefs.getStringSet(KEY_MANUAL_TRACK_CATEGORIES, emptySet()).orEmpty()
        if (raw.isEmpty()) return emptyMap()
        val result = HashMap<String, String>(raw.size)
        for (entry in raw) {
            val sep = entry.indexOf('|')
            if (sep > 0 && sep < entry.lastIndex) {
                result[entry.substring(0, sep)] = entry.substring(sep + 1)
            }
        }
        return result
    }

    fun setManualTrackCategory(trackId: String, feedKey: String) {
        val existing = prefs.getStringSet(KEY_MANUAL_TRACK_CATEGORIES, emptySet()).orEmpty()
            .filterNot { it.startsWith("$trackId|") }
            .toMutableSet()
        existing.add("$trackId|$feedKey")
        prefs.edit().putStringSet(KEY_MANUAL_TRACK_CATEGORIES, existing).apply()
    }

    fun getLiveNewsTopic(defaultTopic: String = "Araraquara"): String =
        prefs.getString(KEY_LIVE_NEWS_TOPIC, defaultTopic)?.trim().orEmpty().ifBlank { defaultTopic }

    fun setLiveNewsTopic(topic: String) {
        val cleaned = topic.trim()
        if (cleaned.isNotEmpty()) {
            prefs.edit().putString(KEY_LIVE_NEWS_TOPIC, cleaned).apply()
        }
    }

    fun getSavedLiveNewsTopics(): List<String> {
        val raw = prefs.getString(KEY_LIVE_NEWS_SAVED_TOPICS, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val item = array.optString(i).trim()
                    if (item.isNotEmpty()) add(item)
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun setSavedLiveNewsTopics(topics: List<String>) {
        val array = JSONArray()
        topics.forEach { topic ->
            val cleaned = topic.trim()
            if (cleaned.isNotEmpty()) array.put(cleaned)
        }
        prefs.edit().putString(KEY_LIVE_NEWS_SAVED_TOPICS, array.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "ondacast_behavior_prefs"
        private const val KEY_AUTO_MONITOR_FOLDERS = "auto_monitor_folders_enabled"
        private const val KEY_KEEP_BACKGROUND_SESSION = "keep_background_session_enabled"
        private const val KEY_AUTO_COVER_DOWNLOAD = "auto_cover_download_enabled"
        private const val KEY_AUDIOBOOK_TARGET_URI = "audiobook_target_tree_uri"
        private const val KEY_AUDIOBOOK_TARGET_NAME = "audiobook_target_tree_name"
        private const val KEY_PODCAST_TARGET_URI = "podcast_target_tree_uri"
        private const val KEY_PODCAST_TARGET_NAME = "podcast_target_tree_name"
        private const val KEY_MUSIC_TARGET_URI = "music_target_tree_uri"
        private const val KEY_MUSIC_TARGET_NAME = "music_target_tree_name"
        private const val KEY_MANUAL_TRACK_CATEGORIES = "manual_track_categories"
        private const val KEY_LIVE_NEWS_TOPIC = "live_news_bulletin_topic"
        private const val KEY_LIVE_NEWS_SAVED_TOPICS = "live_news_bulletin_saved_topics"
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
