/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage

import com.enigmessage.crypto.Canal
import com.enigmessage.crypto.Identidad
import com.enigmessage.crypto.Kem
import com.enigmessage.crypto.Sodio
import com.enigmessage.crypto.numeroSeguridad
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

class CanalTest {
    init {
        Apoyo.listo()
    }

    private val ana = Identidad.nueva()
    private val bob = Identidad.nueva()
    private val local = InetAddress.getByName("127.0.0.1")

    // Lo que manda el que llama, sin las cajas: "ENIG" 4, su efímera y su clave ML-KEM
    private val HOLA = 5 + 32 + Kem.PUBLICA
    // El largo y su caja, sin pase. La cabecera de su secretstream va después, cuando ya tiene la de Bob.
    private val CAJA = 2 + 24 + 16 + 32 + 64
    private val CABECERA = 24

    private fun sirve(quien: Identidad, admite: (ByteArray, ByteArray) -> Boolean = { _, _ -> true }): Pair<Int, Future<Canal>> {
        val ss = ServerSocket(0, 1, local)
        return ss.localPort to Executors.newSingleThreadExecutor().submit<Canal> { ss.use { Canal.atiende(it.accept(), quien, admite) } }
    }

    // Uno en medio: lo de Bob pasa tal cual y lo de Ana lo toca [toca]
    private fun enMedio(puertoBob: Int, toca: (InputStream, OutputStream) -> Unit): ServerSocket {
        val px = ServerSocket(0, 1, local)
        val hilos = Executors.newFixedThreadPool(2)
        hilos.submit {
            val dentro = px.accept()
            val fuera = Socket(local, puertoBob)
            hilos.submit { runCatching { fuera.getInputStream().copyTo(dentro.getOutputStream()) } }
            runCatching { toca(dentro.getInputStream(), fuera.getOutputStream()) }
        }
        return px
    }

    @Test
    fun saludoYMensajesEnLosDosSentidos() {
        val (p, srv) = sirve(bob)
        val a = Canal.llama(Socket(local, p), ana, bob.publica)
        val b = srv.get(10, TimeUnit.SECONDS)
        assertArrayEquals(ana.publica, b.otro)
        assertArrayEquals(bob.publica, a.otro)

        a.manda("hola".toByteArray())
        assertEquals("hola", String(b.recibe()))
        b.manda("¿qué tal?".toByteArray())
        assertEquals("¿qué tal?", String(a.recibe()))

        val grande = ByteArray(Canal.MAX_TRAMA) { it.toByte() }
        repeat(20) { a.manda(grande) }
        repeat(20) { assertArrayEquals(grande, b.recibe()) }
        a.cierra(); b.cierra()
    }

    @Test
    fun rechazaAUnImpostor() {
        val (p, srv) = sirve(Identidad.nueva())
        try {
            Canal.llama(Socket(local, p), ana, bob.publica)
            fail("aceptó una identidad que no era la esperada")
        } catch (e: IOException) {
            assertEquals("la identidad del contacto no coincide", e.message)
        }
        runCatching { srv.get(5, TimeUnit.SECONDS) }
    }

    @Test
    fun notaUnaTramaTocada() {
        val (pb, srv) = sirve(bob)
        val px = enMedio(pb) { e, s ->
            s.write(e.readNBytes(HOLA)); s.flush()
            s.write(e.readNBytes(CAJA)); s.flush()
            s.write(e.readNBytes(CABECERA)); s.flush()
            val t = e.readNBytes(4 + 5 + 17)
            t[10] = (t[10].toInt() xor 1).toByte()
            s.write(t); s.flush()
        }
        val a = Canal.llama(Socket(local, px.localPort), ana, bob.publica)
        val b = srv.get(10, TimeUnit.SECONDS)
        a.manda("hola!".toByteArray())
        try {
            b.recibe()
            fail("aceptó una trama tocada")
        } catch (e: IOException) {
            assertEquals("trama no auténtica", e.message)
        }
        a.cierra(); b.cierra(); px.close()
    }

    @Test
    fun notaQueLeCambianLaClaveKem() {
        val (pb, srv) = sirve(bob)
        val px = enMedio(pb) { e, s ->
            s.write(e.readNBytes(5 + 32)); e.readNBytes(Kem.PUBLICA)
            s.write(Kem.pareja().publica); s.flush()
            e.copyTo(s)
        }
        try {
            Canal.llama(Socket(local, px.localPort), ana, bob.publica)
            fail("aceptó un saludo con la clave ML-KEM cambiada")
        } catch (_: IOException) {
        }
        // Bob no puede abrir la caja de Ana y corta sin haber dicho quién es
        try {
            srv.get(5, TimeUnit.SECONDS)
            fail("Bob aceptó un saludo con la clave ML-KEM cambiada")
        } catch (e: ExecutionException) {
            assertEquals("caja de quien llama rota", e.cause?.message)
        }
        px.close()
    }

    @Test
    fun unaTramaRepetidaNoVale() {
        // Repetir una trama ya entregada no sirve: secretstream lleva la cuenta
        val (pb, srv) = sirve(bob)
        val px = enMedio(pb) { e, s ->
            s.write(e.readNBytes(HOLA)); s.flush()
            s.write(e.readNBytes(CAJA)); s.flush()
            s.write(e.readNBytes(CABECERA)); s.flush()
            val t = e.readNBytes(4 + 5 + 17)
            s.write(t); s.write(t); s.flush()
        }
        val a = Canal.llama(Socket(local, px.localPort), ana, bob.publica)
        val b = srv.get(10, TimeUnit.SECONDS)
        a.manda("hola!".toByteArray())
        assertEquals("hola!", String(b.recibe()))
        try {
            b.recibe()
            fail("aceptó una trama repetida")
        } catch (e: IOException) {
            assertEquals("trama no auténtica", e.message)
        }
        a.cierra(); b.cierra(); px.close()
    }

