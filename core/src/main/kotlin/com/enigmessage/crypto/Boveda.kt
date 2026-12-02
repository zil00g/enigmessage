/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.crypto

import com.enigmessage.data.deB64
import com.enigmessage.data.aB64
import com.goterl.lazysodium.interfaces.PwHash
import com.sun.jna.NativeLong
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.CharBuffer

// La clave de la base de datos sale de la contraseña con Argon2id y no se guarda en ningún sitio.
// Junto a la sal van los parámetros, para poder endurecerlos más adelante sin perder nada.
// En el escritorio cada intento cuesta 512 MB; en el móvil, 256 MB.
class Boveda(private val dir: File, private val pasadas: Long = 4, private val memoria: Long = 512L * 1024 * 1024) {
    @Serializable
    private data class Datos(
        @SerialName("v") val v: Int,
        @SerialName("salt") val sal: String,
        @SerialName("ops") val pasadas: Long,
        @SerialName("mem") val memoria: Long,
    )

    private val fichero get() = File(dir, "vault.json")
    private val json = Json { ignoreUnknownKeys = true }

    val existe: Boolean get() = fichero.isFile

    // Sin la sal, lo que se cifró con la clave de antes ya no se abre
    fun olvida() = fichero.delete()

    fun crea(clave: CharArray): ByteArray {
        require(clave.size >= MIN_CLAVE) { "la contraseña es demasiado corta" }
        check(!existe) { "ya hay una contraseña creada" }
        val d = Datos(1, Sodio.azar(PwHash.ARGON2ID_SALTBYTES).aB64(), pasadas, memoria)
        val k = saca(clave, d)
        fichero.writeText(json.encodeToString(Datos.serializer(), d))
        return k
    }

    // Si la contraseña no es la buena, la base de datos no abrirá
    fun abre(clave: CharArray): ByteArray = saca(clave, json.decodeFromString(Datos.serializer(), fichero.readText()))

    private fun saca(clave: CharArray, d: Datos): ByteArray {
        val b = utf8(clave)
        try {
            val k = ByteArray(32)
            check(Sodio.ls.cryptoPwHash(k, k.size, b, b.size, d.sal.deB64(), d.pasadas, NativeLong(d.memoria), PwHash.Alg.PWHASH_ALG_ARGON2ID13)) {
                "no hay memoria suficiente para derivar la clave"
            }
            return k
        } finally {
            Sodio.borra(b)
        }
    }

    // Sin pasar por String, que luego no se puede borrar de memoria
    private fun utf8(c: CharArray): ByteArray {
        val buf = Charsets.UTF_8.encode(CharBuffer.wrap(c))
        val r = ByteArray(buf.remaining()).also { buf.get(it) }
        if (buf.hasArray()) buf.array().fill(0)
        return r
    }

    companion object {
        const val MIN_CLAVE = 10
    }
}
