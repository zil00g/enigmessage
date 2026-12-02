/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.desktop.ui

import androidx.compose.foundation.ContextMenuArea
import androidx.compose.foundation.ContextMenuItem
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.enigmessage.conEmoji
import com.enigmessage.data.Base
import com.enigmessage.data.Contacto
import com.enigmessage.data.Estado
import com.enigmessage.desktop.EstadoApp
import com.enigmessage.desktop.Sesion
import com.enigmessage.desktop.renuevaTor
import com.enigmessage.i18n.Tr
import com.enigmessage.tor.EstadoTor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.FileDialog
import java.awt.Frame

@Composable
fun ListaContactos(app: EstadoApp, s: Sesion) {
    val base = s.base
    val ambito = rememberCoroutineScope()
    val perfil by lee(base, base.perfil()) { base.perfil() }
    val todos by lee(base, emptyList<Contacto>()) { base.contactos() }
    val estados by s.red.estados.collectAsState()
    val tor by s.tor.estado.collectAsState()
    var menuEstado by remember { mutableStateOf(false) }
    var cambiaNombre by remember { mutableStateOf(false) }
    var cambiaFrase by remember { mutableStateOf(false) }
    var menuFoto by remember { mutableStateOf(false) }
    var verConectados by remember { mutableStateOf(true) }
    var verFuera by remember { mutableStateOf(true) }
    var elegido by remember { mutableStateOf<Long?>(null) }

    val yo = perfil ?: return
    val conEstado = todos.map { it.copy(estado = estados[it.id] ?: Estado.DESCONECTADO) }
    val solicitudes = conEstado.filter { it.pendiente && !it.bloqueado }
    val aceptados = conEstado.filter { !it.pendiente && !it.bloqueado }
    val dentro = aceptados.filter { it.estado != Estado.DESCONECTADO }
    val fuera = aceptados.filter { it.estado == Estado.DESCONECTADO }

    fun ponEstado(e: Estado) {
        ambito.launch(Dispatchers.IO) { base.cambiaPerfil(estado = e); s.red.avisaEstado() }
    }

    LaunchedEffect(app.aviso) {
        if (app.aviso != null) { delay(5_000); app.aviso = null }
    }

    Column(Modifier.fillMaxSize()) {
        // Arriba: mi imagen, mi nombre, mi estado y mi frase
        Row(Modifier.fillMaxWidth().background(paleta.pincelBanda).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            val miFoto by lee(base, null as ByteArray?, yo.huellaAvatar) { base.miAvatar() }
            Box {
                Foto(yo.estado, 52.dp, Modifier.clickable { menuFoto = true }, imagen = miFoto)
                DropdownMenu(menuFoto, { menuFoto = false }) {
                    DropdownMenuItem(text = { Text(Tr("avatar.change")) }, onClick = {
                        menuFoto = false
                        val d = FileDialog(null as Frame?, Tr("avatar.change"), FileDialog.LOAD)
                        d.isVisible = true
                        d.files.firstOrNull()?.let { f ->
                            ambito.launch(Dispatchers.IO) {
                                val b = preparaAvatar(f)
                                if (b == null) app.aviso = Tr("avatar.invalid") else s.red.ponMiAvatar(b)
                            }
                        }
                    })
                    if (miFoto != null) DropdownMenuItem(text = { Text(Tr("avatar.remove")) }, onClick = {
                        menuFoto = false
                        ambito.launch(Dispatchers.IO) { s.red.ponMiAvatar(null) }
                    })
                }
            }
            Column(Modifier.padding(start = 10.dp).weight(1f)) {
                Box {
                    Row(Modifier.clip(RoundedCornerShape(3.dp)).clickable { menuEstado = true }, verticalAlignment = Alignment.CenterVertically) {
                        Text(yo.nombre, fontWeight = FontWeight.Bold, color = paleta.texto, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false))
                        Text(" (${yo.estado.texto}) ▾", color = colorDe(yo.estado), fontSize = 12.sp)
                    }
                    DropdownMenu(menuEstado, { menuEstado = false }) {
                        listOf(Estado.CONECTADO, Estado.OCUPADO, Estado.AUSENTE, Estado.INVISIBLE).forEach { e ->
                            DropdownMenuItem(text = { Text(e.texto) }, leadingIcon = { Muneco(e, 18.dp) }, onClick = { menuEstado = false; ponEstado(e) })
                        }
                        DropdownMenuItem(text = { Text(Tr("contacts.change_name")) }, onClick = { menuEstado = false; cambiaNombre = true })
                    }
                }
                Text(
                    conEmoji(yo.frase).ifBlank { Tr("contacts.psm_placeholder") },
                    color = if (yo.frase.isBlank()) paleta.gris else paleta.texto,
                    fontStyle = if (yo.frase.isBlank()) FontStyle.Italic else FontStyle.Normal,
                    fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clickable { cambiaFrase = true }.padding(vertical = 2.dp),
                )
            }
        }

        Banda {
            Herramienta(Icons.Filled.PersonAdd, Tr("contacts.add")) { app.anadir = true }
            Herramienta(Icons.Filled.Refresh, Tr("contacts.renew_tor"), activo = tor is EstadoTor.Listo) {
                ambito.launch { app.aviso = withContext(Dispatchers.IO) { renuevaTor(s) } }
            }
            Herramienta(Icons.Filled.Settings, Tr("contacts.options")) { app.opciones = true }
        }

        if (tor !is EstadoTor.Listo) {
            Text(
                when (val t = tor) {
                    is EstadoTor.Arrancando -> Tr("contacts.tor_reconnecting", t.tanto)
                    is EstadoTor.Fallo -> Tr("contacts.tor_error", t.texto)
                    else -> Tr("contacts.tor_offline")
                },
                Modifier.fillMaxWidth().background(paleta.ojo).padding(8.dp), fontSize = 12.sp, color = paleta.texto,
            )
        }

        LazyColumn(Modifier.weight(1f).background(paleta.fondo.copy(alpha = 0.6f))) {
            if (solicitudes.isNotEmpty()) {
                item { Grupo(Tr("contacts.group_requests", solicitudes.size), true) {} }
                items(solicitudes, key = { "r${it.id}" }) { c -> Fila(app, s, c, elegido == c.id, { elegido = c.id }) { app.infoDe = c.id } }
            }
            item { Grupo(Tr("contacts.group_online", dentro.size), verConectados) { verConectados = !verConectados } }
            if (verConectados) items(dentro, key = { "c${it.id}" }) { c -> Fila(app, s, c, elegido == c.id, { elegido = c.id }) { app.abreChat(c.id) } }
            item { Grupo(Tr("contacts.group_offline", fuera.size), verFuera) { verFuera = !verFuera } }
            if (verFuera) items(fuera, key = { "d${it.id}" }) { c -> Fila(app, s, c, elegido == c.id, { elegido = c.id }) { app.abreChat(c.id) } }
            if (aceptados.isEmpty() && solicitudes.isEmpty()) item {
                Text(Tr("contacts.empty_desktop"), color = paleta.gris, fontSize = 12.sp, modifier = Modifier.padding(16.dp))
            }
        }

        app.aviso?.let { Text(it, Modifier.fillMaxWidth().background(paleta.banda).padding(8.dp), fontSize = 12.sp, color = paleta.texto) }
    }

    if (cambiaNombre) DialogoTexto(Tr("signin.your_name"), yo.nombre, Base.MAX_NOMBRE, alCerrar = { cambiaNombre = false }) { v ->
        if (v.isNotBlank()) ambito.launch(Dispatchers.IO) { base.cambiaPerfil(nombre = v.trim()); s.red.avisaEstado() }
        cambiaNombre = false
    }
    if (cambiaFrase) DialogoTexto(Tr("contacts.psm"), yo.frase, Base.MAX_FRASE, alCerrar = { cambiaFrase = false }) { v ->
        ambito.launch(Dispatchers.IO) { base.cambiaPerfil(frase = v.trim()); s.red.avisaEstado() }
        cambiaFrase = false
    }
}

