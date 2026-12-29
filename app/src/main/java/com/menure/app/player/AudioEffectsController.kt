package com.menure.app.player

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import com.menure.app.data.preferences.AudioPreferencesDataStore
import com.menure.app.data.preferences.ReplayGainMode
import com.menure.app.domain.model.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.pow
import kotlin.math.roundToInt

data class EqBand(
    val index: Short,
    val centerFreqHz: Int,
    val levelMb: Short,
)

data class EqualizerState(
    val isAvailable: Boolean = false,
    val enabled: Boolean = false,
    val minLevelMb: Short = -1500,
    val maxLevelMb: Short = 1500,
    val bands: List<EqBand> = emptyList(),
    val presets: List<String> = emptyList(),
    val currentPreset: Int? = null,
    val bassBoostSupported: Boolean = false,
    val bassBoostStrength: Int = 0, // 0..1000
)

@Singleton
class AudioEffectsController @Inject constructor(
    private val audioPreferences: AudioPreferencesDataStore,
) {
    private val persistScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val attachMutex = Mutex()
    private val effectLock = Any()
    private val requestedSessionId = AtomicInteger(0)

    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var currentSessionId: Int = 0

    private val _eqState = MutableStateFlow(EqualizerState())
    val eqState: StateFlow<EqualizerState> = _eqState.asStateFlow()

    suspend fun attachToAudioSession(audioSessionId: Int) {
        if (audioSessionId <= 0) return
        requestedSessionId.set(audioSessionId)
        attachMutex.withLock {
            if (requestedSessionId.get() != audioSessionId) return
            synchronized(effectLock) {
                if (audioSessionId == currentSessionId && equalizer != null) return
            }

            val eqEnabled = audioPreferences.equalizerEnabledFlow.first()
            val savedPreset = audioPreferences.eqPresetFlow.first()
            val savedBands = audioPreferences.eqBandLevelsFlow.first()
            val savedBass = audioPreferences.bassBoostStrengthFlow.first()

            synchronized(effectLock) {
                if (requestedSessionId.get() != audioSessionId) return
                releaseInternal()

                var attachedEq: Equalizer? = null
                runCatching {
                    val eq = Equalizer(1, audioSessionId)
                    val range = eq.bandLevelRange
                    val minMb = range.getOrElse(0) { -1500 }
                    val maxMb = range.getOrElse(1) { 1500 }

                    if (savedPreset != null && savedPreset in 0 until eq.numberOfPresets) {
                        runCatching { eq.usePreset(savedPreset.toShort()) }
                    } else if (savedBands.isNotEmpty()) {
                        for (i in 0 until eq.numberOfBands) {
                            val idx = i.toShort()
                            savedBands[idx]?.let { lvl ->
                                runCatching { eq.setBandLevel(idx, lvl.coerceIn(minMb, maxMb)) }
                            }
                        }
                    }
                    eq.enabled = eqEnabled
                    attachedEq = eq
                    equalizer = eq

                    val bb = runCatching {
                        BassBoost(1, audioSessionId).apply {
                            if (strengthSupported) {
                                setStrength(savedBass.coerceIn(0, 1000).toShort())
                            }
                            enabled = eqEnabled && savedBass > 0
                        }
                    }.getOrNull()
                    bassBoost = bb

                    refreshEqState(
                        eq = eq,
                        currentPresetOverride = if (savedPreset != null && savedPreset in 0 until eq.numberOfPresets) {
                            savedPreset
                        } else {
                            null
                        },
                    )
                }

                runCatching {
                    loudnessEnhancer = LoudnessEnhancer(audioSessionId)
                }

                if (attachedEq != null) {
                    currentSessionId = audioSessionId
                }
            }
        }
    }

    fun setEqualizerEnabled(enabled: Boolean) {
        equalizer?.let { eq ->
            runCatching {
                eq.enabled = enabled
                bassBoost?.let { bb ->
                    runCatching { bb.enabled = enabled && _eqState.value.bassBoostStrength > 0 }
                }
                refreshEqState(eq, currentPresetOverride = _eqState.value.currentPreset)
            }
        }
        _eqState.update { it.copy(enabled = enabled) }
        persistScope.launch {
            audioPreferences.setEqualizerEnabled(enabled)
        }
    }

    fun setBandLevel(bandIndex: Short, levelMb: Short) {
        equalizer?.let { eq ->
            runCatching {
                if (!eq.enabled) {
                    eq.enabled = true
                    persistScope.launch { audioPreferences.setEqualizerEnabled(true) }
                }
                val range = eq.bandLevelRange
                val clamped = levelMb.coerceIn(range.getOrElse(0) { -1500 }, range.getOrElse(1) { 1500 })
                eq.setBandLevel(bandIndex, clamped)
                _eqState.update { state ->
                    state.copy(
                        enabled = true,
                        currentPreset = null,
                        bands = state.bands.map { band ->
                            if (band.index == bandIndex) band.copy(levelMb = clamped) else band
                        },
                    )
                }
                val bandMap = _eqState.value.bands.associate { it.index to it.levelMb }
                persistScope.launch {
                    audioPreferences.setEqPreset(null)
                    audioPreferences.setEqBandLevels(bandMap)
                }
            }
        }
    }

    fun usePreset(presetIndex: Short) {
        equalizer?.let { eq ->
            runCatching {
                if (!eq.enabled) {
                    eq.enabled = true
                    persistScope.launch { audioPreferences.setEqualizerEnabled(true) }
                }
                eq.usePreset(presetIndex)
                refreshEqState(eq, currentPresetOverride = presetIndex.toInt())
                val bandMap = _eqState.value.bands.associate { it.index to it.levelMb }
                persistScope.launch {
                    audioPreferences.setEqPreset(presetIndex.toInt())
                    audioPreferences.setEqBandLevels(bandMap)
                }
            }
        }
    }

    fun setBassBoostStrength(strength: Int) {
        val clamped = strength.coerceIn(0, 1000)
        bassBoost?.let { bb ->
            runCatching {
                if (bb.strengthSupported) {
                    bb.setStrength(clamped.toShort())
                }
                if (clamped > 0 && equalizer?.enabled == false) {
                    equalizer?.enabled = true
                    persistScope.launch { audioPreferences.setEqualizerEnabled(true) }
                }
                bb.enabled = (equalizer?.enabled == true) && clamped > 0
            }
        }
        _eqState.update {
            it.copy(
                enabled = if (clamped > 0) true else it.enabled,
                bassBoostStrength = clamped,
            )
        }
        persistScope.launch {
            audioPreferences.setBassBoostStrength(clamped)
        }
    }

    fun resetFlat() {
        equalizer?.let { eq ->
            runCatching {
                for (i in 0 until eq.numberOfBands) {
                    eq.setBandLevel(i.toShort(), 0)
                }
                bassBoost?.let { bb ->
                    if (bb.strengthSupported) bb.setStrength(0)
                    bb.enabled = false
                }
                refreshEqState(eq, currentPresetOverride = null)
                val bandMap = _eqState.value.bands.associate { it.index to 0.toShort() }
                persistScope.launch {
                    audioPreferences.setEqPreset(null)
                    audioPreferences.setEqBandLevels(bandMap)
                    audioPreferences.setBassBoostStrength(0)
                }
            }
        }
    }

    /**
     * Returns linear player volume (0f..1f) for negative ReplayGain and applies
     * LoudnessEnhancer for positive ReplayGain.
     */
    fun applyReplayGain(track: Track?, mode: ReplayGainMode): Float {
        val gainDb = when (mode) {
            ReplayGainMode.OFF -> 0f
            ReplayGainMode.TRACK -> track?.replayGainTrackDb ?: track?.replayGainAlbumDb ?: 0f
            ReplayGainMode.ALBUM -> track?.replayGainAlbumDb ?: track?.replayGainTrackDb ?: 0f
        }

        synchronized(effectLock) {
            return if (gainDb >= 0f) {
                runCatching {
                    loudnessEnhancer?.apply {
                        setTargetGain((gainDb * 100f).roundToInt().coerceAtMost(1200))
                        enabled = gainDb > 0.05f
                    }
                }
                1.0f
            } else {
                runCatching { loudnessEnhancer?.enabled = false }
                10f.pow(gainDb / 20f).coerceIn(0.05f, 1.0f)
            }
        }
    }

    fun release() {
        requestedSessionId.set(0)
        synchronized(effectLock) {
            releaseInternal()
        }
    }

    private fun releaseInternal() {
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        runCatching { loudnessEnhancer?.release() }
        equalizer = null
        bassBoost = null
        loudnessEnhancer = null
        currentSessionId = 0
        _eqState.value = EqualizerState()
    }

    private fun refreshEqState(
        eq: Equalizer,
        currentPresetOverride: Int? = runCatching { eq.currentPreset.toInt() }.getOrNull(),
    ) {
        val range = eq.bandLevelRange
        val minMb = range.getOrElse(0) { -1500 }
        val maxMb = range.getOrElse(1) { 1500 }
        val bands = (0 until eq.numberOfBands).map { i ->
            val idx = i.toShort()
            EqBand(
                index = idx,
                centerFreqHz = eq.getCenterFreq(idx) / 1000,
                levelMb = eq.getBandLevel(idx),
            )
        }
        val presets = (0 until eq.numberOfPresets).map { i ->
            eq.getPresetName(i.toShort())
        }
        val bb = bassBoost
        val bbSupported = runCatching { bb?.strengthSupported == true }.getOrDefault(false)
        val bbStrength = runCatching { bb?.roundedStrength?.toInt() ?: 0 }.getOrDefault(0)

        _eqState.value = EqualizerState(
            isAvailable = true,
            enabled = eq.enabled,
            minLevelMb = minMb,
            maxLevelMb = maxMb,
            bands = bands,
            presets = presets,
            currentPreset = currentPresetOverride,
            bassBoostSupported = bbSupported,
            bassBoostStrength = bbStrength,
        )
    }
}
