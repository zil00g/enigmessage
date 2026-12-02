/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.net

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

// Lo que se dicen dos dispositivos. Va en JSON dentro del canal cifrado, en tramas de tipo 0.
@Serializable
sealed class Paquete {
    @Serializable @SerialName("hola")
    data class Hola(
        val nombre: String, val frase: String, val estado: String, val onion: String, val avatar: String? = null,
        // Solo si la cuenta tiene varios dispositivos: su lista firmada
        val lista: String? = null, val firma: String? = null, val cuenta: String? = null,
        val ficha: String? = null,
    ) : Paquete()

    @Serializable @SerialName("estado")
    data class Estado(val nombre: String, val frase: String, val estado: String, val avatar: String? = null) : Paquete()

    // Pide la imagen con esta huella, que se anuncia en Hola o Estado
    @Serializable @SerialName("pide_avatar")
    data class PideAvatar(val huella: String) : Paquete()

    @Serializable @SerialName("avatar")
    data class Avatar(val huella: String, val datos: String) : Paquete()

    @Serializable @SerialName("texto")
    data class Texto(val id: String, val hora: Long, val texto: String) : Paquete()

    @Serializable @SerialName("campana")
    data class Campana(val id: String, val hora: Long) : Paquete()

    @Serializable @SerialName("recibido")
    data class Recibido(val id: String) : Paquete()

    @Serializable @SerialName("ofrece")
    data class Ofrece(val id: String, val hora: Long, val nombre: String, val tam: Long, val sha256: String) : Paquete()

    @Serializable @SerialName("acepta")
    data class Acepta(val id: String, val desde: Long) : Paquete()

    @Serializable @SerialName("rechaza")
    data class Rechaza(val id: String) : Paquete()

    // El que recibe ya ha comprobado que el hash cuadra
    @Serializable @SerialName("cuadra")
    data class Cuadra(val id: String) : Paquete()

    @Serializable @SerialName("acabado")
    data class Acabado(val id: String) : Paquete()

    // La cuenta ha cambiado sus dispositivos: lista firmada nueva, con versión mayor
    @Serializable @SerialName("lista")
    data class NuevaLista(val lista: String, val firma: String) : Paquete()

    // Un contacto, tal como el principal se lo pasa a un dispositivo recién vinculado
    @Serializable
    data class ContactoVinculado(
        val cuenta: String, val nombre: String, val verificado: Boolean,
        val disps: List<DispVinculado>, val firma: String? = null, val lista: String? = null,
    )

    @Serializable
    data class DispVinculado(val clave: String, val onion: String)

    // Del principal al dispositivo que se vincula. [prueba] dice que escaneó su QR y sabe el
    // secreto de un solo uso. La lista firmada ya trae al nuevo.
    @Serializable @SerialName("vincula")
    data class Vincula(
        val prueba: String, val nombreDisp: String, val nombre: String, val frase: String,
        val lista: String, val firma: String, val contactos: List<ContactoVinculado>,
    ) : Paquete()

    @Serializable @SerialName("vinculado")
    data object Vinculado : Paquete()

    // Apunte para mis otros dispositivos. [dentro] es otro paquete en JSON. Lleva su id para
    // confirmarlo con Recibido y repetirlo si hace falta.
    @Serializable @SerialName("sincro")
    data class Sincro(val id: String, val dentro: String) : Paquete()

    // Lo que acabo de mandar a [contacto], para que mis otros dispositivos vean la conversación entera
    @Serializable @SerialName("mandado")
    data class Mandado(val contacto: String, val id: String, val hora: Long, val tipo: String, val texto: String) : Paquete()

    @Serializable @SerialName("nuevo_contacto")
    data class NuevoContacto(val contacto: ContactoVinculado) : Paquete()

    @Serializable @SerialName("quitado")
    data class Quitado(val contacto: String, val bloqueado: Boolean) : Paquete()

    @Serializable @SerialName("ficha_ok")
    data object FichaOk : Paquete()

    @Serializable @SerialName("ping")
    data object Ping : Paquete()
}

// Lo que enseña el que llama, dentro del saludo, para que el otro le conteste. Un contacto ya
// conocido no necesita nada. Si no, una de estas: la ficha de una invitación, la prueba de que
// escaneó el QR de vinculación, o la lista firmada de su cuenta que le trae.
@Serializable
data class Pase(
    val ficha: String? = null,
    val prueba: String? = null,
    val cuenta: String? = null,
    val lista: String? = null,
    val firma: String? = null,
) {
    fun bytes(): ByteArray = Trama.json.encodeToString(serializer(), this).toByteArray()

    companion object {
        fun de(b: ByteArray): Pase? = if (b.isEmpty()) Pase() else runCatching { Trama.json.decodeFromString(serializer(), String(b)) }.getOrNull()
    }
}

object Trama {
    const val PAQUETE: Byte = 0
    const val TROZO: Byte = 1
    const val TAM_TROZO = 32 * 1024
    private const val LARGO_ID = 36
    const val CABECERA = 1 + LARGO_ID

    val json = Json { ignoreUnknownKeys = true; classDiscriminator = "t" }

    fun de(p: Paquete): ByteArray = byteArrayOf(PAQUETE) + json.encodeToString(Paquete.serializer(), p).toByteArray()

    fun lee(b: ByteArray): Paquete = json.decodeFromString(Paquete.serializer(), String(b, 1, b.size - 1))

    fun trozo(id: String, datos: ByteArray, n: Int): ByteArray {
        val idb = id.toByteArray(Charsets.US_ASCII)
        require(idb.size == LARGO_ID)
        val r = ByteArray(1 + LARGO_ID + n)
        r[0] = TROZO
        System.arraycopy(idb, 0, r, 1, LARGO_ID)
        System.arraycopy(datos, 0, r, 1 + LARGO_ID, n)
        return r
    }

    fun idTrozo(b: ByteArray): String = String(b, 1, LARGO_ID, Charsets.US_ASCII)

    private val UUID = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")
    fun idValido(id: String) = UUID.matches(id)
}
