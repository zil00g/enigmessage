/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage

import com.enigmessage.crypto.Identidad
import com.enigmessage.crypto.Sodio
import com.enigmessage.data.Base
import com.enigmessage.data.SqlJdbc
import com.enigmessage.net.Red
import com.enigmessage.net.Suceso
import com.enigmessage.scan.Amenazas
import com.enigmessage.tor.Tor
import com.goterl.lazysodium.LazySodiumJava
import com.goterl.lazysodium.SodiumJava
import kotlinx.coroutines.runBlocking
import net.freehaven.tor.control.TorControlConnection
import org.junit.Assert.fail
import java.io.File
import java.io.IOException
import java.net.Socket
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList

object Apoyo {
    init {
        Sodio.pon(LazySodiumJava(SodiumJava()))
        Log.salida = { e, t, x -> println("[$e] $t" + (x?.let { " ($it)" } ?: "")) }
    }

    fun listo() = Unit

    fun carpeta(prefijo: String): File = Files.createTempDirectory(prefijo).toFile().apply { deleteOnExit() }

    fun base(dir: File = carpeta("enig-db"), clave: ByteArray = Sodio.azar(32)) = Base(SqlJdbc(File(dir, "test.db"), clave))

    fun espera(que: String, max: Long = 20_000, hecho: () -> Boolean) {
        val fin = System.currentTimeMillis() + max
        while (System.currentTimeMillis() < fin) {
            if (hecho()) return
            Thread.sleep(50)
        }
        fail("no ocurrió a tiempo: $que")
    }
}

// Tor de mentira: cada onion es un puerto local. Lo demás es todo de verdad.
class TorFalso(private val red: MutableMap<String, Int>, private val nombre: String) : Tor() {
    override fun lanza(torrc: String) {}
    override fun abreControl(): TorControlConnection = throw UnsupportedOperationException()
    override fun apaga() {}
    override fun puertoHttp(): Int = throw IOException("sin red en las pruebas")
    override fun publica(clave: String?, puerto: Int): Pair<String, String> {
        val onion = (nombre.lowercase().filter { it in 'a'..'z' } + "a".repeat(56)).take(56)
        red[onion] = puerto
        return onion to "ED25519-V3:prueba"
    }
    override fun retira(dir: String) { red.remove(dir) }
    override fun conecta(onion: String, aparte: String, espera: Int): Socket =
        Socket("127.0.0.1", red[onion] ?: throw IOException("el contacto no está conectado"))
}

class Par(nombre: String, red: MutableMap<String, Int>) {
    init {
        Apoyo.listo()
    }

    val dir: File = Apoyo.carpeta("enig-$nombre")
    val base: Base = Apoyo.base(dir)
    val tor = TorFalso(red, nombre)
    val red = Red(dir, base, tor, Amenazas(tor))
    val yo = Identidad.nueva()
    val sucesos = CopyOnWriteArrayList<Suceso>()

    init {
        base.creaPerfil(nombre, yo.publica, yo.secreta)
    }

    val onion get() = base.perfil()!!.onion!!

    fun arranca() {
        red.arranca()
        Thread { runBlocking { red.sucesos.collect { sucesos += it } } }.apply { isDaemon = true }.start()
    }
}
