/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.desktop.ui

import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberWindowState
import com.enigmessage.EMOJIS
import com.enigmessage.conEmoji
import com.enigmessage.data.Entrega
import com.enigmessage.data.Estado
import com.enigmessage.data.Fichero
import com.enigmessage.data.Mensaje
import com.enigmessage.data.Paso
import com.enigmessage.data.Tipo
import com.enigmessage.data.Veredicto
import com.enigmessage.desktop.Altavoz
import com.enigmessage.desktop.EstadoApp
import com.enigmessage.desktop.ProtegeCaptura
import com.enigmessage.desktop.Sesion
import com.enigmessage.ejecutable
import com.enigmessage.i18n.Tr
import com.enigmessage.i18n.comoVaEnvio
import com.enigmessage.i18n.textoAviso
import com.enigmessage.i18n.tituloAviso
import com.enigmessage.net.Red
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlin.random.Random

// Entre campanazo y campanazo hay que esperar un poco
private const val ESPERA_CAMPANA = 8_000L

@Composable
fun VentanaChat(app: EstadoApp, s: Sesion, id: Long) {
    val base = s.base
    val contacto by lee(base, base.contacto(id), id) { base.contacto(id) }
    val v = rememberWindowState(size = DpSize(640.dp, 560.dp), position = WindowPosition.PlatformDefault)
    val c = contacto
    if (c == null) {
        LaunchedEffect(Unit) { app.chats.remove(id) }
        return
    }
    Window(onCloseRequest = { app.chats.remove(id) }, state = v, title = Tr("chat.title", c.nombre), icon = iconoApp()) {
        ProtegeCaptura()
        Chat(app, s, id, window)
    }
}

