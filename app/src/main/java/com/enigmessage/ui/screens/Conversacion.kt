/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.ui.screens

import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.enigmessage.App
import com.enigmessage.EMOJIS
import com.enigmessage.conEmoji
import com.enigmessage.data.Entrega
import com.enigmessage.data.Estado
import com.enigmessage.data.Fichero
import com.enigmessage.data.Mensaje
import com.enigmessage.data.Paso
import com.enigmessage.data.Tipo
import com.enigmessage.data.Veredicto
import com.enigmessage.ejecutable
import com.enigmessage.i18n.Tr
import com.enigmessage.i18n.comoVaEnvio
import com.enigmessage.i18n.textoAviso
import com.enigmessage.i18n.tituloAviso
import com.enigmessage.net.Red
import com.enigmessage.net.Suceso
import com.enigmessage.ui.Avisos
import com.enigmessage.ui.Banda
import com.enigmessage.ui.BarraTitulo
import com.enigmessage.ui.Boton
import com.enigmessage.ui.Foto
import com.enigmessage.ui.Herramienta
import com.enigmessage.ui.Pantalla
import com.enigmessage.ui.Principal
import com.enigmessage.ui.colorDe
import com.enigmessage.ui.lee
import com.enigmessage.ui.tamano
import com.enigmessage.ui.theme.paleta
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlin.random.Random

// Entre campanazo y campanazo hay que esperar un poco
private const val ESPERA_CAMPANA = 8_000L

