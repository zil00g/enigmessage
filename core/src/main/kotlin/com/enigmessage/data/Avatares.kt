/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.data

import com.enigmessage.crypto.Sodio

// Cada plataforma recorta la imagen a 128x128 y la vuelve a codificar antes de guardarla,
// así se van los EXIF. Aquí solo se mira lo que llega de fuera.
object Avatares {
    // 128x128 en JPEG son 5-15 KB. Esto deja margen y cabe en una trama.
    const val MAX = 40_000
    const val LADO = 128

    fun huella(b: ByteArray): String = Sodio.pegado("ENIG-avatar".toByteArray(), b).aHex()

    fun pareceImagen(b: ByteArray): Boolean {
        if (b.size < 8 || b.size > MAX) return false
        val jpeg = b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte() && b[2] == 0xFF.toByte()
        val png = b.copyOfRange(0, 8).contentEquals(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        return jpeg || png
    }
}