// Lo de dentro de la ventana, aparte para poder dibujarlo en las pruebas
@Composable
fun Chat(app: EstadoApp, s: Sesion, id: Long, ventana: Frame?) {
    val base = s.base
    val ambito = rememberCoroutineScope()
    val contacto by lee(base, base.contacto(id), id) { base.contacto(id) }
    val mensajes by lee(base, emptyList<Mensaje>(), id) { base.mensajes(id) }
    val yo by lee(base, base.perfil(), id) { base.perfil() }
    val estados by s.red.estados.collectAsState()
    val estado = estados[id] ?: Estado.DESCONECTADO
    var escrito by remember { mutableStateOf("") }
    var emojis by remember { mutableStateOf(false) }
    var ultimaCampana by remember { mutableLongStateOf(0L) }
    var aviso by remember { mutableStateOf<String?>(null) }
    val lista = rememberLazyListState()
    val c = contacto ?: return

    // El campanazo sacude la ventana: sacudidas rápidas que se van calmando
    suspend fun sacude() {
        val v = ventana ?: return
        val o = v.location
        repeat(16) { i ->
            val a = (14 * (1f - i / 16f)).toInt().coerceAtLeast(1)
            v.setLocation(o.x + if (i % 2 == 0) a else -a, o.y + Random.nextInt(-a / 2, a / 2 + 1))
            delay(24)
        }
        v.location = o
    }

    LaunchedEffect(app.alFrente) {
        if (app.alFrente == id) { ventana?.toFront(); app.alFrente = null }
    }
    LaunchedEffect(id in app.suenan) {
        if (id in app.suenan) { ventana?.toFront(); sacude(); app.suenan.remove(id) }
    }
    LaunchedEffect(mensajes.size) {
        if (mensajes.isNotEmpty()) lista.animateScrollToItem(mensajes.size - 1)
        if (ventana == null || ventana.isFocused || ventana.isActive) withContext(Dispatchers.IO) { base.leido(id) }
    }
    LaunchedEffect(aviso) { if (aviso != null) { delay(5_000); aviso = null } }

    fun manda() {
        if (escrito.isBlank() || c.pendiente) return
        s.red.mandaTexto(id, escrito)
        escrito = ""
    }

    fun campana() {
        val ahora = System.currentTimeMillis()
        if (ahora - ultimaCampana < ESPERA_CAMPANA) {
            aviso = Tr("chat.bell_too_soon")
            return
        }
        ultimaCampana = ahora
        s.red.mandaCampana(id)
        Altavoz.campana()
        ambito.launch { sacude() }
    }

    fun eligeFichero() {
        val d = FileDialog(ventana ?: return, Tr("chat.send_file_to", c.nombre), FileDialog.LOAD)
        d.isVisible = true
        val f = d.files.firstOrNull() ?: return
        ambito.launch {
            val e = s.red.mandaFichero(id, f.name) { f.inputStream() }
            if (e != null) aviso = e
        }
    }

    Box(Modifier.fillMaxSize().background(paleta.pincelVentana)) {
        Column(Modifier.fillMaxSize()) {
            Banda {
                Herramienta(Icons.Filled.AttachFile, Tr("chat.send_file"), activo = !c.pendiente, alPulsar = ::eligeFichero)
                Herramienta(Icons.Filled.NotificationsActive, Tr("chat.bell"), activo = !c.pendiente, alPulsar = ::campana)
                Herramienta(Icons.Filled.Info, Tr("chat.contact")) { app.infoDe = id }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(Tr("chat.to") + " ", color = paleta.gris, fontSize = 13.sp)
                Text(c.nombre, color = paleta.texto, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
                Text(" <${estado.texto}>", color = colorDe(estado), fontSize = 13.sp)
                if (c.frase.isNotBlank()) Text("  ${conEmoji(c.frase)}", color = paleta.gris, fontSize = 12.sp, fontStyle = FontStyle.Italic, maxLines = 1)
                if (!c.verificado) Text("  · " + Tr("chat.unverified"), color = paleta.gris, fontSize = 11.sp, fontStyle = FontStyle.Italic)
            }

            Row(Modifier.weight(1f).fillMaxWidth()) {
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    SelectionContainer(Modifier.weight(1f)) {
                        LazyColumn(
                            state = lista,
                            modifier = Modifier.fillMaxSize().padding(start = 8.dp)
                                .clip(RoundedCornerShape(paleta.esquina)).background(paleta.fondo)
                                .border(1.dp, paleta.borde, RoundedCornerShape(paleta.esquina)).padding(8.dp),
                        ) {
                            itemsIndexed(mensajes, key = { _, m -> m.id }) { i, m ->
                                val antes = mensajes.getOrNull(i - 1)
                                val cabecera = antes == null || antes.mio != m.mio || antes.tipo != Tipo.TEXTO || m.hora - antes.hora > 5 * 60_000
                                Linea(s, ventana, m, if (m.mio) yo?.nombre ?: Tr("chat.me") else c.nombre, c.nombre, cabecera)
                            }
                        }
                    }
                    if (estado == Estado.DESCONECTADO && !c.pendiente) {
                        Text(Tr("chat.contact_offline", c.nombre), color = paleta.gris, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp))
                    }
                    if (emojis) Emojis { e -> escrito = (escrito + e).take(Red.MAX_TEXTO) }

                    Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.Bottom) {
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(paleta.esquina)).background(paleta.fondo)
                            .border(1.dp, paleta.borde, RoundedCornerShape(paleta.esquina))) {
                            Row(Modifier.background(paleta.pincelBanda).fillMaxWidth().padding(horizontal = 6.dp, vertical = 1.dp)) {
                                Text("🙂 ▾", Modifier.clickable { emojis = !emojis }.padding(4.dp), color = paleta.texto)
                            }
                            BasicTextField(
                                value = escrito,
                                onValueChange = { escrito = it.take(Red.MAX_TEXTO) },
                                enabled = !c.pendiente,
                                textStyle = TextStyle(color = paleta.texto, fontSize = 14.sp),
                                cursorBrush = SolidColor(paleta.enlace),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp, max = 120.dp).padding(8.dp)
                                    .onPreviewKeyEvent { e ->
                                        // Intro manda; Mayús+Intro, salto de línea
                                        if (e.type == KeyEventType.KeyDown && e.key == Key.Enter && !e.isShiftPressed) { manda(); true } else false
                                    },
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Boton(Tr("chat.send"), Modifier.height(52.dp), activo = escrito.isNotBlank() && !c.pendiente, alPulsar = ::manda)
                    }
                }
                // Las dos imágenes: la del contacto arriba y la mía abajo
                Column(Modifier.width(126.dp).fillMaxHeight().padding(8.dp), verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    val suya by lee(base, null as ByteArray?, id, c.huellaAvatar) { base.avatarDe(id) }
                    val mia by lee(base, null as ByteArray?, yo?.huellaAvatar) { base.miAvatar() }
                    Foto(estado, 104.dp, imagen = suya)
                    Foto(yo?.estado ?: Estado.CONECTADO, 104.dp, imagen = mia)
                }
            }
            val ultimo = mensajes.lastOrNull { !it.mio }
            Text(
                aviso ?: ultimo?.let { Tr("chat.last_received", DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, Tr.actual.locale).format(Date(it.hora))) } ?: " ",
                color = paleta.gris, fontSize = 11.sp, modifier = Modifier.fillMaxWidth().background(paleta.banda).padding(horizontal = 10.dp, vertical = 3.dp),
            )
        }
    }
}

