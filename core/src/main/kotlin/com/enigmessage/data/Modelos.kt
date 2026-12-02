/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.data

import com.enigmessage.i18n.Tr

// Lo que va entre paréntesis es lo que se guarda en la base de datos y viaja por la red. No se toca.

enum class Estado(val cod: String) {
    CONECTADO("online"),
    AUSENTE("away"),
    OCUPADO("busy"),
    INVISIBLE("hidden"),
    DESCONECTADO("offline");

    val texto: String get() = Tr("presence.$cod")

    companion object {
        fun de(cod: String?) = entries.firstOrNull { it.cod == cod } ?: DESCONECTADO
    }
}

data class Perfil(
    val nombre: String,
    val frase: String,
    val estado: Estado,
    val publica: ByteArray,
    val secreta: ByteArray,
    val claveOnion: String?,
    val onion: String?,
    val huellaAvatar: String? = null,
    // En el principal es su propia clave; en los vinculados, la del principal
    val cuenta: ByteArray = publica,
    val nombreDisp: String = "",
) {
    val principal: Boolean get() = cuenta.contentEquals(publica)
}

data class Dispositivo(val contacto: Long, val clave: ByteArray, val onion: String, val nombre: String, val desde: Long)

data class Contacto(
    val id: Long,
    val onion: String,
    val clave: ByteArray,
    val nombre: String,
    val frase: String,
    val verificado: Boolean,
    // Nos ha añadido y aún no lo hemos aceptado
    val pendiente: Boolean,
    val bloqueado: Boolean,
    val estado: Estado = Estado.DESCONECTADO,
    val sinLeer: Int = 0,
    val huellaAvatar: String? = null,
    // El contacto que agrupa mis propios dispositivos. No sale en la lista.
    val soyYo: Boolean = false,
    val versionLista: Long = 0,
)

enum class Tipo(val cod: String) {
    TEXTO("TEXT"),
    CAMPANA("BELL"),
    FICHERO("FILE"),
    // Apuntes para mis otros dispositivos. No se enseñan.
    SINCRO("SYNC");

    companion object {
        fun de(cod: String) = entries.first { it.cod == cod }
    }
}

enum class Entrega(val cod: String) {
    PENDIENTE("PENDING"),
    ENVIADO("SENT"),
    ENTREGADO("DELIVERED"),
    FALLIDO("FAILED");

    companion object {
        fun de(cod: String) = entries.first { it.cod == cod }
    }
}

data class Mensaje(
    val id: String,
    val contacto: Long,
    val mio: Boolean,
    val tipo: Tipo,
    val texto: String,
    val hora: Long,
    val entrega: Entrega,
    val fichero: Fichero? = null,
)

enum class Paso(val cod: String) {
    OFRECIDO("OFFERED"),
    ACEPTADO("ACCEPTED"),
    BAJANDO("TRANSFERRING"),
    HECHO("DONE"),
    RECHAZADO("REJECTED"),
    FALLIDO("FAILED");

    companion object {
        fun de(cod: String) = entries.first { it.cod == cod }
    }
}

enum class Veredicto(val cod: String) {
    // Aún no se ha pulsado "Analizar"
    SIN_MIRAR("UNSCANNED"),
    MIRANDO("PENDING"),
    LIMPIO("CLEAN"),
    DESCONOCIDO("UNKNOWN"),
    SOSPECHOSO("SUSPICIOUS"),
    MALICIOSO("MALICIOUS"),
    ERROR("ERROR");

    companion object {
        fun de(cod: String) = entries.first { it.cod == cod }
    }
}

data class Fichero(
    val mensaje: String,
    val nombre: String,
    val tam: Long,
    val sha256: String,
    val ruta: String?,
    val paso: Paso,
    val llevado: Long,
    val veredicto: Veredicto,
    val informe: String,
)
