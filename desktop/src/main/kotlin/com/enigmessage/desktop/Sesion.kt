/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.desktop

import com.enigmessage.crypto.Sodio
import com.enigmessage.data.Base
import com.enigmessage.data.SqlJdbc
import com.enigmessage.net.Red
import com.enigmessage.scan.Amenazas
import com.enigmessage.tor.Tor
import java.io.File

// Lo que hay mientras la sesión está abierta: la base de datos abierta, Tor y las conexiones
class Sesion internal constructor(val base: Base, val tor: Tor = TorEscritorio()) {
    val red = Red(Rutas.datos, base, tor, Amenazas(tor))

    suspend fun conecta() {
        tor.arranca()
        red.arranca()
    }

    fun cierra() {
        runCatching { red.para() }
        runCatching { tor.para() }
        runCatching { base.cierra() }
    }

    companion object {
        // Con la clave que sale de la contraseña. Si no es la buena, salta ClaveMala.
        fun abre(clave: ByteArray): Sesion = try {
            Sesion(Base(SqlJdbc(File(Rutas.datos, "enigmessage.db"), clave)))
        } finally {
            Sodio.borra(clave)
        }
    }
}
