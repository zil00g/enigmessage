/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.enigmessage.crypto.Identidad
import com.enigmessage.crypto.Sodio
import com.enigmessage.data.Avatares
import com.enigmessage.data.Base
import com.enigmessage.data.Entrega
import com.enigmessage.data.Fichero
import com.enigmessage.data.Mensaje
import com.enigmessage.data.Paso
import com.enigmessage.data.SqlJdbc
import com.enigmessage.data.Tipo
import com.enigmessage.data.Veredicto
import com.enigmessage.desktop.ui.Acerca
import com.enigmessage.desktop.ui.Anadir
import com.enigmessage.desktop.ui.Aspecto
import com.enigmessage.desktop.ui.Chat
import com.enigmessage.desktop.ui.Info
import com.enigmessage.desktop.ui.ListaContactos
import com.enigmessage.desktop.ui.Modo
import com.enigmessage.desktop.ui.Opciones
import com.enigmessage.desktop.ui.PantallaEntrada
import com.enigmessage.desktop.ui.Tema
import com.enigmessage.desktop.ui.paleta
import com.enigmessage.desktop.ui.preparaAvatar
import com.enigmessage.i18n.Idioma
import com.enigmessage.i18n.Tr
import com.enigmessage.tor.Tor
import com.goterl.lazysodium.LazySodiumJava
import com.goterl.lazysodium.SodiumJava
import net.freehaven.tor.control.TorControlConnection
import org.jetbrains.skia.EncodedImageFormat
import org.junit.Test
import java.io.File
import java.nio.file.Files

// Pinta las pantallas en PNG (build/previews) con los cuatro aspectos, sin abrir ventanas.
// Sirve para mirar la interfaz donde no hay pantalla o no se puede hacer captura.
@OptIn(ExperimentalComposeUiApi::class)
class VistasTest {
    private val sale = File("build/previews").apply { mkdirs() }
    private val datos = Files.createTempDirectory("enig-vistas").toFile()

    init {
        System.setProperty("enigmessage.dataDir", datos.absolutePath)
        Sodio.pon(LazySodiumJava(SodiumJava()))
    }

    private class SinTor : Tor() {
        override fun lanza(torrc: String) {}
        override fun abreControl(): TorControlConnection = throw UnsupportedOperationException()
        override fun apaga() {}
    }

    private fun sesion(): Pair<Sesion, Long> {
        val b = Base(SqlJdbc(File(datos, "vista-${System.nanoTime()}.db"), Sodio.azar(32)))
        val yo = Identidad.nueva()
        b.creaPerfil("Alex", yo.publica, yo.secreta)
        b.cambiaPerfil(frase = "Probando Enigmessage (H)")
        // La imagen pasa por el mismo recorte y recodificado que usa la app
        val foto = preparaAvatar(File("icons/icon-512.png"))!!
        b.ponMiAvatar(foto)
        val ana = b.anade("a".repeat(56), Identidad.nueva().publica, "Ana", verificado = true, pendiente = false)
        b.cambiaContacto(ana, frase = "De vacaciones 🌴")
        b.ponAvatarDe(ana, foto, Avatares.huella(foto))
        b.anade("b".repeat(56), Identidad.nueva().publica, "Bruno", verificado = false, pendiente = false)
        b.anade("c".repeat(56), Identidad.nueva().publica, "Carla", verificado = true, pendiente = false)
        b.anade("d".repeat(56), Identidad.nueva().publica, "Desconocido", verificado = false, pendiente = true)
        val t = System.currentTimeMillis() - 600_000
        b.mete(Mensaje("1:a", ana, false, Tipo.TEXTO, "¡Hola! ¿Qué tal? :D", t, Entrega.ENTREGADO))
        b.mete(Mensaje("m1", ana, true, Tipo.TEXTO, "Muy bien, probando la app nueva (Y)", t + 60_000, Entrega.ENTREGADO))
        b.mete(Mensaje("m2", ana, true, Tipo.TEXTO, "Va todo por Tor y cifrado de extremo a extremo", t + 70_000, Entrega.ENVIADO))
        b.mete(Mensaje("1:b", ana, false, Tipo.CAMPANA, "", t + 120_000, Entrega.ENTREGADO))
        b.mete(Mensaje("1:c", ana, false, Tipo.FICHERO, "factura.pdf", t + 180_000, Entrega.ENTREGADO))
        b.meteSoloFichero(Fichero("1:c", "factura.pdf", 184_320, "9f".repeat(32), null, Paso.OFRECIDO, 0, Veredicto.SOSPECHOSO,
            "⚠ Sospechoso\nCIRCL: no conocido\nOTX: 1 pulso(s) (Phishing campaign)\nYARAify: no conocido"))
        b.mete(Mensaje("m3", ana, true, Tipo.TEXTO, "¿Me lo pasas otra vez? Ese me sale como sospechoso", t + 240_000, Entrega.PENDIENTE))
        return Sesion(b, SinTor()) to ana
    }

