/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.desktop

import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.enigmessage.Sonidos
import com.enigmessage.crypto.Boveda
import com.enigmessage.crypto.Canal
import com.enigmessage.crypto.Identidad
import com.enigmessage.crypto.Kem
import com.enigmessage.crypto.Sodio
import com.enigmessage.data.Base
import com.enigmessage.data.ClaveMala
import com.enigmessage.data.SqlJdbc
import com.enigmessage.data.Veredicto
import com.enigmessage.desktop.ui.Acerca
import com.enigmessage.desktop.ui.Anadir
import com.enigmessage.desktop.ui.Aspecto
import com.enigmessage.desktop.ui.Chat
import com.enigmessage.desktop.ui.Info
import com.enigmessage.desktop.ui.ListaContactos
import com.enigmessage.desktop.ui.Modo
import com.enigmessage.desktop.ui.Opciones
import com.enigmessage.desktop.ui.Tema
import com.enigmessage.scan.Amenazas
import com.enigmessage.tor.Tor
import kotlinx.coroutines.runBlocking
import net.freehaven.tor.control.TorControlConnection
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Files
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

// enigmessage --autotest [--tor]: comprueba sin abrir ventanas que lo instalado funciona.
// Cifrado, base de datos, contraseña y, con --tor, también Tor y el onion. Va en una carpeta
// temporal y no toca los datos de nadie.
object Autoprueba {
    fun pasa(conTor: Boolean): Nothing {
        val tmp = Files.createTempDirectory("enigmessage-autotest").toFile()
        System.setProperty("enigmessage.dataDir", tmp.absolutePath)
        var fallos = 0

        fun paso(que: String, haz: () -> String) {
            print("· $que… ")
            System.out.flush()
            try {
                println("OK ${haz()}")
            } catch (e: Throwable) {
                fallos++
                println("FALLO: $e")
            }
        }

        paso("libsodium") { check(!Sodio.azar(32).contentEquals(Sodio.azar(32))); "" }
        paso("identidad Ed25519") { "(${Identidad.nueva().publica.size} bytes)" }
        paso("ML-KEM-768") {
            val p = Kem.pareja()
            val (ct, a) = Kem.encierra(p.publica)
            check(Kem.saca(p, ct).contentEquals(a)) { "los secretos no coinciden" }
            ""
        }
        paso("saludo híbrido y canal cifrado") {
            val ana = Identidad.nueva()
            val bob = Identidad.nueva()
            ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { ss ->
                val srv = Executors.newSingleThreadExecutor().submit<String> {
                    val c = Canal.atiende(ss.accept(), bob) { _, _ -> true }
                    String(c.recibe()).also { c.cierra() }
                }
                val c = Canal.llama(Socket("127.0.0.1", ss.localPort), ana, bob.publica)
                c.manda("hola".toByteArray())
                check(srv.get(20, TimeUnit.SECONDS) == "hola")
                c.cierra()
            }
            ""
        }
        paso("contraseña (Argon2id, 512 MB)") {
            val b = Boveda(tmp)
            val t0 = System.nanoTime()
            val k1 = b.crea("contraseña de prueba".toCharArray())
            val k2 = b.abre("contraseña de prueba".toCharArray())
            val k3 = b.abre("otra contraseña".toCharArray())
            check(k1.contentEquals(k2) && !k1.contentEquals(k3))
            "(${(System.nanoTime() - t0) / 3_000_000} ms por intento)"
        }
        paso("base de datos cifrada") {
            val k = Sodio.azar(32)
            val f = File(tmp, "test.db")
            Base(SqlJdbc(f, k)).apply { ponAjuste("x", "y"); cierra() }
            check(Base(SqlJdbc(f, k)).ajuste("x") == "y")
            try {
                SqlJdbc(f, Sodio.azar(32))
                error("se abrió con otra clave")
            } catch (_: ClaveMala) {
            }
            ""
        }
        paso("sonidos") { "(${Sonidos.campana.size} muestras)" }
        paso("protección de capturas") { if (Escudo.hay) "(activa)" else "(no la hay en este sistema)" }

        paso("ventanas") {
            // Se dibujan fuera de pantalla con el mismo código que la app instalada: un fallo aquí
            // sería una ventana que se cierra al abrirla
            val b = Base(SqlJdbc(File(tmp, "ui.db"), Sodio.azar(32)))
            val yo = Identidad.nueva()
            b.creaPerfil("Prueba", yo.publica, yo.secreta)
            b.cambiaPerfil(onion = "a".repeat(56))
            val otro = b.anade("b".repeat(56), Identidad.nueva().publica, "Contacto", verificado = false, pendiente = false)
            val s = Sesion(b, SinTor())
            val app = EstadoApp().also { it.sesion = s }
            val pantallas: List<Pair<String, @Composable () -> Unit>> = listOf(
                "añadir contacto" to { Anadir(app, s, null) },
                "opciones" to { Opciones(app, s) },
                "contacto" to { Info(app, s, otro) },
                "conversación" to { Chat(app, s, otro, null) },
                "lista" to { ListaContactos(app, s) },
                "acerca de" to { Acerca {} },
            )
            for ((n, p) in pantallas) {
                try {
                    dibujaFuera { Tema(Modo.CLARO, Aspecto.CLASICO) { p() } }
                } catch (e: Throwable) {
                    var raiz: Throwable = e
                    while (raiz.cause != null && raiz.cause !== raiz) raiz = raiz.cause!!
                    throw IllegalStateException("$n: $e / causa: ${raiz::class.java.name}: ${raiz.message} @ ${raiz.stackTrace.firstOrNull()}", e)
                }
            }
            b.cierra()
            "(${pantallas.size})"
        }

        if (conTor) {
            paso("Tor y servicio onion") {
                val tor = TorEscritorio()
                try {
                    runBlocking { tor.arranca() }
                    val onion = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { ss -> tor.publica(null, ss.localPort).first }
                    // EICAR, el fichero de prueba de los antivirus: lo conocen todas las fuentes
                    val r = runBlocking { Amenazas(tor).mira("275a021bbfb6489e54d471899f7db9d1663fc695ec2fe2a2c4538aabf651fd0f") }
                    check(r.veredicto == Veredicto.MALICIOSO || r.veredicto == Veredicto.SOSPECHOSO) { "EICAR no se detectó: ${r.informe}" }
                    "(${TorEscritorio.binario()}, $onion.onion; EICAR → ${r.informe.lines().drop(1).joinToString(" | ")})"
                } finally {
                    tor.para()
                }
            }
        }

        tmp.deleteRecursively()
        println(if (fallos == 0) "Todo correcto." else "$fallos comprobaciones han fallado.")
        exitProcess(if (fallos == 0) 0 else 1)
    }

    private class SinTor : Tor() {
        override fun lanza(torrc: String) {}
        override fun abreControl(): TorControlConnection = throw UnsupportedOperationException()
        override fun apaga() {}
    }
}

@OptIn(ExperimentalComposeUiApi::class)
private fun dibujaFuera(contenido: @Composable () -> Unit) {
    val e = ImageComposeScene(600, 800, Density(1f), content = contenido)
    try {
        repeat(10) { i -> e.render(i * 50_000_000L); Thread.sleep(30) }
    } finally {
        e.close()
    }
}
