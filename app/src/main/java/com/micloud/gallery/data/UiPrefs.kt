package com.micloud.gallery.data

import android.content.Context

class UiPrefs(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("micloud_gallery_prefs", Context.MODE_PRIVATE)

    fun sortBy(): SortBy =
        if (prefs.getString("sortBy", null) == SortBy.ADDED.name) SortBy.ADDED else SortBy.TAKEN

    fun setSortBy(value: SortBy) {
        prefs.edit().putString("sortBy", value.name).apply()
    }

    fun grouped(): Boolean = prefs.getBoolean("grouped", true)

    fun setGrouped(value: Boolean) {
        prefs.edit().putBoolean("grouped", value).apply()
    }

    fun favorites(): Set<String> = prefs.getStringSet("favorites", null)?.toSet() ?: emptySet()

    fun saveFavorites(ids: Set<String>) {
        prefs.edit().putStringSet("favorites", ids).apply()
    }

    fun disclaimerAccepted(): Boolean = prefs.getBoolean("disclaimerAccepted", false)

    fun setDisclaimerAccepted() {
        prefs.edit().putBoolean("disclaimerAccepted", true).apply()
    }

    fun themeMode(): String = prefs.getString("themeMode", "system") ?: "system"

    fun setThemeMode(value: String) {
        prefs.edit().putString("themeMode", value).apply()
    }

    fun cacheThumbnails(): Boolean = prefs.getBoolean("cacheThumbnails", true)

    fun setCacheThumbnails(value: Boolean) {
        prefs.edit().putBoolean("cacheThumbnails", value).apply()
    }

    fun albumLayout(): String = prefs.getString("albumLayout", "list") ?: "list"

    fun setAlbumLayout(value: String) {
        prefs.edit().putString("albumLayout", value).apply()
    }

    fun devUnlocked(): Boolean = prefs.getBoolean("devUnlocked", false)

    fun setDevUnlocked(value: Boolean) {
        prefs.edit().putBoolean("devUnlocked", value).apply()
    }

    fun demoMode(): Boolean = prefs.getBoolean("demoMode", false)

    fun setDemoMode(value: Boolean) {
        prefs.edit().putBoolean("demoMode", value).apply()
    }

    fun openListBaseUrl(): String = prefs.getString("ol_base", "") ?: ""
    fun openListUser(): String = prefs.getString("ol_user", "") ?: ""
    fun openListPass(): String = prefs.getString("ol_pass", "") ?: ""
    fun openListDir(): String = prefs.getString("ol_dir", "/MiCloudGallery") ?: "/MiCloudGallery"

    fun setOpenListConfig(baseUrl: String, user: String, pass: String, dir: String) {
        prefs.edit()
            .putString("ol_base", baseUrl)
            .putString("ol_user", user)
            .putString("ol_pass", pass)
            .putString("ol_dir", dir)
            .apply()
    }

    fun hapticLevel(): String = prefs.getString("hapticLevel", "medium") ?: "medium"

    fun setHapticLevel(value: String) {
        prefs.edit().putString("hapticLevel", value).apply()
    }

    fun updateChannel(): String = prefs.getString("updateChannel", "stable") ?: "stable"

    fun setUpdateChannel(value: String) {
        prefs.edit().putString("updateChannel", value).apply()
    }

    fun showChangelog(): Boolean = prefs.getBoolean("showChangelog", true)

    fun setShowChangelog(value: Boolean) {
        prefs.edit().putBoolean("showChangelog", value).apply()
    }

    fun lastSeenVersionCode(): Int = prefs.getInt("lastSeenVersionCode", 0)

    fun setLastSeenVersionCode(value: Int) {
        prefs.edit().putInt("lastSeenVersionCode", value).apply()
    }

    fun actualSizes(): Map<String, Long> {
        val out = HashMap<String, Long>()
        for ((k, v) in prefs.all) {
            if (k.startsWith("actual_size_") && v is Long && v > 0L) {
                out[k.removePrefix("actual_size_")] = v
            }
        }
        return out
    }

    fun saveActualSize(id: String, size: Long) {
        if (id.isBlank() || size <= 0L) return
        prefs.edit().putLong("actual_size_$id", size).apply()
    }
}
