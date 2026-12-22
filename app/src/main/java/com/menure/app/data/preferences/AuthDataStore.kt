package com.menure.app.data.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.menure.app.domain.model.ServerCredentials
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AuthDataStore @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    private val cryptoManager: CryptoManager,
) {
    @Volatile
    private var cachedCredentials: ServerCredentials? = null

    @Volatile
    private var isCacheInitialized: Boolean = false

    val credentialsFlow: Flow<ServerCredentials?> = dataStore.data.map { prefs ->
        val url = prefs[KEY_SERVER_URL]
        val username = prefs[KEY_USERNAME]
        val encryptedPassword = prefs[KEY_ENCRYPTED_PASSWORD]

        val resolved = if (url.isNullOrBlank() || username.isNullOrBlank() || encryptedPassword.isNullOrBlank()) {
            null
        } else {
            val password = runCatching { cryptoManager.decrypt(encryptedPassword) }.getOrNull()
            if (password == null) null else ServerCredentials(url, username, password)
        }
        cachedCredentials = resolved
        isCacheInitialized = true
        resolved
    }

    fun getCachedCredentials(): ServerCredentials? =
        if (isCacheInitialized) cachedCredentials else null

    suspend fun getCredentials(): ServerCredentials? {
        if (isCacheInitialized) return cachedCredentials
        return credentialsFlow.first()
    }

    suspend fun saveCredentials(credentials: ServerCredentials) {
        val encryptedPassword = cryptoManager.encrypt(credentials.password)
        dataStore.edit { prefs ->
            prefs[KEY_SERVER_URL] = credentials.serverUrl
            prefs[KEY_USERNAME] = credentials.username
            prefs[KEY_ENCRYPTED_PASSWORD] = encryptedPassword
        }
        cachedCredentials = credentials
        isCacheInitialized = true
    }

    suspend fun clearCredentials() {
        cachedCredentials = null
        isCacheInitialized = true
        dataStore.edit { prefs ->
            prefs.remove(KEY_SERVER_URL)
            prefs.remove(KEY_USERNAME)
            prefs.remove(KEY_ENCRYPTED_PASSWORD)
        }
    }

    private companion object {
        val KEY_SERVER_URL = stringPreferencesKey("server_url")
        val KEY_USERNAME = stringPreferencesKey("username")
        val KEY_ENCRYPTED_PASSWORD = stringPreferencesKey("encrypted_password")
    }
}
