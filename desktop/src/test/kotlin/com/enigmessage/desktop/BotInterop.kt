/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.desktop

import com.enigmessage.Log
import com.enigmessage.crypto.Identidad
import com.enigmessage.crypto.Sodio
import com.enigmessage.data.Base
import com.enigmessage.data.SqlJdbc
import com.enigmessage.net.Suceso
import com.goterl.lazysodium.LazySodiumJava
import com.goterl.lazysodium.SodiumJava
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.File

// Prueba a mano: el escritorio, con el Tor de verdad del sistema, hablando con otro Enigmessage,
// por ejemplo el del móvil. Deja su invitación en build/interop/invite.txt, acepta la primera
// solicitud, contesta a los mensajes, da un campanazo y manda un fichero.
// Se lanza con ./gradlew :desktop:interopBot
fun main() = runBlocking {
    // Se guarda entre vueltas para no tener que añadirlo otra vez desde el otro lado
    val sale = File("build/interop").apply { mkdirs() }
    val dir = File(sale, "data").apply { mkdirs() }
    System.setProperty("enigmessage.dataDir", dir.absolutePath)
    Sodio.pon(LazySodiumJava(SodiumJava()))
    Log.salida = { e, t, x ->
        if (e != "tor") println("  [$e] $t")
        x?.printStackTrace(System.out)
    }

    val f = File(dir, "solo-pruebas.key")
    if (!f.exists()) f.writeBytes(Sodio.azar(32))
    val b = Base(SqlJdbc(File(dir, "bot.db"), f.readBytes()))
    if (b.perfil() == null) {
        val id = Identidad.nueva()
        b.creaPerfil("PC de pruebas", id.publica, id.secreta)
    }
    val s = Sesion(b)
    println("Arrancando Tor…")
    s.conecta()
    val inv = s.red.miInvitacion()!!
    File(sale, "invite.txt").writeText(inv)
    println("INVITACIÓN (vale 5 minutos): $inv")

    launch {
        s.red.sucesos.collect { e ->
            println("SUCESO: $e")
            when (e) {
                is Suceso.Solicitud -> {
                    s.red.aceptaSolicitud(e.contacto)
                    println("Solicitud aceptada")
                }
                is Suceso.Texto -> {
                    s.red.mandaTexto(e.contacto, "Recibido desde el PC: «${e.texto}» (Y)")
                    s.red.mandaCampana(e.contacto)
                    // Una imagen de verdad, para probar Abrir además de Guardar en el otro lado
                    val err = s.red.mandaFichero(e.contacto, "prueba-desde-pc.png") { File("icons/icon-512.png").inputStream() }
                    println("Respuesta, campanazo y fichero mandados${err?.let { " (error con el fichero: $it)" } ?: ""}")
                }
                else -> {}
            }
        }
    }

    // Cada 10 segundos dice cómo van los mensajes, durante 15 minutos
    withTimeout(15 * 60_000) {
        while (true) {
            delay(10_000)
            for (c in b.contactos()) {
                val l = "ESTADO ${c.nombre}: conectado=${s.red.conectado(c.id)} " +
                    b.mensajes(c.id).joinToString(" | ") { "${if (it.mio) "→" else "←"}${it.tipo}:${it.entrega}${it.fichero?.let { x -> ":${x.paso}" } ?: ""}" }
                println(l)
                File(sale, "status.txt").writeText(l)
            }
        }
    }
}
