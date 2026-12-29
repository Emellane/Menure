package com.menure.app.data.preferences

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

enum class ReplayGainMode(val label: String) {
    OFF("Désactivé"),
    TRACK("Piste"),
    ALBUM("Album"),
}

enum class StreamQuality(
    val label: String,
    val format: String?,
    val maxBitRate: Int?,
) {
    ORIGINAL("Original", null, null),
    OPUS_128("Opus 128", "opus", 128),
    OPUS_192("Opus 192", "opus", 192),
    MP3_192("MP3 192", "mp3", 192),
    MP3_320("MP3 320", "mp3", 320),
}

@Singleton
class AudioPreferencesDataStore @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    @Volatile
    var currentWifiQuality: StreamQuality = StreamQuality.ORIGINAL
        private set

    @Volatile
    var currentMobileQuality: StreamQuality = StreamQuality.OPUS_192
        private set

    @Volatile
    var currentPrefetchEnabled: Boolean = true
        private set

    @Volatile
    var currentSkipSilenceEnabled: Boolean = false
        private set

    fun resolveActiveQuality(context: Context): StreamQuality {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
        val isWifiOrEthernet = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true ||
            caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true
        return if (isWifiOrEthernet) currentWifiQuality else currentMobileQuality
    }

    suspend fun resolveActiveQualityFresh(context: Context): StreamQuality {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
        val isWifiOrEthernet = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true ||
            caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true
        return if (isWifiOrEthernet) wifiQualityFlow.first() else mobileQualityFlow.first()
    }

    val replayGainModeFlow: Flow<ReplayGainMode> = dataStore.data.map { prefs ->
        val raw = prefs[KEY_REPLAY_GAIN_MODE]
        runCatching { ReplayGainMode.valueOf(raw.orEmpty()) }.getOrDefault(ReplayGainMode.TRACK)
    }

    val equalizerEnabledFlow: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[KEY_EQ_ENABLED] ?: false
    }

    val wifiQualityFlow: Flow<StreamQuality> = dataStore.data.map { prefs ->
        val raw = prefs[KEY_WIFI_QUALITY]
        val resolved = runCatching { StreamQuality.valueOf(raw.orEmpty()) }.getOrDefault(StreamQuality.ORIGINAL)
        currentWifiQuality = resolved
        resolved
    }

    val mobileQualityFlow: Flow<StreamQuality> = dataStore.data.map { prefs ->
        val raw = prefs[KEY_MOBILE_QUALITY]
        val resolved = runCatching { StreamQuality.valueOf(raw.orEmpty()) }.getOrDefault(StreamQuality.OPUS_192)
        currentMobileQuality = resolved
        resolved
    }

    val prefetchEnabledFlow: Flow<Boolean> = dataStore.data.map { prefs ->
        val resolved = prefs[KEY_PREFETCH_ENABLED] ?: true
        currentPrefetchEnabled = resolved
        resolved
    }

    val skipSilenceFlow: Flow<Boolean> = dataStore.data.map { prefs ->
        val resolved = prefs[KEY_SKIP_SILENCE] ?: false
        currentSkipSilenceEnabled = resolved
        resolved
    }

    val eqPresetFlow: Flow<Int?> = dataStore.data.map { prefs ->
        prefs[KEY_EQ_PRESET]?.takeIf { it >= 0 }
    }

    val eqBandLevelsFlow: Flow<Map<Short, Short>> = dataStore.data.map { prefs ->
        val raw = prefs[KEY_EQ_BANDS].orEmpty()
        if (raw.isBlank()) {
            emptyMap()
        } else {
            raw.split(",").mapNotNull { entry ->
                val parts = entry.split(":")
                if (parts.size == 2) {
                    val idx = parts[0].toShortOrNull()
                    val level = parts[1].toShortOrNull()
                    if (idx != null && level != null) idx to level else null
                } else {
                    null
                }
            }.toMap()
        }
    }

    val bassBoostStrengthFlow: Flow<Int> = dataStore.data.map { prefs ->
        (prefs[KEY_BASS_BOOST] ?: 0).coerceIn(0, 1000)
    }

    suspend fun setReplayGainMode(mode: ReplayGainMode) {
        dataStore.edit { prefs ->
            prefs[KEY_REPLAY_GAIN_MODE] = mode.name
        }
    }

    suspend fun setEqualizerEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_EQ_ENABLED] = enabled
        }
    }

    suspend fun setWifiQuality(quality: StreamQuality) {
        currentWifiQuality = quality
        dataStore.edit { prefs ->
            prefs[KEY_WIFI_QUALITY] = quality.name
        }
    }

    suspend fun setMobileQuality(quality: StreamQuality) {
        currentMobileQuality = quality
        dataStore.edit { prefs ->
            prefs[KEY_MOBILE_QUALITY] = quality.name
        }
    }

    suspend fun setPrefetchEnabled(enabled: Boolean) {
        currentPrefetchEnabled = enabled
        dataStore.edit { prefs ->
            prefs[KEY_PREFETCH_ENABLED] = enabled
        }
    }

    suspend fun setSkipSilenceEnabled(enabled: Boolean) {
        currentSkipSilenceEnabled = enabled
        dataStore.edit { prefs ->
            prefs[KEY_SKIP_SILENCE] = enabled
        }
    }

    suspend fun setEqPreset(presetIndex: Int?) {
        dataStore.edit { prefs ->
            if (presetIndex == null) {
                prefs.remove(KEY_EQ_PRESET)
            } else {
                prefs[KEY_EQ_PRESET] = presetIndex
            }
        }
    }

    suspend fun setEqBandLevels(levels: Map<Short, Short>) {
        val serialized = levels.entries.joinToString(",") { "${it.key}:${it.value}" }
        dataStore.edit { prefs ->
            prefs[KEY_EQ_BANDS] = serialized
        }
    }

    suspend fun setBassBoostStrength(strength: Int) {
        dataStore.edit { prefs ->
            prefs[KEY_BASS_BOOST] = strength.coerceIn(0, 1000)
        }
    }

    private companion object {
        val KEY_REPLAY_GAIN_MODE = stringPreferencesKey("replay_gain_mode")
        val KEY_EQ_ENABLED = booleanPreferencesKey("eq_enabled")
        val KEY_EQ_PRESET = intPreferencesKey("eq_preset_index")
        val KEY_EQ_BANDS = stringPreferencesKey("eq_band_levels")
        val KEY_BASS_BOOST = intPreferencesKey("eq_bass_boost_strength")
        val KEY_WIFI_QUALITY = stringPreferencesKey("wifi_stream_quality")
        val KEY_MOBILE_QUALITY = stringPreferencesKey("mobile_stream_quality")
        val KEY_PREFETCH_ENABLED = booleanPreferencesKey("prefetch_next_track")
        val KEY_SKIP_SILENCE = booleanPreferencesKey("skip_silence_enabled")
    }
}
