/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage

import com.enigmessage.crypto.Cofre
import com.enigmessage.crypto.Sodio
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.file.Files

class CofreTest {
    init {
        Apoyo.listo()
    }

    private val clave = Sodio.azar(32)
    private val dir = Files.createTempDirectory("cofre").toFile().apply { deleteOnExit() }
    private fun datos(n: Int) = ByteArray(n) { (it * 31 + 7).toByte() }
    private fun cifrado(nombre: String) = File(dir, nombre + Cofre.EXT)

    private fun guarda(f: File, b: ByteArray) {
        Cofre.escribe(f, clave).use { it.escribe(b) }
    }

    private fun lee(f: File, desde: Long = 0) = Cofre.lee(f, clave, desde).use { it.readAllBytes() }

    @Test
    fun vaYVuelve() {
        for (n in listOf(0, 1, Cofre.BLOQUE - 1, Cofre.BLOQUE, Cofre.BLOQUE + 1, 2 * Cofre.BLOQUE, 3 * Cofre.BLOQUE + 123)) {
            val f = cifrado("f$n")
            val b = datos(n)
            guarda(f, b)
            assertEquals(n.toLong(), Cofre.tamano(f))
            assertArrayEquals(b, lee(f))
        }
    }

    @Test
    fun enDiscoNoSeVeNada() {
        val f = cifrado("secreto")
        val b = "esto es un documento secreto ".repeat(500).toByteArray()
        guarda(f, b)
        val crudo = f.readBytes()
        val trozo = "documento secreto".toByteArray()
        assertTrue((0..crudo.size - trozo.size).none { i -> trozo.indices.all { crudo[i + it] == trozo[it] } })
    }

    @Test
    fun seLeeDesdeLaMitad() {
        val f = cifrado("mitad")
        val b = datos(5 * Cofre.BLOQUE + 999)
        guarda(f, b)
        for (desde in listOf(0L, 1L, Cofre.BLOQUE.toLong(), Cofre.BLOQUE + 5L, b.size - 1L, b.size.toLong())) {
            assertArrayEquals(b.copyOfRange(desde.toInt(), b.size), lee(f, desde))
        }
    }

    @Test
    fun unaDescargaCortadaSigue() {
        val f = cifrado("parte")
        val b = datos(4 * Cofre.BLOQUE + 500)
        // Llega algo más de dos bloques y se corta: lo que no está en disco se vuelve a pedir
        Cofre.escribe(f, clave).apply { escribe(b, 0, 2 * Cofre.BLOQUE + 700) }.cierra(entero = false)
        val hay = Cofre.tamano(f).toInt()
        assertTrue(hay % Cofre.BLOQUE == 0 && hay <= 2 * Cofre.BLOQUE)
        Cofre.escribe(f, clave, sigue = true).use { it.escribe(b, hay, b.size - hay) }
        assertArrayEquals(b, lee(f))
    }

    @Test
    fun notaUnByteTocado() {
        val f = cifrado("tocado")
        guarda(f, datos(2 * Cofre.BLOQUE))
        RandomAccessFile(f, "rw").use { it.seek(Cofre.CABECERA + 10L); val x = it.read(); it.seek(Cofre.CABECERA + 10L); it.write(x xor 1) }
        try {
            lee(f)
            fail("leyó un fichero tocado")
        } catch (e: IOException) {
            assertEquals("fichero cifrado dañado", e.message)
        }
    }

    @Test
    fun notaQueLoRecortanPorElBordeDeUnBloque() {
        // Quitando bloques enteros del final, cada uno sigue siendo auténtico: lo delata que falta el final
        val f = cifrado("recortado")
        guarda(f, datos(3 * Cofre.BLOQUE + 100))
        RandomAccessFile(f, "rw").use { it.setLength(Cofre.CABECERA + 2L * (Cofre.BLOQUE + 16)) }
        try {
            lee(f)
            fail("no notó que faltaba el final")
        } catch (e: IOException) {
            assertEquals("fichero cifrado cortado", e.message)
        }
    }

    @Test
    fun conOtraClaveNoSeAbre() {
        val f = cifrado("otra")
        guarda(f, datos(1000))
        try {
            Cofre.lee(f, Sodio.azar(32)).use { it.readAllBytes() }
            fail("abrió con otra clave")
        } catch (_: IOException) {
        }
    }

    @Test
    fun cerrarDosVecesNoFalla() {
        // Lo que pasa al mandar un fichero que se pasa del tope: se cierra cortado y luego otra vez
        val f = cifrado("dos")
        val e = Cofre.escribe(f, clave)
        e.escribe(datos(1000))
        e.cierra(entero = false)
        e.cierra(entero = true)
    }

    @Test
    fun losDeAntesSiguenEnClaro() {
        val f = File(dir, "claro")
        val b = datos(70_000)
        guarda(f, b)
        assertArrayEquals(b, f.readBytes())
        assertArrayEquals(b.copyOfRange(100, b.size), lee(f, 100))
    }

    @Test
    fun unoEnClaroQueEmpiezaComoCifradoNoSeConfunde() {
        // Lo decide el nombre, no lo que lleva dentro
        val f = File(dir, "trampa")
        val b = "ENIGF2".toByteArray() + datos(5000)
        guarda(f, b)
        assertEquals(b.size.toLong(), Cofre.tamano(f))
        assertArrayEquals(b, lee(f))
    }
}
