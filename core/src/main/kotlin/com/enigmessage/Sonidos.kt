/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

// Sonidos hechos a mano, PCM de 16 bits mono, sin ficheros de audio de nadie.
// El campanazo son tres golpes de campana; el mensaje nuevo, un din-don que sube.
object Sonidos {
    const val HZ = 22050

    // Una campana de mano no tiene armónicos limpios, por eso suena a metal y no a pitido
    private val PARCIALES = listOf(1.0 to 1.0, 2.0 to 0.6, 2.76 to 0.45, 5.40 to 0.25, 8.93 to 0.12)

    val campana: ShortArray by lazy {
        val golpes = listOf(0.0, 0.16, 0.32)
        val base = 1320.0
        val n = (HZ * 1.4).toInt()
        val r = DoubleArray(n)
        for (g in golpes) {
            val desde = (g * HZ).toInt()
            for (i in desde until n) {
                val t = (i - desde).toDouble() / HZ
                var s = 0.0
                // los agudos se apagan antes, como en una campana de verdad
                for ((f, a) in PARCIALES) s += a * sin(2 * PI * base * f * t) * exp(-t * (3.0 + f * 1.6))
                r[i] += s
            }
        }
        val pico = r.maxOf { abs(it) }
        ShortArray(n) { (r[it] / pico * 0.8 * Short.MAX_VALUE).toInt().toShort() }
    }

    val dindon: ShortArray by lazy {
        val notas = listOf(0.0 to 784.0, 0.13 to 1175.0)
        val n = (HZ * 0.6).toInt()
        ShortArray(n) { i ->
            val t = i.toDouble() / HZ
            var s = 0.0
            for ((ini, f) in notas) {
                if (t >= ini) {
                    val u = t - ini
                    s += (sin(2 * PI * f * u) + 0.25 * sin(4 * PI * f * u)) * exp(-u * 7)
                }
            }
            (s * 0.35 * Short.MAX_VALUE).toInt().coerceIn(-32767, 32767).toShort()
        }
    }
}
