/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.ui.screens

import android.widget.Toast
import androidx.biometric.BiometricManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.enigmessage.data.contenidoAvisos
import com.enigmessage.data.cifraFicheros
import com.enigmessage.data.Contenido
import com.enigmessage.App
import com.enigmessage.crypto.Boveda
import com.enigmessage.crypto.Sodio
import com.enigmessage.data.Huella
import com.enigmessage.i18n.Idioma
import com.enigmessage.i18n.Legal
import com.enigmessage.i18n.Tr
import com.enigmessage.i18n.textoRenovar
import com.enigmessage.service.Servicio
import com.enigmessage.ui.BarraTitulo
import com.enigmessage.ui.Boton
import com.enigmessage.ui.pideHuella
import com.enigmessage.ui.theme.paleta
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun PantallaOpciones(atras: () -> Unit, alCambiar: () -> Unit) {
    val app = App.yo
    val c = LocalContext.current
    val ambito = rememberCoroutineScope()
    val p = app.pref
    var aspecto by remember { mutableStateOf(p.aspecto) }
    var modo by remember { mutableStateOf(p.modo) }
    var bloqueo by remember { mutableStateOf(p.bloqueo) }
    var idioma by remember { mutableStateOf(p.idioma) }
    var licencias by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        BarraTitulo(Tr("contacts.options"), atras = atras)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().navigationBarsPadding().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 560.dp).fillMaxWidth()) {
                Seccion(Tr("settings.appearance"))
                Opcion(Tr("settings.skin_classic"), aspecto == "classic") { aspecto = "classic"; p.aspecto = aspecto; alCambiar() }
                Opcion(Tr("settings.skin_standard"), aspecto == "standard") { aspecto = "standard"; p.aspecto = aspecto; alCambiar() }
                Spacer(Modifier.height(6.dp))
                Opcion(Tr("settings.theme_system"), modo == "system") { modo = "system"; p.modo = modo; alCambiar() }
                Opcion(Tr("settings.theme_light"), modo == "light") { modo = "light"; p.modo = modo; alCambiar() }
                Opcion(Tr("settings.theme_dark"), modo == "dark") { modo = "dark"; p.modo = modo; alCambiar() }

                Seccion(Tr("settings.security"))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(Tr("settings.lock"), color = paleta.texto)
                        Text(Tr("settings.lock_hint"), color = paleta.gris, fontSize = 12.sp)
                    }
                    Switch(bloqueo, { si ->
                        val puede = BiometricManager.from(c).canAuthenticate(
                            BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
                        ) == BiometricManager.BIOMETRIC_SUCCESS
                        if (si && !puede) Toast.makeText(c, Tr("settings.lock_needs_screen_lock"), Toast.LENGTH_LONG).show()
                        else { bloqueo = si; p.bloqueo = si; alCambiar() }
                    })
                }
                if (Huella.hay(c)) EntrarConHuella()
                Text(Tr("settings.screenshots_blocked"), color = paleta.gris, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                FicherosYAvisos(bloqueo)

                Seccion(Tr("settings.scan"))
                Text(Tr("settings.scan_hint"), color = paleta.gris, fontSize = 12.sp)

                SeccionDispositivos()

                Seccion(Tr("settings.connection"))
                Boton(Tr("settings.renew_tor"), Modifier.fillMaxWidth()) {
                    ambito.launch {
                        val falta = withContext(Dispatchers.IO) { runCatching { app.tor.renueva() }.getOrElse { -1 } }
                        if (falta == 0) app.red.cortaTodo()
                        Toast.makeText(c, textoRenovar(falta), Toast.LENGTH_SHORT).show()
                    }
                }
                Spacer(Modifier.height(8.dp))
                Boton(Tr("menu.sign_out"), Modifier.fillMaxWidth()) { Servicio.sal(c) }

                Seccion(Tr("settings.language"))
                Opcion(Tr("settings.theme_system"), idioma == null) { idioma = null; p.idioma = null; alCambiar() }
                Idioma.entries.forEach { i ->
                    Opcion(i.nombre, idioma == i.tag) { idioma = i.tag; p.idioma = i.tag; alCambiar() }
                }

                Seccion(Tr("settings.about"))
                Text("Enigmessage ${c.packageManager.getPackageInfo(c.packageName, 0).versionName}\n" + Legal.COPYRIGHT + "\n\n" +
                    Tr("about.text") + "\n\n" + Tr("about.license"), color = paleta.gris, fontSize = 12.sp)
                Spacer(Modifier.height(8.dp))
                Boton(Tr("about.view_licenses"), Modifier.fillMaxWidth()) { licencias = true }
            }
        }
    }

    if (licencias) {
        AlertDialog(
            onDismissRequest = { licencias = false },
            confirmButton = { TextButton({ licencias = false }) { Text(Tr("common.ok")) } },
            text = { Text(Legal.licencias, fontSize = 11.sp, color = paleta.texto, modifier = Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) },
        )
    }
}

