/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage

import com.enigmessage.crypto.Identidad
import com.enigmessage.data.Invitacion
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InvitacionTest {
    init {
        Apoyo.listo()
    }

    private val onion = "abcdefghijklmnopqrstuvwxyz234567abcdefghijklmnopqrstuvwx"
    private fun ficha() = ByteArray(Invitacion.FICHA) { it.toByte() }
    private val luego = System.currentTimeMillis() / 1000 + 300

    @Test
    fun vaYVuelve() {
        val k = Identidad.nueva().publica
        val d = Identidad.nueva().publica
        val i = Invitacion.lee(Invitacion(onion, k, "José 🙂", d, luego, ficha()).texto())!!
        assertEquals(onion, i.onion)
        assertArrayEquals(k, i.cuenta)
        assertArrayEquals(d, i.disp)
        assertEquals("José 🙂", i.nombre)
        assertEquals(luego, i.caduca)
        assertArrayEquals(ficha(), i.ficha)
    }

    @Test
    fun caduca() {
        val k = Identidad.nueva().publica
        assertFalse(Invitacion(onion, k, "Ana", k, luego, ficha()).caducada())
        assertTrue(Invitacion(onion, k, "Ana", k, luego - 400, ficha()).caducada())
    }

    @Test
    fun rechazaBasura() {
        val k = Identidad.nueva().publica
        val buena = Invitacion(onion, k, "Ana", k, luego, ficha()).texto()
        assertNull(Invitacion.lee(""))
        assertNull(Invitacion.lee("https://example.com"))
        assertNull(Invitacion.lee(buena.replace("v3", "v2")))
        assertNull(Invitacion.lee(buena.replace(onion, onion.dropLast(1))))
        assertNull(Invitacion.lee(buena.replace(onion, onion.uppercase())))
        assertNull(Invitacion.lee(buena.substringBeforeLast('/')))
        assertNull(Invitacion.lee(buena.substringBeforeLast('/') + "/AAAA"))
        assertNull(Invitacion.lee("$buena/extra"))
    }
}