@Composable
fun PantallaChat(id: Long, ancha: Boolean, atras: () -> Unit, ve: (Pantalla) -> Unit) {
    val app = App.yo
    val ctx = LocalContext.current
    val ambito = rememberCoroutineScope()
    val contacto by lee(app.base.contacto(id), id) { app.base.contacto(id) }
    val mensajes by lee(emptyList<Mensaje>(), id) { app.base.mensajes(id) }
    val yo by lee(app.base.perfil(), id) { app.base.perfil() }
    val estados by app.red.estados.collectAsState()
    val estado = estados[id] ?: Estado.DESCONECTADO
    var escrito by remember(id) { mutableStateOf("") }
    var emojis by remember { mutableStateOf(false) }
    var ultimaCampana by remember { mutableLongStateOf(0L) }
    val temblor = remember { Animatable(0f) }
    val lista = rememberLazyListState()

    val c = contacto
    if (c == null) {
        LaunchedEffect(Unit) { atras() }
        return
    }

    // El campanazo sacude la pantalla: sacudidas rápidas que se van calmando
    suspend fun sacude() {
        repeat(14) { i ->
            val a = 18f * (1f - i / 14f)
            temblor.animateTo(if (i % 2 == 0) a else -a + Random.nextFloat() * 4f, tween(28))
        }
        temblor.animateTo(0f, tween(40))
    }

    DisposableEffect(id) {
        Principal.enPantalla = id
        onDispose { if (Principal.enPantalla == id) Principal.enPantalla = -1 }
    }
    LaunchedEffect(id) { app.red.sucesos.collect { e -> if (e is Suceso.Campana && e.contacto == id) sacude() } }
    LaunchedEffect(mensajes.size) {
        if (mensajes.isNotEmpty()) lista.animateScrollToItem(mensajes.size - 1)
        withContext(Dispatchers.IO) { app.base.leido(id) }
    }

    val eligeFichero = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) ambito.launch {
            val cr = ctx.contentResolver
            val nombre = cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { q ->
                if (q.moveToFirst()) q.getString(0) else null
            }
            val e = app.red.mandaFichero(id, nombre) { cr.openInputStream(uri) }
            if (e != null) Toast.makeText(ctx, e, Toast.LENGTH_LONG).show()
        }
    }

    Column(Modifier.fillMaxSize().offset { IntOffset(temblor.value.toInt(), (temblor.value / 3).toInt()) }) {
        BarraTitulo(titulo = Tr("chat.title", c.nombre), sub = conEmoji(c.frase).ifBlank { null }, atras = if (ancha) null else atras) {
            Text("ⓘ", color = Color.White, fontSize = 20.sp, modifier = Modifier.clickable { ve(Pantalla.Info(id)) }.padding(10.dp))
        }
        Banda {
            Herramienta(Icons.Filled.AttachFile, Tr("chat.send_file"), activo = !c.pendiente) { eligeFichero.launch(arrayOf("*/*")) }
            Herramienta(Icons.Filled.NotificationsActive, Tr("chat.bell"), activo = !c.pendiente) {
                val ahora = System.currentTimeMillis()
                if (ahora - ultimaCampana < ESPERA_CAMPANA) {
                    Toast.makeText(ctx, Tr("chat.bell_too_soon"), Toast.LENGTH_SHORT).show()
                } else {
                    ultimaCampana = ahora
                    app.red.mandaCampana(id)
                    Avisos.campana(ctx)
                    ambito.launch { sacude() }
                }
            }
            Herramienta(Icons.Filled.Info, Tr("chat.contact")) { ve(Pantalla.Info(id)) }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(Tr("chat.to") + " ", color = paleta.gris, fontSize = 13.sp)
            Text(c.nombre, color = paleta.texto, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
            Text(" <${estado.texto}>", color = colorDe(estado), fontSize = 13.sp)
            if (!c.verificado) Text("  · " + Tr("chat.unverified"), color = paleta.gris, fontSize = 11.sp, fontStyle = FontStyle.Italic)
        }

        Row(Modifier.weight(1f).fillMaxWidth()) {
            Column(Modifier.weight(1f).fillMaxHeight()) {
                LazyColumn(
                    state = lista,
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp)
                        .clip(RoundedCornerShape(paleta.esquina)).background(paleta.fondo).border(1.dp, paleta.borde, RoundedCornerShape(paleta.esquina)),
                ) {
                    itemsIndexed(mensajes, key = { _, m -> m.id }) { i, m ->
                        val antes = mensajes.getOrNull(i - 1)
                        val cabecera = antes == null || antes.mio != m.mio || antes.tipo != Tipo.TEXTO || m.hora - antes.hora > 5 * 60_000
                        Linea(m, if (m.mio) yo?.nombre ?: Tr("chat.me") else c.nombre, c.nombre, cabecera)
                    }
                }
                if (estado == Estado.DESCONECTADO && !c.pendiente) {
                    Text(Tr("chat.contact_offline", c.nombre), color = paleta.gris, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                }
                if (emojis) Emojis { e -> escrito = (escrito + e).take(Red.MAX_TEXTO) }

                Row(Modifier.fillMaxWidth().padding(8.dp).imePadding().navigationBarsPadding(), verticalAlignment = Alignment.Bottom) {
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(paleta.esquina)).background(paleta.fondo).border(1.dp, paleta.borde, RoundedCornerShape(paleta.esquina))) {
                        Row(Modifier.background(paleta.pincelBanda).fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp)) {
                            Text("🙂 ▾", Modifier.clickable { emojis = !emojis }.padding(4.dp), color = paleta.texto)
                        }
                        BasicTextField(
                            value = escrito,
                            onValueChange = { escrito = it.take(Red.MAX_TEXTO) },
                            enabled = !c.pendiente,
                            textStyle = TextStyle(color = paleta.texto, fontSize = 15.sp),
                            cursorBrush = SolidColor(paleta.enlace),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp, max = 140.dp).padding(8.dp),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Boton(Tr("chat.send"), Modifier.height(48.dp), activo = escrito.isNotBlank() && !c.pendiente) {
                        app.red.mandaTexto(id, escrito)
                        escrito = ""
                    }
                }
            }
            // En pantallas anchas, las dos imágenes a la derecha
            if (ancha) {
                Column(Modifier.width(132.dp).fillMaxHeight().padding(8.dp), verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    val suya by lee(null as ByteArray?, id, c.huellaAvatar) { app.base.avatarDe(id) }
                    val mia by lee(null as ByteArray?, yo?.huellaAvatar) { app.base.miAvatar() }
                    Foto(estado, 112.dp, imagen = suya)
                    Foto(yo?.estado ?: Estado.CONECTADO, 112.dp, imagen = mia, modifier = Modifier.navigationBarsPadding())
                }
            }
        }
        val ultimo = mensajes.lastOrNull { !it.mio }
        if (ultimo != null) {
            Text(Tr("chat.last_received", DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, Tr.actual.locale).format(Date(ultimo.hora))),
                color = paleta.gris, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 10.dp).navigationBarsPadding())
        }
    }
}

