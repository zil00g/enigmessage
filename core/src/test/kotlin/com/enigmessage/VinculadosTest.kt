/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage

import com.enigmessage.Apoyo.espera
import com.enigmessage.data.Invitacion
import com.enigmessage.net.Red
import com.enigmessage.net.Suceso
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

// Ana con dos dispositivos, el móvil y la tableta, hablando con Bob, que tiene uno
class VinculadosTest {
    private val red = ConcurrentHashMap<String, Int>()
    private val ana = Par("ana", red)
    private val tableta = Par("tableta", red)
    private val bob = Par("bob", red)

    @After
    fun recoge() {
        ana.red.para(); tableta.red.para(); bob.red.para()
    }

    // Ana y Bob se conocen y luego Ana vincula su tableta
    private fun prepara(): Pair<Long, Long> {
        ana.arranca(); bob.arranca(); tableta.arranca()
        val bobEnAna = ana.base.anade(bob.onion, bob.yo.publica, "bob", verificado = true, pendiente = false)
        val anaEnBob = bob.base.anade(ana.onion, ana.yo.publica, "ana", verificado = true, pendiente = false)
        // Como hace la app al añadir un contacto: avisar a la red para que llame ya
        ana.red.reconecta(); bob.red.reconecta()
        espera("conectarse") { ana.red.conectado(bobEnAna) && bob.red.conectado(anaEnBob) }

        val codigo = tableta.red.empiezaVinculo("Tableta")
        assertNull(runBlocking { ana.red.vincula(codigo) })
        espera("vincular la tableta") { tableta.sucesos.contains(Suceso.Vinculado) }
        return bobEnAna to anaEnBob
    }

    @Test
    fun laVinculadaRecibeContactosYMensajes() {
        val (bobEnAna, anaEnBob) = prepara()
        assertTrue(tableta.base.perfil()!!.cuenta.contentEquals(ana.yo.publica))
        assertEquals(2, ana.red.misDisps().size)

        espera("recibir los contactos") { tableta.base.contactoPorClave(bob.yo.publica) != null }
        val bobEnTableta = tableta.base.contactoPorClave(bob.yo.publica)!!.id
        assertTrue("el grupo propio no es un contacto", tableta.base.contactos().none { it.soyYo })

        espera("bob conoce la tableta") { bob.base.disps(anaEnBob).size == 2 }
        espera("la tableta habla con bob") { tableta.red.conectado(bobEnTableta) }

        // Lo que manda Bob llega a los dos dispositivos de Ana
        bob.red.mandaTexto(anaEnBob, "hola a todos tus dispositivos")
        espera("llega al móvil") { ana.base.mensajes(bobEnAna).any { it.texto == "hola a todos tus dispositivos" } }
        espera("llega a la tableta") { tableta.base.mensajes(bobEnTableta).any { it.texto == "hola a todos tus dispositivos" } }

        // Lo que manda la tableta Bob lo ve como de Ana, y el móvil tiene la copia
        tableta.red.mandaTexto(bobEnTableta, "te escribo desde la tableta")
        espera("bob lo recibe") { bob.base.mensajes(anaEnBob).any { it.texto == "te escribo desde la tableta" } }
        espera("el móvil tiene la copia") { ana.base.mensajes(bobEnAna).any { it.mio && it.texto == "te escribo desde la tableta" } }
        Thread.sleep(1500)
        assertEquals("sin repetidos", 1, bob.base.mensajes(anaEnBob).count { it.texto == "te escribo desde la tableta" })
    }

    @Test
    fun laDesvinculadaSeQuedaFuera() {
        val (_, anaEnBob) = prepara()
        espera("bob conoce la tableta") { bob.base.disps(anaEnBob).size == 2 }
        ana.red.desvincula(tableta.yo.publica)
        espera("la tableta se entera") { tableta.sucesos.contains(Suceso.Desvinculado) }
        espera("bob la olvida") { bob.base.disps(anaEnBob).size == 1 }
        assertEquals(1, ana.red.misDisps().size)
    }

    @Test
    fun laDesvinculadaSeBorra() {
        val borrada = CountDownLatch(1)
        tableta.red.alDesvincular = { borrada.countDown() }
        prepara()
        espera("recibir los contactos") { tableta.base.contactoPorClave(bob.yo.publica) != null }
        File(tableta.dir, "incoming").mkdirs()
        File(tableta.dir, "incoming/recibido.bin").writeText("datos")
        ana.red.desvincula(tableta.yo.publica)
        assertTrue("se borra", borrada.await(20, TimeUnit.SECONDS))
        assertNull("sin identidad", tableta.base.perfil())
        assertTrue("sin contactos", tableta.base.contactos().isEmpty())
        assertTrue("sin ficheros recibidos", !File(tableta.dir, "incoming").exists())
    }

    @Test
    fun siEstabaApagadaSeBorraAlVolver() {
        val borrada = CountDownLatch(1)
        tableta.red.alDesvincular = { borrada.countDown() }
        prepara()
        espera("la tableta está conectada") { ana.red.misDisps().size == 2 && tableta.base.yo() != null }
        tableta.red.para()
        ana.red.desvincula(tableta.yo.publica)
        Thread.sleep(500)
        assertTrue("apagada no se entera", tableta.base.perfil() != null)
        tableta.arranca()
        tableta.red.reconecta()
        assertTrue("al volver se borra", borrada.await(30, TimeUnit.SECONDS))
        assertNull(tableta.base.perfil())
    }

    @Test
    fun unSecretoMaloNoVincula() {
        ana.arranca(); tableta.arranca()
        val p = tableta.red.empiezaVinculo("Tableta").removePrefix(Red.PREFIJO_VINCULO).split('/')
        val falso = Red.PREFIJO_VINCULO + listOf(p[0], p[1], "A".repeat(43), p[3]).joinToString("/")
        assertNotNull(runBlocking { ana.red.vincula(falso) })
        Thread.sleep(500)
        assertTrue(tableta.sucesos.none { it == Suceso.Vinculado })
        assertTrue(tableta.base.perfil()!!.principal)
    }

    @Test
    fun sinListaFirmadaNoSeFia() {
        // Eva reparte una invitación que dice ser de un dispositivo de Ana
        val eva = Par("eva", red)
        try {
            ana.arranca(); bob.arranca(); eva.arranca()
            val falsa = Invitacion(eva.onion, ana.yo.publica, "ana", eva.yo.publica,
                System.currentTimeMillis() / 1000 + 300, ByteArray(Invitacion.FICHA))
            val anaEnBob = bob.red.anade(Invitacion.lee(falsa.texto())!!, verificado = false)
            val bobEnEva = eva.base.anade(bob.onion, bob.yo.publica, "bob", verificado = true, pendiente = false)
            eva.red.mandaTexto(bobEnEva, "soy ana, de verdad")
            eva.red.reconecta(); bob.red.reconecta()
            Thread.sleep(4000)
            assertTrue(bob.base.mensajes(anaEnBob).isEmpty())
            assertTrue("el dispositivo falso se tira", bob.base.disps(anaEnBob).none { it.clave.contentEquals(eva.yo.publica) })
        } finally {
            eva.red.para()
        }
    }
}
