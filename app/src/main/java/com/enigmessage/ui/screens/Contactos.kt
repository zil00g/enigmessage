/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.ui.screens

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.enigmessage.App
import com.enigmessage.conEmoji
import com.enigmessage.data.Base
import com.enigmessage.data.Contacto
import com.enigmessage.data.Estado
import com.enigmessage.i18n.Tr
import com.enigmessage.i18n.textoRenovar
import com.enigmessage.tor.EstadoTor
import com.enigmessage.ui.Banda
import com.enigmessage.ui.BarraTitulo
import com.enigmessage.ui.Foto
import com.enigmessage.ui.Herramienta
import com.enigmessage.ui.Muneco
import com.enigmessage.ui.Pantalla
import com.enigmessage.ui.colorDe
import com.enigmessage.ui.lee
import com.enigmessage.ui.preparaAvatar
import com.enigmessage.ui.theme.paleta
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun PantallaContactos(elegido: Long?, ve: (Pantalla) -> Unit) {
    val app = App.yo
    val ambito = rememberCoroutineScope()
    val c = LocalContext.current
    val perfil by lee(app.base.perfil()) { app.base.perfil() }
    val todos by lee(emptyList<Contacto>()) { app.base.contactos() }
    val estados by app.red.estados.collectAsState()
    val tor by app.tor.estado.collectAsState()
    var menuEstado by remember { mutableStateOf(false) }
    var cambiaNombre by remember { mutableStateOf(false) }
    var cambiaFrase by remember { mutableStateOf(false) }
    var menuFoto by remember { mutableStateOf(false) }
    // El selector de fotos del sistema: así la app no necesita permiso para leer la galería
    val eligeFoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) ambito.launch {
            val b = withContext(Dispatchers.IO) { preparaAvatar(c, uri) }
            if (b == null) Toast.makeText(c, Tr("avatar.invalid"), Toast.LENGTH_SHORT).show()
            else withContext(Dispatchers.IO) { app.red.ponMiAvatar(b) }
        }
    }
    var verConectados by rememberSaveable { mutableStateOf(true) }
    var verFuera by rememberSaveable { mutableStateOf(true) }

    val yo = perfil ?: return
    val conEstado = todos.map { it.copy(estado = estados[it.id] ?: Estado.DESCONECTADO) }
    val solicitudes = conEstado.filter { it.pendiente && !it.bloqueado }
    val aceptados = conEstado.filter { !it.pendiente && !it.bloqueado }
    val dentro = aceptados.filter { it.estado != Estado.DESCONECTADO }
    val fuera = aceptados.filter { it.estado == Estado.DESCONECTADO }

    fun ponEstado(e: Estado) {
        ambito.launch(Dispatchers.IO) { app.base.cambiaPerfil(estado = e); app.red.avisaEstado() }
    }

    Column(Modifier.fillMaxSize()) {
        BarraTitulo("Enigmessage")

        // Arriba: mi imagen, mi nombre, mi estado y mi frase
        Row(Modifier.fillMaxWidth().background(paleta.pincelBanda).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            val miFoto by lee(null as ByteArray?, yo.huellaAvatar) { app.base.miAvatar() }
            Box {
                Foto(yo.estado, 56.dp, Modifier.clickable { menuFoto = true }, imagen = miFoto)
                DropdownMenu(menuFoto, { menuFoto = false }) {
                    DropdownMenuItem(text = { Text(Tr("avatar.change")) }, onClick = {
                        menuFoto = false
                        eligeFoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    })
                    if (miFoto != null) DropdownMenuItem(text = { Text(Tr("avatar.remove")) }, onClick = {
                        menuFoto = false
                        ambito.launch(Dispatchers.IO) { app.red.ponMiAvatar(null) }
                    })
                }
            }
            Column(Modifier.padding(start = 10.dp).weight(1f)) {
                Box {
                    Row(Modifier.clip(RoundedCornerShape(3.dp)).clickable { menuEstado = true }, verticalAlignment = Alignment.CenterVertically) {
                        Text(yo.nombre, fontWeight = FontWeight.Bold, color = paleta.texto, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false))
                        Text(" (${yo.estado.texto}) ▾", color = colorDe(yo.estado), fontSize = 13.sp)
                    }
                    DropdownMenu(menuEstado, { menuEstado = false }) {
                        listOf(Estado.CONECTADO, Estado.OCUPADO, Estado.AUSENTE, Estado.INVISIBLE).forEach { e ->
                            DropdownMenuItem(text = { Text(e.texto) }, leadingIcon = { Muneco(e, 20.dp) }, onClick = { menuEstado = false; ponEstado(e) })
                        }
                        DropdownMenuItem(text = { Text(Tr("contacts.change_name")) }, onClick = { menuEstado = false; cambiaNombre = true })
                    }
                }
                Text(
                    conEmoji(yo.frase).ifBlank { Tr("contacts.psm_placeholder") },
                    color = if (yo.frase.isBlank()) paleta.gris else paleta.texto,
                    fontStyle = if (yo.frase.isBlank()) FontStyle.Italic else FontStyle.Normal,
                    fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clickable { cambiaFrase = true }.padding(vertical = 2.dp),
                )
            }
        }

        Banda {
            Herramienta(Icons.Filled.PersonAdd, Tr("contacts.add")) { ve(Pantalla.Anadir()) }
            Herramienta(Icons.Filled.Refresh, Tr("contacts.renew_tor"), activo = tor is EstadoTor.Listo) {
                ambito.launch {
                    val falta = withContext(Dispatchers.IO) { runCatching { app.tor.renueva() }.getOrElse { -1 } }
                    if (falta == 0) app.red.cortaTodo()
                    Toast.makeText(c, textoRenovar(falta), Toast.LENGTH_SHORT).show()
                }
            }
            Herramienta(Icons.Filled.Settings, Tr("contacts.options")) { ve(Pantalla.Opciones) }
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

        LazyColumn(Modifier.weight(1f).navigationBarsPadding()) {
            if (solicitudes.isNotEmpty()) {
                item { Grupo(Tr("contacts.group_requests", solicitudes.size), true) {} }
                items(solicitudes, key = { "r${it.id}" }) { q -> Fila(q, elegido == q.id) { ve(Pantalla.Info(q.id)) } }
            }
            item { Grupo(Tr("contacts.group_online", dentro.size), verConectados) { verConectados = !verConectados } }
            if (verConectados) items(dentro, key = { "c${it.id}" }) { q -> Fila(q, elegido == q.id) { ve(Pantalla.Chat(q.id)) } }
            item { Grupo(Tr("contacts.group_offline", fuera.size), verFuera) { verFuera = !verFuera } }
            if (verFuera) items(fuera, key = { "d${it.id}" }) { q -> Fila(q, elegido == q.id) { ve(Pantalla.Chat(q.id)) } }
            if (aceptados.isEmpty() && solicitudes.isEmpty()) {
                item { Text(Tr("contacts.empty_phone"), color = paleta.gris, fontSize = 13.sp, modifier = Modifier.padding(16.dp)) }
            }
        }
    }

    if (cambiaNombre) DialogoTexto(Tr("signin.your_name"), yo.nombre, Base.MAX_NOMBRE, alCerrar = { cambiaNombre = false }) { v ->
        if (v.isNotBlank()) ambito.launch(Dispatchers.IO) { app.base.cambiaPerfil(nombre = v.trim()); app.red.avisaEstado() }
        cambiaNombre = false
    }
    if (cambiaFrase) DialogoTexto(Tr("contacts.psm"), yo.frase, Base.MAX_FRASE, alCerrar = { cambiaFrase = false }) { v ->
        ambito.launch(Dispatchers.IO) { app.base.cambiaPerfil(frase = v.trim()); app.red.avisaEstado() }
        cambiaFrase = false
    }
}

@Composable
private fun Grupo(titulo: String, abierto: Boolean, alPulsar: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = alPulsar).padding(horizontal = 8.dp, vertical = 6.dp)) {
        Text(if (abierto) "▾ " else "▸ ", color = paleta.grupo, fontWeight = FontWeight.Bold)
        Text(titulo, color = paleta.grupo, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    }
}

@Composable
private fun Fila(c: Contacto, elegido: Boolean, alPulsar: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .background(if (elegido) paleta.banda else Color.Transparent)
            .clickable(onClick = alPulsar)
            .padding(start = 22.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Muneco(c.estado, 22.dp)
        Row(Modifier.padding(start = 8.dp).weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Text(c.nombre, color = paleta.texto, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                fontWeight = if (c.sinLeer > 0) FontWeight.Bold else FontWeight.Normal)
            if (c.estado == Estado.AUSENTE || c.estado == Estado.OCUPADO) Text(" (${c.estado.texto})", color = paleta.gris, fontSize = 13.sp, maxLines = 1)
            if (c.frase.isNotBlank()) {
                Text(" - ${conEmoji(c.frase)}", color = paleta.gris, fontStyle = FontStyle.Italic, fontSize = 13.sp,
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
