/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.ui.screens

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.enigmessage.App
import com.enigmessage.data.deB64
import com.enigmessage.i18n.Tr
import com.enigmessage.net.Suceso
import com.enigmessage.ui.Boton
import com.enigmessage.ui.theme.paleta
import com.journeyapps.barcodescanner.ScanContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Opciones › Dispositivos: los de mi cuenta, vincular uno nuevo o unir este a otra cuenta
@Composable
fun ColumnScope.SeccionDispositivos() {
    val app = App.yo
    val red = app.red
    val c = LocalContext.current
    val ambito = rememberCoroutineScope()
    var otraVez by remember { mutableIntStateOf(0) }
    val yo = remember(otraVez) { app.base.perfil() } ?: return
    val disps = remember(otraVez) { red.misDisps() }
    val puedeUnirse = remember(otraVez) { red.puedeUnirse() }
    var codigoUnir by remember { mutableStateOf<String?>(null) }
    var nombre by remember { mutableStateOf("Android") }
    var codigo by remember { mutableStateOf("") }
    var ocupado by remember { mutableStateOf(false) }
    var aviso by remember { mutableStateOf<String?>(null) }
    var quitar by remember { mutableStateOf<Pair<ByteArray, String>?>(null) }

    LaunchedEffect(Unit) {
        red.sucesos.collect { e -> if (e is Suceso.Vinculado || e is Suceso.Desvinculado) { codigoUnir = null; otraVez++ } }
    }

    fun vincula(t: String) {
        ocupado = true; aviso = null
        ambito.launch {
            aviso = red.vincula(t) ?: Tr("devices.linked")
            ocupado = false; codigo = ""; otraVez++
        }
    }

    val escaner = rememberLauncherForActivityResult(ScanContract()) { r -> r.contents?.let(::vincula) }

    Seccion(Tr("devices.title"))
    for (d in disps) {
        val k = d.clave.deB64()
        val esEste = k.contentEquals(yo.publica)
        val esPrincipal = k.contentEquals(yo.cuenta)
        val n = d.nombre.ifBlank { Tr("devices.primary") }
        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(n, color = paleta.texto)
                val marcas = listOfNotNull(Tr("devices.primary").takeIf { esPrincipal && d.nombre.isNotBlank() }, Tr("devices.this").takeIf { esEste })
                if (marcas.isNotEmpty()) Text(marcas.joinToString(" · "), color = paleta.gris, fontSize = 12.sp)
            }
            if (yo.principal && !esEste) Boton(Tr("devices.unlink")) { quitar = k to n }
        }
    }

    if (yo.principal) {
        Spacer(Modifier.height(8.dp))
        Text(Tr("devices.link_new"), fontWeight = FontWeight.Bold, color = paleta.texto)
        Text(Tr("devices.link_hint"), color = paleta.gris, fontSize = 12.sp)
        Spacer(Modifier.height(6.dp))
        Boton(Tr("add.scan"), Modifier.fillMaxWidth(), activo = !ocupado) { escaner.launch(opcionesEscaner()) }
        OutlinedTextField(codigo, { codigo = it.take(300); aviso = null }, Modifier.fillMaxWidth(), singleLine = true,
            placeholder = { Text(Tr("devices.code")) })
        Boton(Tr("devices.link_button"), Modifier.fillMaxWidth().padding(top = 6.dp), activo = codigo.isNotBlank() && !ocupado) { vincula(codigo) }
    } else {
        Text(Tr("devices.only_primary"), color = paleta.gris, fontSize = 12.sp)
    }

    if (puedeUnirse) {
        Spacer(Modifier.height(12.dp))
        val cu = codigoUnir
        if (cu == null) {
            OutlinedTextField(nombre, { nombre = it.take(40) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(Tr("devices.name")) })
            Boton(Tr("devices.join"), Modifier.fillMaxWidth().padding(top = 6.dp), activo = nombre.isNotBlank()) {
                codigoUnir = runCatching { red.empiezaVinculo(nombre) }.getOrElse { aviso = Tr("devices.join_unavailable"); null }
            }
        } else {
            val qr = remember(cu) { imagenQr(cu) }
            Text(Tr("devices.join_hint"), color = paleta.texto, fontSize = 13.sp)
            Image(qr.asImageBitmap(), Tr("devices.code"), filterQuality = FilterQuality.None,
                modifier = Modifier.size(240.dp).background(Color.White).padding(8.dp).align(Alignment.CenterHorizontally))
            Row {
                Boton(Tr("devices.copy"), Modifier.weight(1f)) {
                    copia(c, cu)
                    Toast.makeText(c, Tr("add.copied"), Toast.LENGTH_SHORT).show()
                }
                Boton(Tr("common.cancel"), Modifier.weight(1f).padding(start = 6.dp)) { red.cancelaVinculo(); codigoUnir = null }
            }
        }
    }

    aviso?.let { Text(it, color = paleta.texto, fontSize = 13.sp, modifier = Modifier.fillMaxWidth().padding(top = 6.dp).background(paleta.banda).padding(8.dp)) }

    quitar?.let { (k, n) ->
        AlertDialog(
            onDismissRequest = { quitar = null },
            text = { Text(Tr("devices.unlink_confirm", n)) },
            confirmButton = { TextButton({
                quitar = null
                ambito.launch { withContext(Dispatchers.IO) { red.desvincula(k) }; otraVez++ }
            }) { Text(Tr("devices.unlink")) } },
            dismissButton = { TextButton({ quitar = null }) { Text(Tr("common.cancel")) } },
        )
    }
}
