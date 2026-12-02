/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage

import com.enigmessage.crypto.Identidad
import com.enigmessage.crypto.Lista
import com.enigmessage.data.aB64
import com.enigmessage.data.deB64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ListaTest {
    init {
        Apoyo.listo()
    }

    private val cuenta = Identidad.nueva()
    private val portatil = Identidad.nueva()
    private fun onion(c: Char) = c.toString().repeat(56)
    private val movil = Lista.Disp(cuenta.publica.aB64(), onion('a'), "Móvil")
    private val otro = Lista.Disp(portatil.publica.aB64(), onion('b'), "Portátil")

    @Test
    fun laFirmadaVale() {
        val l = Lista.firma(cuenta, 3, listOf(movil, otro))
        val v = Lista.comprueba(l.firmada, l.firma, cuenta.publica)
        assertNotNull(v)
        assertTrue(v!!.tiene(portatil.publica))
        assertEquals(onion('b'), v.onionDe(portatil.publica))
        assertEquals(3, v.version)
    }

    @Test
    fun otraCuentaNoPuedeFirmar() {
        // Alguien firma con su clave una lista que dice ser de nuestra cuenta
        val malo = Identidad.nueva()
        val f = Lista.firma(malo, 9, listOf(Lista.Disp(malo.publica.aB64(), onion('c'), "x")))
        assertNull(Lista.comprueba(f.firmada, f.firma, cuenta.publica))
    }

    @Test
    fun unaViejaNoVuelve() {
        // Una lista vieja, con un dispositivo ya quitado, no puede volver a ponerse
        val vieja = Lista.firma(cuenta, 2, listOf(movil, otro))
        val nueva = Lista.firma(cuenta, 3, listOf(movil))
        assertNotNull(Lista.comprueba(nueva.firmada, nueva.firma, cuenta.publica, despuesDe = 2))
        assertNull(Lista.comprueba(vieja.firmada, vieja.firma, cuenta.publica, despuesDe = 3))
        assertNull(Lista.comprueba(nueva.firmada, nueva.firma, cuenta.publica, despuesDe = 3))
    }

    @Test
    fun tocarlaRompeLaFirma() {
        val l = Lista.firma(cuenta, 1, listOf(movil))
        val b = l.firmada.deB64()
        b[b.size - 5] = (b[b.size - 5].toInt() xor 1).toByte()
        assertNull(Lista.comprueba(b.aB64(), l.firma, cuenta.publica))
    }

    @Test
    fun tieneQueLlevarAlPrincipal() {
        assertTrue(runCatching { Lista.firma(cuenta, 1, listOf(otro)) }.isFailure)
        assertFalse(Lista.firma(cuenta, 1, listOf(movil)).tiene(portatil.publica))
    }

    @Test
    fun elJsonEsElDeSiempre() {
        // Hay listas firmadas guardadas: los nombres de los campos no pueden cambiar
        val l = Lista.firma(cuenta, 1, listOf(movil))
        val j = String(l.firmada.deB64())
        assertTrue(j.startsWith("{\"account\":"))
        assertTrue(j.contains("\"version\":1,\"devices\":[{\"pk\":"))
        assertTrue(j.contains("\"onion\":") && j.contains("\"name\":\"Móvil\""))
    }
}
