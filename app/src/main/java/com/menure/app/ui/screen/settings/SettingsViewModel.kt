package com.menure.app.ui.screen.settings

import android.content.Context
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil3.SingletonImageLoader
import com.menure.app.data.preferences.AudioPreferencesDataStore
import com.menure.app.data.preferences.StreamQuality
import com.menure.app.data.remote.AppReleaseInfo
import com.menure.app.data.remote.AppUpdateCheckResult
import com.menure.app.data.remote.AppUpdateChecker
import com.menure.app.data.remote.DeezerImageProvider
import com.menure.app.data.remote.api.SubsonicApi
import com.menure.app.player.AudioStreamCache
import com.menure.app.ui.components.NavidromePlaceholderInterceptor
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

data class StorageStats(
    val downloadsBytes: Long = 0L,
    val audioCacheBytes: Long = 0L,
    val coverCacheBytes: Long = 0L,
)

sealed interface PingStatus {
    data object Idle : PingStatus
    data object Testing : PingStatus
    data class Success(val latencyMs: Long) : PingStatus
    data class Error(val message: String) : PingStatus
}

sealed interface UpdateStatus {
    data object Idle : UpdateStatus
    data object Checking : UpdateStatus
    data class UpToDate(val currentVersion: String) : UpdateStatus
    data class Available(val release: AppReleaseInfo) : UpdateStatus
    data class Error(val message: String) : UpdateStatus
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val audioPreferences: AudioPreferencesDataStore,
    private val audioStreamCache: AudioStreamCache,
    private val subsonicApi: SubsonicApi,
    private val appUpdateChecker: AppUpdateChecker,
    private val deezerImageProvider: DeezerImageProvider,
    private val placeholderInterceptor: NavidromePlaceholderInterceptor,
) : ViewModel() {

    val wifiQuality: StateFlow<StreamQuality> = audioPreferences.wifiQualityFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StreamQuality.ORIGINAL)

    val mobileQuality: StateFlow<StreamQuality> = audioPreferences.mobileQualityFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StreamQuality.OPUS_192)

    val prefetchEnabled: StateFlow<Boolean> = audioPreferences.prefetchEnabledFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    private val _storageStats = MutableStateFlow(StorageStats())
    val storageStats: StateFlow<StorageStats> = _storageStats.asStateFlow()

    private val _pingStatus = MutableStateFlow<PingStatus>(PingStatus.Idle)
    val pingStatus: StateFlow<PingStatus> = _pingStatus.asStateFlow()

    private val _pingCooldownSeconds = MutableStateFlow(0)
    val pingCooldownSeconds: StateFlow<Int> = _pingCooldownSeconds.asStateFlow()

    private val _updateStatus = MutableStateFlow<UpdateStatus>(UpdateStatus.Idle)
    val updateStatus: StateFlow<UpdateStatus> = _updateStatus.asStateFlow()

    init {
        refreshStorageStats()
    }

    fun setWifiQuality(quality: StreamQuality) {
        viewModelScope.launch { audioPreferences.setWifiQuality(quality) }
    }

    fun setMobileQuality(quality: StreamQuality) {
        viewModelScope.launch { audioPreferences.setMobileQuality(quality) }
    }

    fun setPrefetchEnabled(enabled: Boolean) {
        viewModelScope.launch { audioPreferences.setPrefetchEnabled(enabled) }
    }

    fun testConnection() {
        if (_pingStatus.value is PingStatus.Testing || _pingCooldownSeconds.value > 0) {
            return
        }
        viewModelScope.launch {
            _pingStatus.value = PingStatus.Testing
            val start = SystemClock.elapsedRealtime()
            val result = withContext(Dispatchers.IO) {
                try {
                    Result.success(subsonicApi.ping().response)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Result.failure(e)
                }
            }
            val elapsed = (SystemClock.elapsedRealtime() - start).coerceAtLeast(1L)
            result.onSuccess { body ->
                if (body.isOk) {
                    _pingStatus.value = PingStatus.Success(elapsed)
                } else {
                    _pingStatus.value = PingStatus.Error(body.error?.message ?: "Erreur serveur")
                }
            }.onFailure { err ->
                _pingStatus.value = PingStatus.Error(err.localizedMessage ?: "Serveur injoignable")
            }
            for (sec in PING_COOLDOWN_SECONDS downTo 1) {
                _pingCooldownSeconds.value = sec
                delay(1_000L)
            }
            _pingCooldownSeconds.value = 0
        }
    }

    fun checkForUpdates() {
        if (_updateStatus.value is UpdateStatus.Checking) return
        viewModelScope.launch {
            _updateStatus.value = UpdateStatus.Checking
            _updateStatus.value = when (val res = appUpdateChecker.checkForUpdates()) {
                is AppUpdateCheckResult.UpToDate -> UpdateStatus.UpToDate(res.currentVersion)
                is AppUpdateCheckResult.UpdateAvailable -> UpdateStatus.Available(res.release)
                is AppUpdateCheckResult.Error -> UpdateStatus.Error(res.message)
            }
        }
    }

    fun dismissUpdateDialog() {
        if (_updateStatus.value is UpdateStatus.Available) {
            _updateStatus.value = UpdateStatus.Idle
        }
    }

    fun clearAudioCache() {
        viewModelScope.launch {
            audioStreamCache.clearCache()
            refreshStorageStats()
        }
    }

    fun clearCoverCache() {
        viewModelScope.launch {
            deezerImageProvider.clear()
            placeholderInterceptor.clear()
            withContext(Dispatchers.IO) {
                runCatching {
                    val loader = SingletonImageLoader.get(context)
                    loader.memoryCache?.clear()
                    loader.diskCache?.clear()
                }
            }
            refreshStorageStats()
        }
    }

    fun refreshStorageStats() {
        viewModelScope.launch {
            val stats = withContext(Dispatchers.IO) {
                StorageStats(
                    downloadsBytes = dirSizeBytes(File(context.filesDir, "downloads")),
                    audioCacheBytes = dirSizeBytes(File(context.cacheDir, "audio_stream_cache")),
                    coverCacheBytes = dirSizeBytes(File(context.cacheDir, "cover_art_cache")),
                )
            }
            _storageStats.update { stats }
        }
    }

    private fun dirSizeBytes(dir: File): Long {
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    private companion object {
        const val PING_COOLDOWN_SECONDS = 5
    }
}