@Composable
private fun Linea(m: Mensaje, quien: String, contacto: String, cabecera: Boolean) {
    val hora = DateFormat.getTimeInstance(DateFormat.SHORT, Tr.actual.locale).format(Date(m.hora))
    when (m.tipo) {
        Tipo.CAMPANA -> Text(
            "— " + (if (m.mio) Tr("chat.bell_sent", hora) else Tr("chat.bell_received", contacto, hora)),
            color = paleta.gris, fontSize = 13.sp, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        )
        Tipo.TEXTO -> Column(Modifier.fillMaxWidth().padding(top = if (cabecera) 6.dp else 0.dp)) {
            if (cabecera) Text(Tr("chat.says", quien, hora), color = paleta.dice, fontSize = 13.sp)
            Row(verticalAlignment = Alignment.Top) {
                Text(conEmoji(m.texto), color = paleta.texto, fontSize = 15.sp, modifier = Modifier.padding(start = 12.dp).weight(1f))
                if (m.mio) Text(when (m.entrega) {
                    Entrega.PENDIENTE -> "⏱"; Entrega.ENVIADO -> "✓"; Entrega.ENTREGADO -> "✓✓"; Entrega.FALLIDO -> "✗"
                }, color = paleta.gris, fontSize = 11.sp, modifier = Modifier.padding(start = 6.dp))
            }
        }
        Tipo.FICHERO -> m.fichero?.let { Tarjeta(m, it, quien, hora) }
        // Los apuntes entre mis dispositivos no se enseñan nunca
        Tipo.SINCRO -> {}
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Tarjeta(m: Mensaje, f: Fichero, quien: String, hora: String) {
    val app = App.yo
    val ctx = LocalContext.current
    val ambito = rememberCoroutineScope()
    var confirma by remember { mutableStateOf<(() -> Unit)?>(null) }

    val guarda = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val ruta = f.ruta
        if (uri != null && ruta != null) ambito.launch(Dispatchers.IO) {
            val r = runCatching {
                ctx.contentResolver.openOutputStream(uri)?.use { s -> app.red.abreFichero(ruta).use { it.copyTo(s) } } ?: error("sin acceso")
            }
            val t = r.fold({ Tr("file.saved") }, { Tr("file.save_failed", it.message ?: it.javaClass.simpleName) })
            withContext(Dispatchers.Main) { Toast.makeText(ctx, t, Toast.LENGTH_SHORT).show() }
        }
    }

    val ejec = ejecutable(f.nombre)

    fun conCuidado(haz: () -> Unit) {
        if (m.mio || (f.veredicto == Veredicto.LIMPIO && !ejec)) haz() else confirma = haz
    }

    fun noConectado() = Toast.makeText(ctx, Tr("chat.not_connected"), Toast.LENGTH_SHORT).show()

    // Tras pulsar "Guardar" se baja y, en cuanto llega, se pregunta dónde dejarlo
    var quiereGuardar by remember(m.id) { mutableStateOf(false) }
    LaunchedEffect(f.paso) {
        if (quiereGuardar && f.paso == Paso.HECHO) { quiereGuardar = false; guarda.launch(f.nombre) }
    }
    fun baja() {
        quiereGuardar = true
        if (!app.red.aceptaFichero(m.id)) { quiereGuardar = false; noConectado() }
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
                        Boton(Tr("file.analyze")) { app.red.miraHash(m.id, f.sha256) }
                        Boton(Tr("common.cancel")) { app.red.rechazaFichero(m.id) }
                    }
                    Veredicto.MIRANDO -> Boton(Tr("common.cancel")) { app.red.rechazaFichero(m.id) }
                    else -> {
                        Boton(Tr("file.save")) { conCuidado(::baja) }
                        Boton(Tr("common.cancel")) { app.red.rechazaFichero(m.id) }
                        if (f.veredicto == Veredicto.ERROR) Boton(Tr("file.rescan")) { app.red.miraHash(m.id, f.sha256) }
                    }
                }
                Paso.FALLIDO -> Boton(Tr("common.retry")) { baja() }
                Paso.HECHO -> {
                    Boton(Tr("file.save")) { conCuidado { guarda.launch(f.nombre) } }
                }
                Paso.RECHAZADO -> Text(Tr("file.rejected"), color = paleta.gris, fontSize = 12.sp)
                else -> {}
            }
        }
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
    LazyVerticalGrid(
        GridCells.Adaptive(40.dp),
        Modifier.fillMaxWidth().heightIn(max = 240.dp).padding(horizontal = 8.dp)
            .clip(RoundedCornerShape(paleta.esquina)).background(paleta.fondo).border(1.dp, paleta.borde, RoundedCornerShape(paleta.esquina)),
    ) {
        EMOJIS.forEach { (n, lista) ->
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(n, color = paleta.gris, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth().padding(start = 6.dp, top = 8.dp, bottom = 2.dp))
            }
            items(lista) { e ->
                Box(Modifier.size(40.dp).clickable { elige(e) }, contentAlignment = Alignment.Center) { Text(e, fontSize = 22.sp) }
            }
        }
    }
}
