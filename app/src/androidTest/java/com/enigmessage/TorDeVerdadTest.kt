/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.enigmessage.crypto.Canal
import com.enigmessage.crypto.Identidad
import com.enigmessage.data.Veredicto
import com.enigmessage.scan.Amenazas
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

// Con la red Tor de verdad. Tarda unos minutos.
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class TorDeVerdadTest {
    private val app = App.yo

    @Test
    fun a_idaYVueltaPorOnion() = runBlocking {
        app.tor.arranca()
        val bob = Identidad.nueva()
        val ana = Identidad.nueva()
        val ss = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
        val (onion, clave) = app.tor.publica(null, ss.localPort)
        Log.i(ETIQUETA, "onion publicado: $onion")
        assertTrue(Regex("^[a-z2-7]{56}$").matches(onion))
        assertTrue(clave.startsWith("ED25519-V3:"))

        // Como en la app: cada conexión que entra en su hilo, que alguna puede llegar muerta
        val llegan = LinkedBlockingQueue<String>()
        val hilos = Executors.newCachedThreadPool()
        hilos.submit {
            while (!ss.isClosed) {
                val s = runCatching { ss.accept() }.getOrNull() ?: break
                hilos.submit {
                    runCatching {
                        val c = Canal.atiende(s, bob) { _, _ -> true }
                        val m = String(c.recibe())
                        c.manda("eco: $m".toByteArray())
                        llegan.add(m)
                    }.onFailure { Log.i(ETIQUETA, "servidor: conexión tirada (${it.message})") }
                }
            }
        }

        // El descriptor tarda un poco en estar: se reintenta
        var vuelta: String? = null
        val ini = System.currentTimeMillis()
        while (vuelta == null && System.currentTimeMillis() - ini < 480_000) {
            try {
                val c = Canal.llama(app.tor.conecta(onion, aparte = "prueba", espera = 60_000), ana, bob.publica)
                c.manda("hola por tor".toByteArray())
                vuelta = String(c.recibe())
                c.cierra()
            } catch (e: Exception) {
                Log.i(ETIQUETA, "aún no: ${e.message}")
                Thread.sleep(5_000)
            }
        }
        Log.i(ETIQUETA, "conectado por Tor en ${(System.currentTimeMillis() - ini) / 1000} s")
        assertEquals("eco: hola por tor", vuelta)
        assertEquals("hola por tor", llegan.poll(10, TimeUnit.SECONDS))
        ss.close()
        hilos.shutdownNow()
        Unit
    }

    @Test
    fun b_newnymTieneEspera() {
        assertEquals(0, app.tor.renueva())
        assertTrue(app.tor.renueva() > 0)
    }

    @Test
    fun c_hashPorTor() = runBlocking {
        // El SHA-256 de EICAR, el fichero de prueba de los antivirus: lo conocen todas las fuentes
        val a = Amenazas(app.tor)
        val r = a.mira("275a021bbfb6489e54d471899f7db9d1663fc695ec2fe2a2c4538aabf651fd0f")
        Log.i(ETIQUETA, "EICAR → ${r.veredicto}\n${r.informe}")
        assertTrue(r.veredicto == Veredicto.SOSPECHOSO || r.veredicto == Veredicto.MALICIOSO)

        val nada = a.mira("0".repeat(63) + "1")
        Log.i(ETIQUETA, "hash inventado → ${nada.veredicto}\n${nada.informe}")
        assertNotEquals(Veredicto.MALICIOSO, nada.veredicto)
    }

    companion object {
        private const val ETIQUETA = "TorPrueba"
    }
}
