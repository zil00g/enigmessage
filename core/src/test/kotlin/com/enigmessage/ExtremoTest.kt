/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage

import com.enigmessage.data.cifraFicheros
import com.enigmessage.crypto.Cofre
import com.enigmessage.Apoyo.espera
import com.enigmessage.data.Avatares
import com.enigmessage.data.Entrega
import com.enigmessage.data.Invitacion
import com.enigmessage.data.Paso
import com.enigmessage.data.Tipo
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.ConcurrentHashMap

// Dos apps enteras hablando entre ellas. Solo Tor es de mentira.
class ExtremoTest {
    private val red = ConcurrentHashMap<String, Int>()
    private val ana = Par("ana", red)
    private val bob = Par("bob", red)

    @After
    fun recoge() {
        ana.red.para(); bob.red.para()
    }

    // Se añaden los dos, como si cada uno hubiera escaneado el QR del otro
    private fun amigos(): Pair<Long, Long> {
        ana.arranca(); bob.arranca()
        val bobEnAna = ana.base.anade(bob.onion, bob.yo.publica, "bob", verificado = true, pendiente = false)
        val anaEnBob = bob.base.anade(ana.onion, ana.yo.publica, "ana", verificado = true, pendiente = false)
        ana.red.reconecta(); bob.red.reconecta()
        espera("conectarse") { ana.red.conectado(bobEnAna) && bob.red.conectado(anaEnBob) }
        return bobEnAna to anaEnBob
    }

    @Test
    fun elTextoLlegaYSeConfirma() {
        val (bobEnAna, anaEnBob) = amigos()
        ana.red.mandaTexto(bobEnAna, "hola Bob :)")
        espera("recibir el mensaje") { bob.base.mensajes(anaEnBob).any { it.texto == "hola Bob :)" } }
        espera("confirmar la entrega") { ana.base.mensajes(bobEnAna).single().entrega == Entrega.ENTREGADO }
        assertEquals(1, bob.base.contacto(anaEnBob)!!.sinLeer)
    }

    @Test
    fun llegaElCampanazo() {
        val (bobEnAna, anaEnBob) = amigos()
        ana.red.mandaCampana(bobEnAna)
        espera("recibir el campanazo") { bob.base.mensajes(anaEnBob).any { it.tipo == Tipo.CAMPANA } }
    }

    @Test
    fun elFicheroSeComprueba() = runBlocking {
        val (bobEnAna, anaEnBob) = amigos()
        val datos = ByteArray(300_000) { (it * 31).toByte() }
        assertEquals(null, ana.red.mandaFichero(bobEnAna, "../../foto.jpg") { datos.inputStream() })

        espera("recibir la oferta") { bob.base.mensajes(anaEnBob).any { it.tipo == Tipo.FICHERO } }
        val oferta = bob.base.mensajes(anaEnBob).single { it.tipo == Tipo.FICHERO }
        assertEquals("foto.jpg", oferta.fichero!!.nombre)
        // Dos pulsaciones seguidas en "Guardar" no abren dos veces el fichero
        assertTrue(bob.red.aceptaFichero(oferta.id))
        assertTrue(bob.red.aceptaFichero(oferta.id))

        espera("bajar el fichero") { bob.base.fichero(oferta.id)!!.paso == Paso.HECHO }
        val ruta = bob.base.fichero(oferta.id)!!.ruta!!
        // En disco va cifrado, en la carpeta de ese contacto, y al sacarlo sale tal cual
        assertTrue(!File(ruta).readBytes().contentEquals(datos))
        assertEquals(anaEnBob.toString(), File(ruta).parentFile.name)
        assertTrue(bob.red.abreFichero(ruta).use { it.readAllBytes() }.contentEquals(datos))
        espera("confirmar al que lo manda") { ana.base.mensajes(bobEnAna).single().fichero!!.paso == Paso.HECHO }
    }

    @Test
    fun losGuardadosEnClaroSeCifranAlArrancar() = runBlocking {
        val (bobEnAna, _) = amigos()
        ana.base.cifraFicheros = false
        val datos = ByteArray(100_000) { it.toByte() }
        assertEquals(null, ana.red.mandaFichero(bobEnAna, "nota.txt") { datos.inputStream() })
        val m = ana.base.mensajes(bobEnAna).single { it.tipo == Tipo.FICHERO }
        val antes = File(ana.base.fichero(m.id)!!.ruta!!)
        assertTrue(!Cofre.cifrado(antes) && antes.readBytes().contentEquals(datos))

        ana.base.cifraFicheros = true
        ana.red.para(); ana.red.arranca()
        espera("cifrar lo de antes") { Cofre.cifrado(File(ana.base.fichero(m.id)!!.ruta!!)) }
        val ahora = ana.base.fichero(m.id)!!.ruta!!
        assertTrue(!antes.exists())
        assertTrue(ana.red.abreFichero(ahora).use { it.readAllBytes() }.contentEquals(datos))

        // Si la app se hubiera cerrado antes de borrar el de en claro, se borra al volver a arrancar
        antes.writeBytes(datos)
        ana.red.para(); ana.red.arranca()
        espera("borrar el que se quedó en claro") { !antes.exists() }
    }

