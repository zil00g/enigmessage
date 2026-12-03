/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage

import com.enigmessage.net.Red
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// Nombres que llegan de fuera: que no engañen al verlos ni al guardarlos
class SaneadoTest {
    @Test
    fun fueraElCambioDeSentido() {
        // "factura<U+202E>fdp.exe" se ve como "facturaexe.pdf"
        val n = Red.nombreSeguro("factura\u202Efdp.exe")
        assertEquals("facturafdp.exe", n)
        assertTrue(ejecutable(n))
    }

    @Test
    fun fueraLosInvisibles() {
        assertEquals("Ana", Red.limpia("A\u200Bn\u2066a\u2069", 40))
        assertEquals("línea1\nlínea2", Red.limpia("línea1\nlínea2\u0007", 40, saltos = true))
    }

    @Test
    fun losEmojisCompuestosSeQuedan() {
        val familia = "👨\u200D👩\u200D👧"
        assertEquals(familia, Red.limpia(familia, 40))
    }

    @Test
    fun noSePartenLosEmojisAlCortar() {
        // Cada emoji es un solo carácter aunque en Java ocupe dos
        assertEquals("😀😀", Red.limpia("😀😀😀", 2))
    }

    @Test
    fun windowsNoQuitaElPuntoFinalPorNosotros() {
        assertEquals("programa.exe", Red.nombreSeguro("programa.exe. "))
        assertTrue(ejecutable("programa.exe."))
    }

    @Test
    fun nombresReservadosYCaracteresProhibidos() {
        assertEquals("_CON.txt", Red.nombreSeguro("CON.txt"))
        assertEquals("_nul", Red.nombreSeguro("nul"))
        assertEquals("a_b_c.txt", Red.nombreSeguro("a:b?c.txt"))
        assertEquals("x.pdf", Red.nombreSeguro("../../x.pdf"))
    }

    @Test
    fun extensionesQueFaltaban() {
        listOf("x.chm", "x.html", "x.svg", "x.doc", "x.rtf", "x.one", "x.jnlp", "x.settingcontent-ms", "x.command")
            .forEach { assertTrue(it, ejecutable(it)) }
        assertFalse(ejecutable("foto.jpg"))
    }
}
