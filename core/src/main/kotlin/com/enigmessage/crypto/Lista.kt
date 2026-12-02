/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.crypto

import com.enigmessage.data.deB64
import com.enigmessage.data.aB64
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

// Los dispositivos de una cuenta. La firma la cuenta y lleva una versión que solo sube:
// nadie puede meter un dispositivo que no es suyo ni resucitar uno quitado con una lista vieja.
// Se firma el JSON tal cual y se comprueba sobre esos mismos bytes, nunca volviéndolo a escribir.
// Los nombres de los campos no se pueden cambiar: hay listas firmadas guardadas así.
class Lista private constructor(val cuerpo: Cuerpo, val firmada: String, val firma: String) {

    @Serializable
    data class Disp(
        @SerialName("pk") val clave: String,
        @SerialName("onion") val onion: String,
        @SerialName("name") val nombre: String,
    )

    @Serializable
    data class Cuerpo(
        @SerialName("account") val cuenta: String,
        @SerialName("version") val version: Long,
        @SerialName("devices") val disps: List<Disp>,
    )

    val cuenta: ByteArray get() = cuerpo.cuenta.deB64()
    val version: Long get() = cuerpo.version
    val disps: List<Disp> get() = cuerpo.disps

    fun tiene(clave: ByteArray) = disps.any { it.clave.deB64().contentEquals(clave) }

    fun onionDe(clave: ByteArray) = disps.firstOrNull { it.clave.deB64().contentEquals(clave) }?.onion

    companion object {
        const val MAX = 8
        private val json = Json { ignoreUnknownKeys = false; encodeDefaults = true }
        private val ONION = Regex("^[a-z2-7]{56}$")

        fun firma(cuenta: Identidad, version: Long, disps: List<Disp>): Lista {
            require(disps.size in 1..MAX) { "demasiados dispositivos" }
            require(disps.any { it.clave.deB64().contentEquals(cuenta.publica) }) { "el principal debe estar en la lista" }
            val c = Cuerpo(cuenta.publica.aB64(), version, disps)
            val b = json.encodeToString(Cuerpo.serializer(), c).toByteArray()
            val f = Sodio.firma(cuenta.secreta, "ENIG-devices".toByteArray() + b)
            return Lista(c, b.aB64(), f.aB64())
        }

        // null si no la firmó [cuenta], si está mal hecha o si no es más nueva que [despuesDe]
        fun comprueba(firmada: String, firma: String, cuenta: ByteArray, despuesDe: Long = -1): Lista? = runCatching {
            if (firmada.length > 8_000 || firma.length > 200) return null
            val b = firmada.deB64()
            if (!Sodio.vale(cuenta, "ENIG-devices".toByteArray() + b, firma.deB64())) return null
            val c = json.decodeFromString(Cuerpo.serializer(), String(b))
            if (!c.cuenta.deB64().contentEquals(cuenta)) return null
            if (c.version <= despuesDe) return null
            if (c.disps.size !in 1..MAX) return null
            if (c.disps.any { it.clave.deB64().size != 32 || !ONION.matches(it.onion) || it.nombre.length > 64 }) return null
            if (c.disps.map { it.clave }.toSet().size != c.disps.size) return null
            if (!c.disps.any { it.clave.deB64().contentEquals(cuenta) }) return null
            Lista(c, firmada, firma)
        }.getOrNull()
    }
}