    @Test
    fun sinFichaNoHaySolicitud() {
        ana.arranca(); bob.arranca()
        val anaEnBob = bob.base.anade(ana.onion, ana.yo.publica, "ana", verificado = false, pendiente = false)
        bob.red.mandaTexto(anaEnBob, "¿me aceptas?")
        bob.red.reconecta()
        Thread.sleep(3000)
        assertTrue("sin ficha nadie se cuela", ana.base.contactos().isEmpty())
    }

    @Test
    fun laFichaCreaUnaSolicitud() {
        ana.arranca(); bob.arranca()
        val i = Invitacion.lee(ana.red.miInvitacion()!!)!!
        val anaEnBob = bob.red.anade(i, verificado = true)
        bob.red.mandaTexto(anaEnBob, "¿me aceptas?")
        espera("crear la solicitud") { ana.base.contactos().any { it.pendiente } }
        val s = ana.base.contactos().single()
        assertTrue("a un desconocido no se le acepta nada", ana.base.mensajes(s.id).isEmpty())
        espera("gastar la ficha de Bob") { bob.base.ficha(anaEnBob) == null }

        ana.red.aceptaSolicitud(s.id)
        espera("entregar lo pendiente") { ana.base.mensajes(s.id).any { it.texto == "¿me aceptas?" } }
    }

    @Test
    fun laFichaSoloValeUnaVez() {
        val eva = Par("eva", red)
        try {
            ana.arranca(); bob.arranca(); eva.arranca()
            val codigo = ana.red.miInvitacion()!!
            bob.red.anade(Invitacion.lee(codigo)!!, verificado = true)
            espera("solicitud de Bob") { ana.base.contactos().size == 1 }
            eva.red.anade(Invitacion.lee(codigo)!!, verificado = true)
            eva.red.reconecta()
            Thread.sleep(3000)
            assertEquals("la misma ficha no sirve dos veces", 1, ana.base.contactos().size)
        } finally {
            eva.red.para()
        }
    }

    @Test
    fun fichaCaducadaBorraElContacto() {
        bob.arranca()
        val id = bob.base.anade("a".repeat(56), ana.yo.publica, "ana", verificado = true, pendiente = false)
        bob.base.guardaFicha(id, ByteArray(16), System.currentTimeMillis() / 1000 - 1)
        bob.red.reconecta()
        espera("borrar el contacto a medias") { bob.base.contacto(id) == null }
    }

    @Test
    fun loPendienteSaleAlVolver() {
        val (bobEnAna, anaEnBob) = amigos()
        bob.red.para()
        espera("ver que se fue") { !ana.red.conectado(bobEnAna) }
        ana.red.mandaTexto(bobEnAna, "¿sigues ahí?")
        Thread.sleep(300)
        assertEquals(Entrega.PENDIENTE, ana.base.mensajes(bobEnAna).single().entrega)

        bob.arranca()
        ana.red.reconecta()
        espera("entregar al volver") { bob.base.mensajes(anaEnBob).any { it.texto == "¿sigues ahí?" } }
        espera("confirmar") { ana.base.mensajes(bobEnAna).single().entrega == Entrega.ENTREGADO }
    }

    @Test
    fun laImagenVaYSeQuita() {
        val (bobEnAna, anaEnBob) = amigos()
        // Un JPEG mínimo: al protocolo le basta con la cabecera y la huella
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte()) + ByteArray(2000) { it.toByte() }
        ana.red.ponMiAvatar(jpeg)
        espera("recibir la imagen") { bob.base.avatarDe(anaEnBob)?.contentEquals(jpeg) == true }
        assertEquals(Avatares.huella(jpeg), bob.base.contacto(anaEnBob)!!.huellaAvatar)

        ana.red.ponMiAvatar(null)
        espera("quitar la imagen") { bob.base.avatarDe(anaEnBob) == null }
        assertTrue(bobEnAna > 0)
    }

    @Test
    fun unBloqueadoNoConecta() {
        val (bobEnAna, _) = amigos()
        ana.red.quita(bobEnAna, bloquear = true)
        bob.red.cortaTodo()
        Thread.sleep(1500)
        assertTrue(!ana.red.conectado(bobEnAna))
        assertTrue(ana.base.mensajes(bobEnAna).isEmpty())
    }
}
