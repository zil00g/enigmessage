/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.enigmessage.crypto.Canal
import com.enigmessage.crypto.Identidad
import com.enigmessage.crypto.Kem
import com.enigmessage.crypto.numeroSeguridad
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

// Lo mismo que en el núcleo, pero con el libsodium y el BouncyCastle de Android
@RunWith(AndroidJUnit4::class)
class CanalAndroidTest {
    private val ana = Identidad.nueva()
    private val bob = Identidad.nueva()

    private fun sirve(quien: Identidad) = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).let { ss ->
        ss.localPort to Executors.newSingleThreadExecutor().submit<Canal> { ss.use { Canal.atiende(it.accept(), quien) { _, _ -> true } } }
    }

    @Test
    fun saludoYMensajesEnLosDosSentidos() {
        val (p, srv) = sirve(bob)
        val a = Canal.llama(Socket("127.0.0.1", p), ana, bob.publica)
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
            Canal.llama(Socket("127.0.0.1", p), ana, bob.publica)
            fail("aceptó una identidad que no era la esperada")
        } catch (e: IOException) {
            assertTrue(e.message!!.contains("identidad"))
        }
        runCatching { srv.get(5, TimeUnit.SECONDS) }
    }

    @Test
    fun notaQueLeCambianLaClaveKem() {
        val (pb, srv) = sirve(bob)
        val px = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val hilos = Executors.newFixedThreadPool(2)
        hilos.submit {
            val dentro = px.accept()
            val fuera = Socket("127.0.0.1", pb)
            // Cuando Bob corta, Ana se entera, como pasaría con una conexión de verdad
            hilos.submit {
                runCatching { fuera.getInputStream().copyTo(dentro.getOutputStream()) }
                runCatching { dentro.close() }
            }
            val e = dentro.getInputStream()
            val s = fuera.getOutputStream()
            s.write(e.readNBytes(5 + 32)); e.readNBytes(Kem.PUBLICA)
            s.write(Kem.pareja().publica); s.flush()
            runCatching { e.copyTo(s) }
        }
        try {
            Canal.llama(Socket("127.0.0.1", px.localPort), ana, bob.publica)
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
        px.close(); hilos.shutdownNow()
    }

    @Test
    fun elNumeroDeSeguridadEsElMismoEnLosDos() {
        val n = numeroSeguridad(ana.publica, bob.publica)
        assertEquals(n, numeroSeguridad(bob.publica, ana.publica))
        assertEquals(12, n.split(" ").size)
    }
}