    private fun foto(nombre: String, ancho: Int, alto: Int, aspecto: Aspecto = Aspecto.CLASICO, modo: Modo = Modo.CLARO, p: @Composable () -> Unit) {
        val e = ImageComposeScene(ancho, alto, Density(1.25f)) {
            Tema(modo, aspecto) { Box(Modifier.fillMaxSize().background(paleta.pincelVentana)) { p() } }
        }
        // Varias pasadas para que lleguen las lecturas de la base de datos
        var i = e.render(0)
        repeat(15) { n -> Thread.sleep(40); i = e.render((n + 1) * 50_000_000L) }
        File(sale, "$nombre.png").writeBytes(i.encodeToData(EncodedImageFormat.PNG)!!.bytes)
        e.close()
    }

    private fun conTodos(nombre: String, ancho: Int, alto: Int, p: @Composable () -> Unit) {
        for (a in Aspecto.entries) for (m in listOf(Modo.CLARO, Modo.OSCURO)) {
            foto("$nombre-${a.name.lowercase()}-${m.name.lowercase()}", ancho, alto, a, m, p)
        }
    }

    @Test
    fun idiomas() {
        val (s, ana) = sesion()
        for (l in listOf(Idioma.AR, Idioma.HE, Idioma.JA, Idioma.HI, Idioma.TH, Idioma.RU, Idioma.ZH_HANS)) {
            Tr.usa(l)
            foto("idioma-${l.tag}", 760, 640) {
                CompositionLocalProvider(LocalLayoutDirection provides if (l.alReves) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                    Row {
                        Box(Modifier.width(300.dp)) { ListaContactos(EstadoApp(), s) }
                        Box(Modifier.weight(1f)) { Chat(EstadoApp(), s, ana, null) }
                    }
                }
            }
        }
        Tr.usa(Idioma.ES)
    }

    // Cada ventana estrecha, mediana y ancha: lo de dentro tiene que recolocarse, no quedarse en una columna fija
    @Test
    fun tamanos() {
        val (s, ana) = sesion()
        val pantallas: List<Pair<String, @Composable () -> Unit>> = listOf(
            "entrada" to { PantallaEntrada(EstadoApp()) },
            "contactos" to { ListaContactos(EstadoApp(), s) },
            "chat" to { Chat(EstadoApp(), s, ana, null) },
            "anadir" to { Anadir(EstadoApp(), s, null) },
            "info" to { Info(EstadoApp(), s, ana) },
            "opciones" to { Opciones(EstadoApp(), s) },
            "acerca" to { Acerca {} },
        )
        for ((n, p) in pantallas) for ((w, h) in listOf(360 to 640, 720 to 640, 1200 to 760)) foto("tam-$n-$w", w, h, p = p)
    }

    @Test
    fun pantallas() {
        conTodos("entrada", 380, 620) { PantallaEntrada(EstadoApp()) }
        val (s, ana) = sesion()
        conTodos("contactos", 380, 620) { ListaContactos(EstadoApp(), s) }
        conTodos("chat", 760, 640) { Chat(EstadoApp(), s, ana, null) }
        // Todas las ventanas: si alguna falla al montarse, la prueba falla aquí
        conTodos("anadir", 460, 720) { Anadir(EstadoApp(), s, null) }
        conTodos("info", 440, 600) { Info(EstadoApp(), s, ana) }
        conTodos("opciones", 520, 680) { Opciones(EstadoApp(), s) }
        conTodos("acerca", 440, 520) { Acerca {} }
    }
}
