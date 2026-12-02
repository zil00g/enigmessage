/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.enigmessage.Sonidos
import kotlin.concurrent.thread

// La vibración y los sonidos de Sonidos
object Avisos {
    fun campana(c: Context) {
        vibra(c, longArrayOf(0, 90, 50, 90, 50, 90, 50, 160))
        suena(Sonidos.campana)
    }

    fun nuevo(c: Context) {
        suena(Sonidos.dindon)
    }

    private fun vibra(c: Context, patron: LongArray) {
        val v = if (Build.VERSION.SDK_INT >= 31) c.getSystemService(VibratorManager::class.java)?.defaultVibrator
        else @Suppress("DEPRECATION") c.getSystemService(Vibrator::class.java)
        v?.vibrate(VibrationEffect.createWaveform(patron, -1))
    }

    private fun suena(pcm: ShortArray) {
        thread(name = "sonido") {
            runCatching {
                val t = AudioTrack.Builder()
                    .setAudioAttributes(AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_COMMUNICATION_INSTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                    .setAudioFormat(AudioFormat.Builder().setSampleRate(Sonidos.HZ)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(pcm.size * 2)
                    .build()
                t.write(pcm, 0, pcm.size)
                t.play()
                Thread.sleep(pcm.size * 1000L / Sonidos.HZ + 100)
                t.release()
            }
        }
    }
}
