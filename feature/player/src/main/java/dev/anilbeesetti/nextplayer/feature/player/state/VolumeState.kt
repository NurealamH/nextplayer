package dev.anilbeesetti.nextplayer.feature.player.state

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.DisposableEffectResult
import androidx.compose.runtime.DisposableEffectScope
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat.getSystemService
import androidx.media3.common.Player
import androidx.media3.common.listen
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import dev.anilbeesetti.nextplayer.feature.player.service.getIsLoudnessGainSupported
import dev.anilbeesetti.nextplayer.feature.player.service.getLoudnessGain
import dev.anilbeesetti.nextplayer.feature.player.service.setLoudnessGain
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@OptIn(UnstableApi::class)
@Composable
fun rememberVolumeState(
    player: Player?,
    showVolumePanelIfHeadsetIsOn: Boolean,
    enableVolumeBoost: Boolean = true,
): VolumeState {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val volumeState = remember(
        player,
        showVolumePanelIfHeadsetIsOn,
        enableVolumeBoost,
    ) {
        VolumeState(
            player = player,
            context = context,
            showVolumePanelIfHeadsetIsOn = showVolumePanelIfHeadsetIsOn,
            enableVolumeBoost = enableVolumeBoost,
            scope = scope,
        )
    }
    LaunchedEffect(
        key1 = player,
        key2 = enableVolumeBoost,
    ) { volumeState.initialize() }
    DisposableEffect(key1 = context) { volumeState.handleLifecycle(disposableEffectScope = this) }
    return volumeState
}

