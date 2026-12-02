/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage

import com.enigmessage.crypto.Identidad
import com.enigmessage.crypto.Sodio
import com.enigmessage.data.Base
import com.enigmessage.data.ClaveMala
import com.enigmessage.data.Entrega
import com.enigmessage.data.Mensaje
import com.enigmessage.data.SqlJdbc
import com.enigmessage.data.Tipo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.UUID

class BaseTest {
    init {
        Apoyo.listo()
    }

    private val dir = Apoyo.carpeta("enig-db")
    private val clave = Sodio.azar(32)

    private fun abre(k: ByteArray = clave) = Base(SqlJdbc(File(dir, "test.db"), k))

    @Test
    fun guardaYVuelveAAbrir() {
        val b = abre()
        val bob = Identidad.nueva()
        val id = b.anade("a".repeat(56), bob.publica, "Bob", verificado = true, pendiente = false)
        repeat(30) { b.mete(Mensaje(UUID.randomUUID().toString(), id, true, Tipo.TEXTO, "m$it", it.toLong(), Entrega.ENVIADO)) }
        b.cierra()

        val otra = abre()
        assertEquals("Bob", otra.contactoPorClave(bob.publica)?.nombre)
        assertEquals(30, otra.mensajes(id).size)
        assertEquals(30, otra.sinConfirmar(id).size)
        otra.cierra()
    }

    @Test(expected = ClaveMala::class)
    fun claveMalaNoAbre() {
        abre().apply { ponAjuste("x", "y"); cierra() }
        abre(Sodio.azar(32))
    }

    @Test
    fun nadaEnClaroEnDisco() {
        abre().apply { ponAjuste("marca", "TEXTO-SECRETO-DE-PRUEBA"); cierra() }
        val crudo = String(File(dir, "test.db").readBytes(), Charsets.ISO_8859_1)
        assertFalse(crudo.contains("TEXTO-SECRETO"))
        assertFalse(crudo.startsWith("SQLite format 3"))
    }

    @Test
    fun mensajeRepetidoSeIgnora() {
        val b = abre()
        val id = b.anade("b".repeat(56), Identidad.nueva().publica, "Ana", verificado = false, pendiente = false)
        val m = Mensaje("1:abc", id, false, Tipo.TEXTO, "hola", 1, Entrega.ENTREGADO)
        assertTrue(b.mete(m))
        assertFalse(b.mete(m.copy(texto = "otro texto")))
        assertEquals("hola", b.mensajes(id).single().texto)
        b.cierra()
    }

    @Test
    fun enlaceSinVerificarNoCambiaLaDireccion() {
        val b = abre()
        val k = Identidad.nueva().publica
        val id = b.anade("c".repeat(56), k, "Ana", verificado = true, pendiente = false)
        b.anade("d".repeat(56), k, "Ana", verificado = false, pendiente = false)
        assertEquals("c".repeat(56), b.contacto(id)!!.onion)
        b.anade("e".repeat(56), k, "Ana", verificado = true, pendiente = false)
        assertEquals("e".repeat(56), b.contacto(id)!!.onion)
        b.cierra()
    }

    @Test
    fun borrarContactoBorraSusMensajes() {
        val b = abre()
        val id = b.anade("f".repeat(56), Identidad.nueva().publica, "Ana", verificado = false, pendiente = false)
        b.mete(Mensaje("x", id, true, Tipo.TEXTO, "hola", 1, Entrega.ENVIADO))
        b.borraContacto(id)
        assertNull(b.contactoDe("x"))
        b.cierra()
    }

    @Test
    fun lasClavesDeApiViejasSeBorran() {
        val b = abre()
        b.ponAjuste("vt_api_key", "clave-vieja")
        b.cierra()
        // Se simula una base de antes de la versión 5
        val sql = SqlJdbc(File(dir, "test.db"), clave)
        sql.haz("UPDATE schema_version SET version = 4")
        sql.cierra()
        val otra = abre()
        assertNull(otra.ajuste("vt_api_key"))
        otra.cierra()
    }
}
