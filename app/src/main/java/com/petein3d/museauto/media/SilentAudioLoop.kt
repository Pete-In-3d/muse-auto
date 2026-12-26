package com.petein3d.museauto.media

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.petein3d.museauto.core.MuseState

/**
 * Keeps the Android Auto media session alive with a zero-amplitude static PCM loop
 * without ever requesting exclusive audio focus, so it will not duck or interrupt
 * Meta Muse's real voice call / SCO audio stream.
 */
class SilentAudioLoop {

    private var track: AudioTrack? = null

    @Synchronized
    fun start() {
        if (track?.playState == AudioTrack.PLAYSTATE_PLAYING) return
        runCatching {
            val sampleRate = 8000
            val frameCount = sampleRate // 1 second of 16-bit mono silence
            val silentBuffer = ByteArray(frameCount * 2)

            val audioTrack = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(silentBuffer.size)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()

            audioTrack.write(silentBuffer, 0, silentBuffer.size)
            audioTrack.setLoopPoints(0, frameCount, -1)
            audioTrack.setVolume(0f)
            audioTrack.play()
            track = audioTrack
        }.onFailure { err ->
            MuseState.log("SilentAudioLoop start skipped: ${err.message}")
        }
    }

    @Synchronized
    fun stop() {
        runCatching {
            track?.pause()
            track?.flush()
            track?.release()
        }
        track = null
    }
}
