/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.ApplicationScope
import androidx.compose.ui.window.FrameWindowScope
import androidx.compose.ui.window.MenuBar
import androidx.compose.ui.window.Notification
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberTrayState
import androidx.compose.ui.window.rememberWindowState
import com.enigmessage.data.contenidoAvisos
import com.enigmessage.data.aviso
import com.enigmessage.Log
import com.enigmessage.crypto.Sodio
import com.enigmessage.data.Estado
import com.enigmessage.desktop.ui.ListaContactos
import com.enigmessage.desktop.ui.PantallaEntrada
import com.enigmessage.desktop.ui.Tema
import com.enigmessage.desktop.ui.VentanaAcerca
import com.enigmessage.desktop.ui.VentanaAnadir
import com.enigmessage.desktop.ui.VentanaChat
import com.enigmessage.desktop.ui.VentanaInfo
import com.enigmessage.desktop.ui.VentanaOpciones
import com.enigmessage.desktop.ui.iconoApp
import com.enigmessage.desktop.ui.iconoBandeja
import com.enigmessage.desktop.ui.paleta
import com.enigmessage.i18n.Idioma
import com.enigmessage.i18n.Tr
import com.enigmessage.i18n.textoRenovar
import com.enigmessage.net.Suceso
import com.goterl.lazysodium.LazySodiumJava
import com.goterl.lazysodium.SodiumJava
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

fun main(args: Array<String>) {
    Sodio.pon(LazySodiumJava(SodiumJava()))
    if (System.getenv("ENIGMESSAGE_DEBUG") == "1") {
        Log.salida = { e, t, x -> System.err.println("[$e] $t" + (x?.let { " ($it)" } ?: "")) }
    }
    Tr.usa(Preferencias.idioma ?: Idioma.delSistema(Locale.getDefault()))
    if ("--autotest" in args) Autoprueba.pasa(conTor = "--tor" in args)
    application {
        val app = remember { EstadoApp() }
        // Las fuentes con respaldo de emojis, banderas incluidas también en Windows. Se hace una vez.
        val fuentes = remember { RespaldoEmoji.resolutor(Rutas.datos) }
        val idioma by Tr.idioma.collectAsState()
        // Al cambiar de idioma se rehace todo. Árabe y hebreo van de derecha a izquierda.
        key(idioma) {
            CompositionLocalProvider(
                LocalLayoutDirection provides (if (idioma.alReves) LayoutDirection.Rtl else LayoutDirection.Ltr),
                LocalFontFamilyResolver provides fuentes,
            ) {
                Tema(app.modo, app.aspecto) { App(app) }
            }
        }
    }
}

