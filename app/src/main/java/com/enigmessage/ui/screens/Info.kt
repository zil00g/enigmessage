/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.enigmessage.App
import com.enigmessage.crypto.numeroSeguridad
import com.enigmessage.data.Estado
import com.enigmessage.i18n.Tr
import com.enigmessage.ui.BarraTitulo
import com.enigmessage.ui.Boton
import com.enigmessage.ui.Foto
import com.enigmessage.ui.Pantalla
import com.enigmessage.ui.colorDe
import com.enigmessage.ui.lee
import com.enigmessage.ui.theme.paleta

@Composable
fun PantallaInfo(id: Long, atras: () -> Unit, ve: (Pantalla) -> Unit) {
    val app = App.yo
    val contacto by lee(app.base.contacto(id), id) { app.base.contacto(id) }
    val estados by app.red.estados.collectAsState()
    val yo = remember { app.base.perfil() }
    // true es bloquear, false es borrar
    var confirma by remember { mutableStateOf<Boolean?>(null) }

    val c = contacto
    if (c == null) {
        LaunchedEffect(Unit) { atras() }
        return
    }
    val estado = estados[id] ?: Estado.DESCONECTADO
    val numero = remember(c.clave) { yo?.let { numeroSeguridad(it.cuenta, c.clave) } ?: "" }

    Column(Modifier.fillMaxSize()) {
        BarraTitulo(c.nombre, atras = atras)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 520.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                val foto by lee(null as ByteArray?, id, c.huellaAvatar) { app.base.avatarDe(id) }
                Foto(estado, 112.dp, imagen = foto)
                Spacer(Modifier.height(8.dp))
                Text(c.nombre, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = paleta.texto)
                Text(estado.texto, color = colorDe(estado))
                if (c.frase.isNotBlank()) Text(c.frase, color = paleta.gris, fontSize = 13.sp)
                Spacer(Modifier.height(16.dp))

                if (c.pendiente) {
                    Text(Tr("info.wants_to_add", c.nombre), color = paleta.texto, modifier = Modifier.fillMaxWidth().background(paleta.ojo).padding(10.dp))
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Boton(Tr("common.accept")) { app.red.aceptaSolicitud(id); ve(Pantalla.Chat(id)) }
                        Boton(Tr("common.reject")) { app.red.quita(id, bloquear = false); atras() }
                        Boton(Tr("info.block")) { app.red.quita(id, bloquear = true); atras() }
                    }
                    Spacer(Modifier.height(16.dp))
                }

                Seccion(Tr("info.safety_number"))
                Text(numero, fontFamily = FontFamily.Monospace, fontSize = 17.sp, color = paleta.texto,
                    modifier = Modifier.fillMaxWidth().background(paleta.banda).padding(12.dp))
                Text(Tr("info.safety_hint", c.nombre), color = paleta.gris, fontSize = 12.sp)
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(Tr("info.verified"), color = paleta.texto, modifier = Modifier.weight(1f))
                    Switch(c.verificado, { app.base.cambiaContacto(id, verificado = it) })
                }

                Seccion(Tr("info.address"))
                Text("${c.onion}.onion", fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = paleta.gris, modifier = Modifier.fillMaxWidth())

                Spacer(Modifier.height(24.dp))
                if (!c.pendiente) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Boton(Tr("info.block")) { confirma = true }
                    Boton(Tr("info.delete")) { confirma = false }
                }
            }
        }
    }

    confirma?.let { bloquea ->
        AlertDialog(
            onDismissRequest = { confirma = null },
            title = { Text(if (bloquea) Tr("info.block_q", c.nombre) else Tr("info.delete_q", c.nombre)) },
            text = { Text(Tr("info.delete_note") + if (bloquea) " " + Tr("info.block_note") else "") },
            confirmButton = {
                TextButton({
                    app.red.quita(id, bloquear = bloquea)
                    confirma = null
                    ve(Pantalla.Contactos)
                }) { Text(if (bloquea) Tr("info.block") else Tr("common.delete")) }
            },
            dismissButton = { TextButton({ confirma = null }) { Text(Tr("common.cancel")) } },
        )
    }
}

@Composable
fun Seccion(titulo: String) {
    Text(titulo, fontWeight = FontWeight.Bold, color = paleta.grupo, fontSize = 15.sp, modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp))
}
