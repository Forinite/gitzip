package com.example.gitzip

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/** All settings (including the token) live in Keystore-backed encrypted prefs. */
class Prefs(context: Context) {
    private val sp = EncryptedSharedPreferences.create(
        context, "secure_prefs",
        MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )
    val url get() = sp.getString("url", "") ?: ""
    val token get() = sp.getString("token", "") ?: ""
    val name get() = sp.getString("name", "") ?: ""
    val email get() = sp.getString("email", "") ?: ""

    fun save(url: String, token: String, name: String, email: String) {
        sp.edit().putString("url", url).putString("token", token)
            .putString("name", name).putString("email", email).apply()
    }
}
