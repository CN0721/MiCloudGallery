package com.micloud.gallery.data

import android.content.Context

class CredentialStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("micloud_gallery_auth", Context.MODE_PRIVATE)

    fun load(): Credentials? {
        val userId = prefs.getString("userId", null) ?: return null
        val passToken = prefs.getString("passToken", null) ?: return null
        val serviceToken = prefs.getString("serviceToken", null) ?: return null
        if (userId.isBlank() || passToken.isBlank() || serviceToken.isBlank()) return null
        return Credentials(
            userId = userId,
            passToken = passToken,
            serviceToken = serviceToken,
            deviceId = prefs.getString("deviceId", "").orEmpty(),
            fingerprint = prefs.getString("fingerprint", "").orEmpty(),
        )
    }

    @Synchronized
    fun save(c: Credentials) {
        prefs.edit()
            .putString("userId", c.userId)
            .putString("passToken", c.passToken)
            .putString("serviceToken", c.serviceToken)
            .putString("deviceId", c.deviceId)
            .putString("fingerprint", c.fingerprint)
            .apply()
    }

    @Synchronized
    fun clear() {
        prefs.edit().clear().apply()
    }
}
