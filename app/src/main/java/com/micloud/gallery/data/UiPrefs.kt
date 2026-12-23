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
}