@Composable
private fun ApplicationScope.App(app: EstadoApp) {
    val bandeja = rememberTrayState()
    val s = app.sesion

    fun sal() {
        app.sal()
        exitApplication()
    }

    Tray(
        icon = iconoBandeja(),
        state = bandeja,
        tooltip = "Enigmessage",
        onAction = { },
        menu = {
            if (s != null && app.conectado) {
                Item(Tr("menu.add_contact"), onClick = { app.anadir = true })
                Separator()
                Item(Tr("menu.sign_out"), onClick = { app.sal() })
            }
            Item(Tr("menu.exit"), onClick = ::sal)
        },
    )

    // La ventana principal: la entrada o la lista de contactos, estrecha y alta
    val principal = rememberWindowState(size = DpSize(460.dp, 700.dp), position = WindowPosition.PlatformDefault)
    Window(onCloseRequest = ::sal, state = principal, title = "Enigmessage", icon = iconoApp()) {
        ProtegeCaptura()
        if (s != null && app.conectado) {
            Menu(app, ::sal)
            Fondo { ListaContactos(app, s) }
        } else {
            Fondo { PantallaEntrada(app) }
        }
    }

    if (s == null || !app.conectado) return

    // Lo que llega de la red: abrir la conversación, sonar y avisar
    LaunchedEffect(s) {
        val ultima = HashMap<Long, Long>()
        s.red.sucesos.collect { e ->
            if (e is Suceso.Vinculado || e is Suceso.Desvinculado) {
                app.aviso = Tr(if (e is Suceso.Vinculado) "devices.linked" else "devices.unlinked")
                bandeja.sendNotification(Notification("Enigmessage", app.aviso!!))
                return@collect
            }
            // Como mucho un campanazo cada 5 s por contacto: que nadie te sature a campanazos
            if (e is Suceso.Campana) {
                val ahora = System.currentTimeMillis()
                if (ahora - (ultima[e.contacto] ?: 0) < 5_000) return@collect
                ultima[e.contacto] = ahora
            }
            val (id, texto) = when (e) {
                is Suceso.Texto -> e.contacto to e.texto
                is Suceso.Campana -> e.contacto to Tr("notify.bell_short")
                is Suceso.Fichero -> e.contacto to Tr("notify.file", e.nombre)
                is Suceso.Solicitud -> e.contacto to Tr("notify.request", e.nombre)
                Suceso.Vinculado, Suceso.Desvinculado -> return@collect
            }
            val nombre = withContext(Dispatchers.IO) { s.base.contacto(id)?.nombre } ?: ""
            if (e is Suceso.Solicitud) app.infoDe = id else app.abreChat(id)
            if (e is Suceso.Campana) {
                if (id !in app.suenan) app.suenan += id
                Altavoz.campana()
            } else {
                Altavoz.nuevo()
            }
            if (!principal.isMinimized || e is Suceso.Solicitud) {
                val (t1, t2) = aviso(s.base.contenidoAvisos, if (e is Suceso.Solicitud) "Enigmessage" else Tr("notify.says", nombre), texto.take(120))
                bandeja.sendNotification(Notification(t1, t2))
            }
        }
    }

    for (id in app.chats.toList()) key(id) { VentanaChat(app, s, id) }
    if (app.anadir) VentanaAnadir(app, s)
    if (app.opciones) VentanaOpciones(app, s)
    if (app.acerca) VentanaAcerca(app)
    app.infoDe?.let { id -> key("info$id") { VentanaInfo(app, s, id) } }
}

@Composable
private fun FrameWindowScope.Menu(app: EstadoApp, sal: () -> Unit) {
    val s = app.sesion ?: return
    val ambito = rememberCoroutineScope()
    MenuBar {
        Menu(Tr("menu.file")) {
            Menu(Tr("menu.my_status")) {
                listOf(Estado.CONECTADO, Estado.OCUPADO, Estado.AUSENTE, Estado.INVISIBLE).forEach { e ->
                    Item(e.texto, onClick = { ambito.launch(Dispatchers.IO) { s.base.cambiaPerfil(estado = e); s.red.avisaEstado() } })
                }
            }
            Separator()
            Item(Tr("menu.sign_out"), onClick = { app.sal() })
            Item(Tr("menu.exit"), onClick = sal)
        }
        Menu(Tr("menu.contacts")) {
            Item(Tr("menu.add_contact"), onClick = { app.anadir = true })
        }
        Menu(Tr("menu.actions")) {
            Item(Tr("settings.renew_tor"), onClick = { ambito.launch(Dispatchers.IO) { app.aviso = renuevaTor(s) } })
        }
        Menu(Tr("menu.tools")) {
            Item(Tr("menu.options"), onClick = { app.opciones = true })
        }
        Menu(Tr("menu.help")) {
            Item(Tr("menu.about"), onClick = { app.acerca = true })
        }
    }
}

// "Renovar conexión Tor": circuitos nuevos, y se vuelve a conectar por ellos
fun renuevaTor(s: Sesion): String {
    val falta = runCatching { s.tor.renueva() }.getOrElse { -1 }
    if (falta == 0) s.red.cortaTodo()
    return textoRenovar(falta)
}

@Composable
fun FrameWindowScope.ProtegeCaptura() {
    LaunchedEffect(window) { Escudo.protege(window) }
}

@Composable
private fun Fondo(contenido: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().background(paleta.pincelVentana)) { contenido() }
}