    @Test
    fun lasIdentidadesNoVanEnClaro() {
        val (pb, srv) = sirve(bob)
        val visto = ByteArrayOutputStream()
        val px = ServerSocket(0, 1, local)
        val hilos = Executors.newFixedThreadPool(3)
        hilos.submit {
            val dentro = px.accept()
            val fuera = Socket(local, pb)
            fun copia(de: InputStream, a: OutputStream) = runCatching {
                val buf = ByteArray(4096)
                while (true) {
                    val n = de.read(buf)
                    if (n < 0) break
                    synchronized(visto) { visto.write(buf, 0, n) }
                    a.write(buf, 0, n); a.flush()
                }
            }
            hilos.submit { copia(fuera.getInputStream(), dentro.getOutputStream()) }
            copia(dentro.getInputStream(), fuera.getOutputStream())
        }
        val a = Canal.llama(Socket(local, px.localPort), ana, bob.publica)
        val b = srv.get(10, TimeUnit.SECONDS)
        a.manda("hola".toByteArray())
        assertEquals("hola", String(b.recibe()))
        val todo = synchronized(visto) { visto.toByteArray() }
        fun esta(k: ByteArray) = (0..todo.size - k.size).any { i -> k.indices.all { todo[i + it] == k[it] } }
        assertTrue(todo.size > 1000)
        assertTrue("la clave de Ana se ve", !esta(ana.publica))
        assertTrue("la clave de Bob se ve", !esta(bob.publica))
        a.cierra(); b.cierra(); px.close()
    }

    @Test
    fun sinPaseQueValgaNoDiceQuienEs() {
        // Bob no admite a Ana: corta antes de mandar su caja, así que su clave no pasa por el cable
        val (pb, srv) = sirve(bob) { _, _ -> false }
        val visto = ByteArrayOutputStream()
        val px = ServerSocket(0, 1, local)
        val hilos = Executors.newFixedThreadPool(3)
        hilos.submit {
            val dentro = px.accept()
            val fuera = Socket(local, pb)
            hilos.submit {
                runCatching {
                    val buf = ByteArray(4096)
                    while (true) {
                        val n = fuera.getInputStream().read(buf)
                        if (n < 0) break
                        synchronized(visto) { visto.write(buf, 0, n) }
                        dentro.getOutputStream().write(buf, 0, n)
                    }
                }
                runCatching { dentro.close() }
            }
            runCatching { dentro.getInputStream().copyTo(fuera.getOutputStream()) }
        }
        try {
            Canal.llama(Socket(local, px.localPort), ana, bob.publica)
            fail("Bob contestó sin admitir a Ana")
        } catch (_: IOException) {
        }
        try {
            srv.get(5, TimeUnit.SECONDS)
            fail("Bob abrió un canal sin admitir a Ana")
        } catch (e: ExecutionException) {
            assertEquals("quien llama no trae un pase que valga", e.cause?.message)
        }
        // Solo su efímera y el texto cifrado de ML-KEM: nada de cajas
        assertEquals(32 + Kem.CIFRADO, synchronized(visto) { visto.size() })
        px.close()
    }

    @Test
    fun elPaseLlegaYVaFirmado() {
        var visto: Pair<ByteArray, ByteArray>? = null
        val (p, srv) = sirve(bob) { otro, pase -> visto = otro to pase; true }
        val pase = "ficha".toByteArray()
        val a = Canal.llama(Socket(local, p), ana, bob.publica, pase)
        val b = srv.get(10, TimeUnit.SECONDS)
        assertArrayEquals(ana.publica, visto!!.first)
        assertArrayEquals(pase, visto!!.second)
        assertArrayEquals(pase, b.pase)
        a.cierra(); b.cierra()
    }

    @Test
    fun elResumenSeparaLasPartes() {
        val x = Sodio.resumen("t", "AB".toByteArray(), "C".toByteArray())
        val y = Sodio.resumen("t", "A".toByteArray(), "BC".toByteArray())
        assertTrue(!x.contentEquals(y))
        assertTrue(!x.contentEquals(Sodio.resumen("u", "AB".toByteArray(), "C".toByteArray())))
    }

    @Test
    fun rechazaOtroProtocolo() {
        val (p, srv) = sirve(bob)
        Socket(local, p).use { s ->
            s.getOutputStream().write("GET / HTTP/1.1\r\n\r\n".toByteArray())
            try {
                srv.get(10, TimeUnit.SECONDS)
                fail("aceptó algo que no es Enigmessage")
            } catch (e: ExecutionException) {
                assertTrue(e.cause is IOException)
            }
        }
    }

    @Test
    fun elNumeroDeSeguridadEsElMismoEnLosDos() {
        val n = numeroSeguridad(ana.publica, bob.publica)
        assertEquals(n, numeroSeguridad(bob.publica, ana.publica))
        assertEquals(12, n.split(" ").size)
        assertTrue(n != numeroSeguridad(ana.publica, Identidad.nueva().publica))
    }
}
