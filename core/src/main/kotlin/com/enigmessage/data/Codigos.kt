/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.data

import com.enigmessage.i18n.Tr
import com.enigmessage.net.Red
import java.util.Base64

fun ByteArray.aHex(): String = joinToString("") { "%02x".format(it) }

fun String.deHex(): ByteArray = ByteArray(length / 2) { substring(it * 2, it * 2 + 2).toInt(16).toByte() }

fun ByteArray.aB64(): String = Base64.getUrlEncoder().withoutPadding().encodeToString(this)

fun String.deB64(): ByteArray = Base64.getUrlDecoder().decode(this)

private val ONION = Regex("^[a-z2-7]{56}$")

// La invitación va igual en el QR y en el enlace:
//   enigmessage:v3/<onion>/<dispositivo>/<cuenta>/<nombre>/<caduca>/<ficha>
// Caduca a los 5 minutos y la ficha solo vale una vez: el que la enseña la gasta en cuanto
// alguien entra con ella. Si el dispositivo no es el principal, hasta que llegue su lista
// firmada no se fía de que sea de esa cuenta.
class Invitacion(
    val onion: String,
    val cuenta: ByteArray,
    val nombre: String,
    val disp: ByteArray,
    val caduca: Long,
    val ficha: ByteArray,
) {
    fun texto(): String =
        "enigmessage:v3/$onion/${disp.aB64()}/${cuenta.aB64()}/${nombre.toByteArray().aB64()}/$caduca/${ficha.aB64()}"

    fun caducada(ahora: Long = System.currentTimeMillis() / 1000) = caduca < ahora

    companion object {
        const val VIDA = 300L
        const val FICHA = 16

        fun lee(t: String): Invitacion? = runCatching {
            val p = t.trim().substringAfter("enigmessage:", "").split('/')
            if (p.size != 7 || p[0] != "v3") return null
            val onion = p[1].removeSuffix(".onion")
            if (!ONION.matches(onion)) return null
            val disp = p[2].deB64()
            val cuenta = p[3].deB64()
            if (disp.size != 32 || cuenta.size != 32) return null
            val nombre = Red.limpia(String(p[4].deB64()), Base.MAX_NOMBRE).ifBlank { Tr("contact.default_name") }
            val caduca = p[5].toLongOrNull() ?: return null
            val ficha = p[6].deB64()
            if (ficha.size != FICHA) return null
            Invitacion(onion, cuenta, nombre, disp, caduca, ficha)
        }.getOrNull()
    }
}