// Cifrar los ficheros guardados y qué enseñan los avisos. Van en la base de datos cifrada.
@Composable
private fun FicherosYAvisos(bloqueo: Boolean) {
    val base = App.yo.sesion?.base ?: return
    var cifra by remember { mutableStateOf(base.cifraFicheros) }
    var avisos by remember { mutableStateOf(base.contenidoAvisos) }
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(Tr("settings.files_encrypt"), color = paleta.texto)
            Text(Tr("settings.files_encrypt_hint"), color = paleta.gris, fontSize = 12.sp)
            Text(Tr("settings.files_encrypt_old_hint"), color = paleta.gris, fontSize = 12.sp)
        }
        Switch(cifra, { si -> cifra = si; base.cifraFicheros = si })
    }
    Text(Tr("settings.notify"), color = paleta.texto, modifier = Modifier.padding(top = 12.dp))
    for ((c, k) in listOf(Contenido.TODO to "settings.notify_all", Contenido.NOMBRE to "settings.notify_name", Contenido.NADA to "settings.notify_none")) {
        Opcion(Tr(k), avisos == c) { avisos = c; base.contenidoAvisos = c }
    }
    Text(Tr("settings.notify_hint"), color = paleta.gris, fontSize = 12.sp)
    // El bloqueo tapa la app, no las notificaciones
    if (bloqueo && avisos == Contenido.TODO) {
        Text(Tr("settings.notify_lock_warning"), color = paleta.peligro, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
    }
    Text(Tr("settings.invisible_hint"), color = paleta.gris, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun Opcion(texto: String, elegida: Boolean, alPulsar: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = alPulsar), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(elegida, alPulsar)
        Text(texto, color = paleta.texto)
    }
}

// Entrar solo con la huella. Para activarlo hace falta la contraseña una vez más.
@Composable
private fun EntrarConHuella() {
    val app = App.yo
    val c = LocalContext.current
    val a = c as? FragmentActivity ?: return
    val ambito = rememberCoroutineScope()
    var puesta by remember { mutableStateOf(Huella.activa(c)) }
    var pidiendo by remember { mutableStateOf(false) }
    var clave by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var ocupado by remember { mutableStateOf(false) }

    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(Tr("settings.bio_unlock"), color = paleta.texto)
            Text(Tr("settings.bio_unlock_hint"), color = paleta.gris, fontSize = 12.sp)
        }
        Switch(puesta, { quiere -> if (quiere) { pidiendo = true; error = null } else { Huella.quita(c); puesta = false } })
    }

    if (pidiendo) {
        fun cierra() { pidiendo = false; clave = "" }
        AlertDialog(
            onDismissRequest = { if (!ocupado) cierra() },
            title = { Text(Tr("settings.bio_unlock")) },
            text = {
                Column {
                    Text(Tr("signin.password"), color = paleta.texto)
                    OutlinedTextField(clave, { clave = it }, singleLine = true, enabled = !ocupado, visualTransformation = PasswordVisualTransformation())
                    error?.let { Text(it, color = paleta.texto, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp)) }
                }
            },
            confirmButton = { TextButton({
                val k = clave.toCharArray()
                clave = ""
                ocupado = true
                ambito.launch {
                    // Se comprueba la contraseña igual que al entrar: si no es la buena, lo guardado no
                    // abriría la base de datos
                    val secreto = withContext(Dispatchers.IO) { runCatching { app.secretoDe(k) }.getOrNull() }
                    k.fill('\u0000')
                    val vale = secreto != null && withContext(Dispatchers.IO) { app.esElSecreto(secreto) }
                    ocupado = false
                    if (!vale) {
                        Sodio.borra(secreto)
                        error = Tr("signin.wrong_password")
                        return@launch
                    }
                    pideHuella(a, Tr("bio.prompt_title"), Huella.cifrador(), bien = { ok ->
                        Huella.guarda(c, ok, secreto!!)
                        Sodio.borra(secreto)
                        puesta = true
                        cierra()
                    }, mal = { m ->
                        Sodio.borra(secreto)
                        error = m
                        if (m == null) cierra()
                    })
                }
            }, enabled = !ocupado && clave.length >= Boveda.MIN_CLAVE) { Text(Tr("bio.enable")) } },
            dismissButton = { TextButton({ cierra() }, enabled = !ocupado) { Text(Tr("common.cancel")) } },
        )
    }
}