@Composable
private fun Grupo(titulo: String, abierto: Boolean, alPulsar: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = alPulsar).padding(horizontal = 8.dp, vertical = 5.dp)) {
        Text(if (abierto) "▾ " else "▸ ", color = paleta.grupo, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        Text(titulo, color = paleta.grupo, fontWeight = FontWeight.Bold, fontSize = 13.sp)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Fila(app: EstadoApp, s: Sesion, c: Contacto, elegido: Boolean, elige: () -> Unit, abre: () -> Unit) {
    ContextMenuArea(items = {
        listOfNotNull(
            if (!c.pendiente) ContextMenuItem(Tr("contacts.send_message")) { app.abreChat(c.id) } else null,
            if (!c.pendiente) ContextMenuItem(Tr("contacts.give_bell")) { s.red.mandaCampana(c.id) } else null,
            ContextMenuItem(Tr("contacts.view_info")) { app.infoDe = c.id },
        )
    }) {
        Row(
            Modifier.fillMaxWidth()
                .background(if (elegido) paleta.banda else Color.Transparent)
                .combinedClickable(onClick = elige, onDoubleClick = abre)
                .padding(start = 22.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Muneco(c.estado, 20.dp)
            Row(Modifier.padding(start = 8.dp).weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Text(c.nombre, color = paleta.texto, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp,
                    modifier = Modifier.weight(1f, fill = false), fontWeight = if (c.sinLeer > 0) FontWeight.Bold else FontWeight.Normal)
                if (c.estado == Estado.AUSENTE || c.estado == Estado.OCUPADO) Text(" (${c.estado.texto})", color = paleta.gris, fontSize = 12.sp, maxLines = 1)
                if (c.frase.isNotBlank()) {
                    Text(" - ${conEmoji(c.frase)}", color = paleta.gris, fontStyle = FontStyle.Italic, fontSize = 12.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                }
            }
            if (c.sinLeer > 0) {
                Box(Modifier.clip(RoundedCornerShape(10.dp)).background(paleta.enlace).padding(horizontal = 7.dp, vertical = 1.dp)) {
                    Text("${c.sinLeer}", color = Color.White, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
fun DialogoTexto(titulo: String, inicial: String, max: Int, alCerrar: () -> Unit, alAceptar: (String) -> Unit) {
    var v by remember { mutableStateOf(inicial) }
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text(titulo) },
        text = { OutlinedTextField(v, { v = it.take(max) }, singleLine = true) },
        confirmButton = { TextButton({ alAceptar(v) }) { Text(Tr("common.ok")) } },
        dismissButton = { TextButton(alCerrar) { Text(Tr("common.cancel")) } },
    )
}
