package com.solenne.app

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

private val Context.dataStore by preferencesDataStore(name = "solenne_auth")

data class SavedPairing(
    val host: String,
    val token: String,
    val certFp: String,
)

class AuthStore(private val context: Context) {
    private val keyHost = stringPreferencesKey("host")
    private val keyToken = stringPreferencesKey("token")
    private val keyCertFp = stringPreferencesKey("cert_fp")

    suspend fun load(): SavedPairing? {
        val prefs = context.dataStore.data.first()
        val host = prefs[keyHost] ?: return null
        val token = prefs[keyToken] ?: return null
        val fp = prefs[keyCertFp] ?: return null
        return SavedPairing(host, token, fp)
    }

    suspend fun save(pairing: SavedPairing) {
        context.dataStore.edit {
            it[keyHost] = pairing.host
            it[keyToken] = pairing.token
            it[keyCertFp] = pairing.certFp
        }
    }

    suspend fun updateHost(host: String) {
        context.dataStore.edit { it[keyHost] = host }
    }

    suspend fun clear() {
        context.dataStore.edit { it.clear() }
    }
}