@Stable
class VolumeState(
    private val player: Player?,
    private val context: Context,
    private val showVolumePanelIfHeadsetIsOn: Boolean,
    private val scope: CoroutineScope,
    private val enableVolumeBoost: Boolean = true,
) {
    private val audioManager = getSystemService(
        context,
        AudioManager::class.java,
    )!!

    private val systemMaxVolume: Int =
        audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)

    private var isLoudnessGainSupported: Boolean by mutableStateOf(value = false)

    val isBoostEnabled: Boolean
        get() = enableVolumeBoost && isLoudnessGainSupported

    val maxVolume: Int
        get() = if (isBoostEnabled) systemMaxVolume * 2 else systemMaxVolume

    val maxVolumePercentage: Int
        get() = if (isBoostEnabled) {
            MAX_VOLUME_PERCENTAGE_BOOST
        } else {
            MAX_VOLUME_PERCENTAGE_NORMAL
        }

    var currentVolume: Int by mutableIntStateOf(audioManager.currentStreamVolume)
        private set

    var volumePercentage: Int by mutableIntStateOf(value = calculateVolumePercentage(currentVolume))
        private set

    fun syncWithSystem() {
        if (currentVolume > systemMaxVolume &&
            volumePercentage > MAX_VOLUME_PERCENTAGE_NORMAL
        ) {
            return
        }
        val systemVolume = audioManager.currentStreamVolume
        if (systemVolume != currentVolume) {
            currentVolume = systemVolume
            volumePercentage = calculateVolumePercentage(systemVolume)
        }
    }

    fun updateVolumePercentage(percentage: Int) {
        val clampedPercentage = percentage.coerceIn(
            minimumValue = 0,
            maximumValue = maxVolumePercentage,
        )
        volumePercentage = clampedPercentage

        if (clampedPercentage <= MAX_VOLUME_PERCENTAGE_NORMAL) {
            val targetSystemVolume =
                ((clampedPercentage / MAX_VOLUME_PERCENTAGE_NORMAL.toFloat()) * systemMaxVolume)
                    .roundToInt()
                    .coerceIn(
                        0,
                        systemMaxVolume,
                    )
            currentVolume = targetSystemVolume
            setSystemVolume(
                volume = targetSystemVolume,
                showVolumePanel = false,
            )
            applyGainMillibels(gainMillibels = 0)
        } else {
            val boostFraction =
                (clampedPercentage - MAX_VOLUME_PERCENTAGE_NORMAL) /
                    MAX_VOLUME_PERCENTAGE_NORMAL.toFloat()
            val boostSteps = (boostFraction * systemMaxVolume).roundToInt()
            currentVolume = (systemMaxVolume + boostSteps).coerceAtMost(maxVolume)
            setSystemVolume(
                volume = systemMaxVolume,
                showVolumePanel = false,
            )
            applyGainMillibels(gainMillibels = (boostFraction * MAX_BOOST_GAIN_MB).roundToInt())
        }
    }

    fun increaseVolume(showVolumePanel: Boolean = false) {
        setVolume(
            volume = currentVolume + 1,
            showVolumePanel = showVolumePanel,
        )
    }

    fun decreaseVolume(showVolumePanel: Boolean = false) {
        setVolume(
            volume = currentVolume - 1,
            showVolumePanel = showVolumePanel,
        )
    }

    fun handleLifecycle(disposableEffectScope: DisposableEffectScope): DisposableEffectResult =
        with(receiver = disposableEffectScope) {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    if (intent.action == VOLUME_CHANGED_ACTION) {
                        if (volumePercentage <= MAX_VOLUME_PERCENTAGE_NORMAL) {
                            val systemVolume = audioManager.currentStreamVolume
                            currentVolume = systemVolume
                            volumePercentage = calculateVolumePercentage(systemVolume)
                        }
                    }
                }
            }

            context.registerReceiver(
                receiver,
                IntentFilter(VOLUME_CHANGED_ACTION),
            )

            onDispose { context.unregisterReceiver(receiver) }
        }

    suspend fun initialize() {
        val player = player as? MediaController ?: return
        isLoudnessGainSupported = enableVolumeBoost && player.getIsLoudnessGainSupported()
        val loudnessGain = player.getLoudnessGain()
        val systemVolume = audioManager.currentStreamVolume

        if (!isBoostEnabled) {
            currentVolume = systemVolume
            volumePercentage = calculateVolumePercentage(systemVolume)
            if (loudnessGain > 0) {
                runCatching { player.setLoudnessGain(gain = 0) }
            }
        } else if (loudnessGain > 0) {
            if (systemVolume < systemMaxVolume) {
                currentVolume = systemVolume
                volumePercentage = calculateVolumePercentage(systemVolume)
                runCatching { player.setLoudnessGain(gain = 0) }
            } else {
                val boostPct =
                    ((loudnessGain.toFloat() / MAX_BOOST_GAIN_MB) * MAX_VOLUME_PERCENTAGE_NORMAL)
                        .roundToInt()
                        .coerceIn(
                            0,
                            MAX_VOLUME_PERCENTAGE_NORMAL,
                        )
                val boostSteps = (
                    (boostPct / MAX_VOLUME_PERCENTAGE_NORMAL.toFloat()) *
                        systemMaxVolume
                    )
                    .roundToInt()
                currentVolume = systemMaxVolume + boostSteps
                volumePercentage = MAX_VOLUME_PERCENTAGE_NORMAL + boostPct
            }
        } else {
            currentVolume = systemVolume
            volumePercentage = calculateVolumePercentage(systemVolume)
        }

        player.listen { events ->
            if (events.contains(Player.EVENT_AUDIO_SESSION_ID)) {
                scope.launch {
                    isLoudnessGainSupported =
                        enableVolumeBoost && player.getIsLoudnessGainSupported()
                }
            }
        }
    }

    private fun setVolume(volume: Int, showVolumePanel: Boolean = false) {
        val clampedVolume = volume.coerceIn(
            minimumValue = 0,
            maximumValue = maxVolume,
        )
        currentVolume = clampedVolume
        volumePercentage = calculateVolumePercentage(clampedVolume)

        if (clampedVolume <= systemMaxVolume) {
            setSystemVolume(
                volume = clampedVolume,
                showVolumePanel = showVolumePanel,
            )
            applyGainMillibels(gainMillibels = 0)
        } else {
            setSystemVolume(
                volume = systemMaxVolume,
                showVolumePanel = showVolumePanel,
            )
            val boostFraction =
                (clampedVolume - systemMaxVolume).toFloat() / systemMaxVolume.toFloat()
            applyGainMillibels(gainMillibels = (boostFraction * MAX_BOOST_GAIN_MB).roundToInt())
        }
    }

    private fun setSystemVolume(volume: Int, showVolumePanel: Boolean) {
        val shouldShowUi =
            showVolumePanel || (showVolumePanelIfHeadsetIsOn && audioManager.isHeadsetOn)
        audioManager.setStreamVolume(
            AudioManager.STREAM_MUSIC,
            volume.coerceIn(
                minimumValue = 0,
                maximumValue = systemMaxVolume,
            ),
            if (shouldShowUi) AudioManager.FLAG_SHOW_UI else 0,
        )
    }

    private fun applyGainMillibels(gainMillibels: Int) {
        val player = player as? MediaController ?: return
        val clampedGain = gainMillibels.coerceIn(
            0,
            MAX_BOOST_GAIN_MB,
        )
        try {
            player.setLoudnessGain(gain = clampedGain)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun calculateVolumePercentage(volume: Int): Int =
        ((volume.toFloat() / systemMaxVolume) * MAX_VOLUME_PERCENTAGE_NORMAL)
            .roundToInt()
            .coerceIn(
                0,
                maxVolumePercentage,
            )

    private val AudioManager.currentStreamVolume: Int
        get() = getStreamVolume(AudioManager.STREAM_MUSIC)

    private val AudioManager.isHeadsetOn: Boolean
        get() = getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { device ->
            device.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                device.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                device.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                device.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                (
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                        device.type == AudioDeviceInfo.TYPE_USB_HEADSET
                    )
        }

    companion object {
        private const val VOLUME_CHANGED_ACTION = "android.media.VOLUME_CHANGED_ACTION"
        private const val MAX_VOLUME_PERCENTAGE_NORMAL = 100
        private const val MAX_VOLUME_PERCENTAGE_BOOST = 200
        private const val MAX_BOOST_GAIN_MB = 2000
    }
}
