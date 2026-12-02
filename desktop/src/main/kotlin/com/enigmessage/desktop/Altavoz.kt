/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.desktop

import com.enigmessage.Sonidos
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import kotlin.concurrent.thread

object Altavoz {
    fun campana() = suena(Sonidos.campana)
    fun nuevo() = suena(Sonidos.dindon)

    private fun suena(pcm: ShortArray) {
        thread(isDaemon = true, name = "sonido") {
            runCatching {
                val b = ByteArray(pcm.size * 2)
                pcm.forEachIndexed { i, v -> b[2 * i] = v.toByte(); b[2 * i + 1] = (v.toInt() shr 8).toByte() }
                val f = AudioFormat(Sonidos.HZ.toFloat(), 16, 1, true, false)
                AudioSystem.getSourceDataLine(f).use { l ->
                    l.open(f)
                    l.start()
                    l.write(b, 0, b.size)
                    l.drain()
                }
            }
        }
    }
}
