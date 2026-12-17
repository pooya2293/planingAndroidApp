package com.example.ui.components

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

enum class AmbientSoundKind(val label: String) {
    RAIN("Rain"),
    FOREST("Forest"),
    OCEAN("Ocean"),
    FIRE("Fire"),
    WIND("Wind")
}

/**
 * Lightweight, dependency-free procedural ambient noise player for Focus Mode.
 * Runs safely on device AudioTrack and no-ops cleanly in JVM/Robolectric tests.
 */
class AmbientSoundPlayer {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var playJob: Job? = null
    @Volatile
    private var activeKind: AmbientSoundKind? = null

    fun setSound(kind: AmbientSoundKind?) {
        if (activeKind == kind && playJob?.isActive == true) return
        stop()
        activeKind = kind
        if (kind == null) return

        playJob = scope.launch {
            runCatching {
                val sampleRate = 22_050
                val minBuf = AudioTrack.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(2048)

                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuf)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()

                try {
                    track.play()
                    val buffer = ShortArray(minBuf / 2)
                    var brown = 0f
                    var phase = 0f
                    val rng = Random(kind.ordinal + 17)
                    while (isActive) {
                        for (i in buffer.indices) {
                            val white = rng.nextFloat() * 2f - 1f
                            val sample = when (kind) {
                                AmbientSoundKind.RAIN -> {
                                    brown = brown * 0.88f + white * 0.12f
                                    (white * 0.25f + brown * 0.55f) * 0.22f
                                }
                                AmbientSoundKind.FOREST -> {
                                    brown = brown * 0.94f + white * 0.06f
                                    phase += 0.0008f
                                    val breeze = 0.7f + 0.3f * sin(phase * 2f * PI.toFloat())
                                    brown * breeze * 0.20f
                                }
                                AmbientSoundKind.OCEAN -> {
                                    brown = brown * 0.96f + white * 0.04f
                                    phase += 0.000045f
                                    val swell = 0.45f + 0.55f * ((sin(phase * 2f * PI.toFloat()) + 1f) * 0.5f)
                                    brown * swell * 0.28f
                                }
                                AmbientSoundKind.FIRE -> {
                                    brown = brown * 0.92f + white * 0.08f
                                    val crackle = if (rng.nextFloat() > 0.997f) white * 0.45f else 0f
                                    (brown * 0.55f + crackle) * 0.24f
                                }
                                AmbientSoundKind.WIND -> {
                                    brown = brown * 0.97f + white * 0.03f
                                    phase += 0.00012f
                                    val gust = 0.4f + 0.6f * ((sin(phase * 2f * PI.toFloat()) + 1f) * 0.5f)
                                    brown * gust * 0.26f
                                }
                            }
                            buffer[i] = (sample.coerceIn(-0.9f, 0.9f) * Short.MAX_VALUE).toInt().toShort()
                        }
                        track.write(buffer, 0, buffer.size)
                    }
                } finally {
                    runCatching {
                        track.stop()
                        track.release()
                    }
                }
            }
        }
    }

    fun stop() {
        activeKind = null
        playJob?.cancel()
        playJob = null
    }
}