@Composable
private fun Linea(s: Sesion, ventana: Frame?, m: Mensaje, quien: String, contacto: String, cabecera: Boolean) {
    val hora = DateFormat.getTimeInstance(DateFormat.SHORT, Tr.actual.locale).format(Date(m.hora))
    when (m.tipo) {
        Tipo.CAMPANA -> Text(
            "— " + (if (m.mio) Tr("chat.bell_sent", hora) else Tr("chat.bell_received", contacto, hora)),
            color = paleta.gris, fontSize = 12.sp, modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
        )
        Tipo.TEXTO -> Column(Modifier.fillMaxWidth().padding(top = if (cabecera) 6.dp else 0.dp)) {
            if (cabecera) Text(Tr("chat.says", quien, hora), color = paleta.dice, fontSize = 12.sp)
            Row(verticalAlignment = Alignment.Top) {
                Text(conEmoji(m.texto), color = paleta.texto, fontSize = 14.sp, modifier = Modifier.padding(start = 12.dp).weight(1f))
                if (m.mio) Text(when (m.entrega) {
                    Entrega.PENDIENTE -> "⏱"; Entrega.ENVIADO -> "✓"; Entrega.ENTREGADO -> "✓✓"; Entrega.FALLIDO -> "✗"
                }, color = paleta.gris, fontSize = 10.sp, modifier = Modifier.padding(start = 6.dp))
            }
        }
        Tipo.FICHERO -> m.fichero?.let { Tarjeta(s, ventana, m, it, quien, hora) }
        // Los apuntes entre mis dispositivos no se enseñan nunca
        Tipo.SINCRO -> {}
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Tarjeta(s: Sesion, ventana: Frame?, m: Mensaje, f: Fichero, quien: String, hora: String) {
    val ambito = rememberCoroutineScope()
    var confirma by remember { mutableStateOf<(() -> Unit)?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    val ejec = ejecutable(f.nombre)

    fun conCuidado(haz: () -> Unit) {
        if (m.mio || (f.veredicto == Veredicto.LIMPIO && !ejec)) haz() else confirma = haz
    }

    fun guarda() {
        val ruta = f.ruta ?: return
        val d = FileDialog(ventana ?: return, Tr("file.save_title", f.nombre), FileDialog.SAVE).apply { file = f.nombre }
        d.isVisible = true
        val destino = d.files.firstOrNull() ?: return
        ambito.launch(Dispatchers.IO) {
            info = runCatching {
                s.red.abreFichero(ruta).use { e -> destino.outputStream().use { e.copyTo(it) } }
                Tr("file.saved_at", destino.absolutePath)
            }
                .getOrElse { Tr("file.save_failed", it.message) }
        }
    }

    // Tras pulsar "Guardar" se baja y, en cuanto llega, se pregunta dónde dejarlo
    var quiereGuardar by remember(m.id) { mutableStateOf(false) }
    LaunchedEffect(f.paso) {
        if (quiereGuardar && f.paso == Paso.HECHO) { quiereGuardar = false; guarda() }
    }
    fun baja() {
        quiereGuardar = true
        if (!s.red.aceptaFichero(m.id)) { quiereGuardar = false; info = Tr("chat.not_connected") }
    }

    val tono = when (f.veredicto) {
        Veredicto.MALICIOSO, Veredicto.SOSPECHOSO -> paleta.peligro
        Veredicto.DESCONOCIDO, Veredicto.ERROR -> paleta.ojo
        else -> paleta.banda
    }
    Column(
        Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(paleta.esquina))
            .background(if (m.mio) paleta.banda else tono).border(1.dp, paleta.borde, RoundedCornerShape(paleta.esquina)).padding(10.dp),
    ) {
        Text(if (m.mio) Tr("file.you_send", hora) else Tr("file.offer", quien, hora), color = paleta.dice, fontSize = 12.sp)
        Text("📄 ${f.nombre}", color = paleta.texto, fontWeight = FontWeight.Bold)
        Text("${tamano(f.tam)} · SHA-256 ${f.sha256.take(16)}…", color = paleta.gris, fontSize = 11.sp)

        if (!m.mio) {
            Spacer(Modifier.height(6.dp))
            if (f.veredicto == Veredicto.MIRANDO) Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                Text("  " + Tr("file.checking_hash"), color = paleta.texto, fontSize = 12.sp)
            } else Text(f.informe, color = paleta.texto, fontSize = 12.sp)
            Text("⚠ " + Tr("file.save_only"), color = paleta.texto, fontSize = 12.sp)
        }

        if (f.paso == Paso.BAJANDO && f.tam > 0) {
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(progress = { (f.llevado.toFloat() / f.tam).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
            Text(Tr("file.progress", tamano(f.llevado), tamano(f.tam)), color = paleta.gris, fontSize = 11.sp)
        }

        Spacer(Modifier.height(6.dp))
        // Los botones bajan de línea si no caben, pasa en idiomas con palabras largas
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (m.mio) {
                Text(comoVaEnvio(f, m.entrega), color = paleta.gris, fontSize = 12.sp)
            } else when (f.paso) {
                // Primero se analiza el hash y, con el resultado delante, se guarda o no
                Paso.OFRECIDO -> when (f.veredicto) {
                    Veredicto.SIN_MIRAR -> {
                        Boton(Tr("file.analyze")) { s.red.miraHash(m.id, f.sha256) }
                        Boton(Tr("common.cancel")) { s.red.rechazaFichero(m.id) }
                    }
                    Veredicto.MIRANDO -> Boton(Tr("common.cancel")) { s.red.rechazaFichero(m.id) }
                    else -> {
                        Boton(Tr("file.save")) { conCuidado(::baja) }
                        Boton(Tr("common.cancel")) { s.red.rechazaFichero(m.id) }
                        if (f.veredicto == Veredicto.ERROR) Boton(Tr("file.rescan")) { s.red.miraHash(m.id, f.sha256) }
                    }
                }
                Paso.FALLIDO -> Boton(Tr("common.retry")) { baja() }
                Paso.HECHO -> {
                    Boton(Tr("file.save")) { conCuidado(::guarda) }
                }
                Paso.RECHAZADO -> Text(Tr("file.rejected"), color = paleta.gris, fontSize = 12.sp)
                else -> {}
            }
        }
        info?.let { Text(it, color = paleta.gris, fontSize = 11.sp) }
    }

    confirma?.let { haz ->
        AlertDialog(
            onDismissRequest = { confirma = null },
            title = { Text(tituloAviso(f, ejec)) },
            text = { Text(textoAviso(f, ejec)) },
            confirmButton = { TextButton({ confirma = null; haz() }) { Text(Tr("common.continue")) } },
            dismissButton = { TextButton({ confirma = null }) { Text(Tr("common.cancel")) } },
        )
    }
}

@Composable
private fun Emojis(elige: (String) -> Unit) {
    val rejilla = rememberLazyGridState()
    val ambito = rememberCoroutineScope()
    // Dónde empieza cada categoría dentro de la rejilla, para que las pestañas salten ahí
    val pestanas = remember {
        var i = 0
        EMOJIS.map { (n, lista) -> (n to i).also { i += 1 + lista.size } }
    }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp)
            .clip(RoundedCornerShape(paleta.esquina)).background(paleta.fondo).border(1.dp, paleta.borde, RoundedCornerShape(paleta.esquina)),
    ) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(4.dp)) {
            pestanas.forEach { (n, i) ->
                Text(
                    n, color = paleta.enlace, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(paleta.esquina))
                        .clickable { ambito.launch { rejilla.animateScrollToItem(i) } }
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                )
            }
        }
        // Con la altura acotada aquí, la barra no estira el panel y el chat sigue a la vista
        Box(Modifier.heightIn(max = 200.dp)) {
            LazyVerticalGrid(GridCells.Adaptive(38.dp), state = rejilla, modifier = Modifier.fillMaxWidth().heightIn(max = 200.dp)) {
                EMOJIS.forEach { (n, lista) ->
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(n, color = paleta.gris, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.fillMaxWidth().padding(start = 6.dp, top = 8.dp, bottom = 2.dp))
                    }
                    items(lista) { e ->
                        Box(Modifier.size(38.dp).clickable { elige(e) }, contentAlignment = Alignment.Center) { Text(e, fontSize = 20.sp) }
                    }
                }
            }
            VerticalScrollbar(rememberScrollbarAdapter(rejilla), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
        }
    }
}
