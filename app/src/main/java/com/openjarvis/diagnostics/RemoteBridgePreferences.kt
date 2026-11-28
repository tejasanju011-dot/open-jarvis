package com.openjarvis.diagnostics

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

data class RemoteBridgeConfig(val url: String, val token: String)

object RemoteBridgePreferences {
    private fun prefs(context: Context) = EncryptedSharedPreferences.create(
        context,
        "jarvis_remote_bridge",
        MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    fun load(context: Context): RemoteBridgeConfig {
        val p = prefs(context)
        return RemoteBridgeConfig(
            p.getString("url", "") ?: "",
            p.getString("token", "") ?: ""
        )
    }

    fun save(context: Context, url: String, token: String) {
        prefs(context).edit().putString("url", url.trim()).putString("token", token).apply()
    }
}
