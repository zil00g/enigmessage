/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.enigmessage.App
import com.enigmessage.R
import com.enigmessage.crypto.Boveda
import com.enigmessage.crypto.Sodio
import com.enigmessage.data.Base
import com.enigmessage.data.ClaveMala
import com.enigmessage.data.Estado
import com.enigmessage.data.Huella
import com.enigmessage.i18n.Tr
import com.enigmessage.i18n.faseTor
import com.enigmessage.service.Servicio
import com.enigmessage.tor.EstadoTor
import com.enigmessage.ui.BarraTitulo
import com.enigmessage.ui.Boton
import com.enigmessage.ui.Muneco
import com.enigmessage.ui.colorDe
import com.enigmessage.ui.pideHuella
import com.enigmessage.ui.theme.paleta
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun PantallaEntrada() {
    val app = App.yo
    val c = LocalContext.current
    val ambito = rememberCoroutineScope()
    val tor by app.tor.estado.collectAsState()
    var primeraVez by remember { mutableStateOf(!app.boveda.existe && app.sesion == null) }
    var nombre by remember { mutableStateOf("") }
    var clave by remember { mutableStateOf("") }
    var repite by remember { mutableStateOf("") }
    var estado by remember { mutableStateOf(Estado.CONECTADO) }
    var menu by remember { mutableStateOf(false) }
    var mirando by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val entrando = mirando || tor is EstadoTor.Arrancando || tor is EstadoTor.Listo
    // Si la sesión sigue abierta, por ejemplo tras un fallo de Tor, no hace falta pedir otra vez la contraseña
    val pideClave = app.sesion == null
    val vale = !entrando && (!pideClave || clave.length >= Boveda.MIN_CLAVE) && (!primeraVez || (nombre.isNotBlank() && clave == repite))
    val a = c as? FragmentActivity
    var conHuella by remember { mutableStateOf(pideClave && Huella.activa(c) && Huella.hay(c)) }
    // Después de entrar con la contraseña: lo que sale de ella, mientras se ofrece activar la huella
    var ofrece by remember { mutableStateOf<ByteArray?>(null) }

    fun conecta() {
        primeraVez = false
        Servicio.arranca(c)
    }

    fun entraConHuella() {
        val ci = Huella.descifrador(c)
        if (ci == null || a == null) {
            conHuella = false
            error = Tr("bio.invalidated")
            return
        }
        pideHuella(a, Tr("bio.prompt_title"), ci, bien = { ok ->
            ambito.launch {
                mirando = true
                error = null
                try {
                    withContext(Dispatchers.IO) {
                        app.abreConSecreto(Huella.recupera(c, ok))
                        app.base.cambiaPerfil(estado = estado)
                    }
                    conecta()
                } catch (e: Exception) {
                    // Si lo guardado ya no abre la base de datos no sirve: se vuelve a la contraseña
                    Huella.quita(c)
                    conHuella = false
                    error = Tr("bio.invalidated")
                } finally {
                    mirando = false
                }
            }
        }, mal = { m -> if (m != null) error = m })
    }

    LaunchedEffect(Unit) { if (conHuella) entraConHuella() }

    fun entra() {
        if (!vale) return
        error = null
        val k = clave.toCharArray()
        clave = ""; repite = ""
        ambito.launch {
            mirando = true
            try {
                val ofrecer = a != null && !app.pref.huellaOfrecida && !Huella.activa(c) && Huella.hay(c)
                val s = withContext(Dispatchers.IO) {
                    val g = if (app.sesion == null) app.abre(k, if (primeraVez) nombre else null, guardaSecreto = ofrecer) else null
                    app.base.cambiaPerfil(estado = estado)
                    g
                }
                if (s != null) ofrece = s else conecta()
            } catch (e: ClaveMala) {
                error = Tr("signin.wrong_password")
            } catch (e: Exception) {
                error = e.message ?: e.javaClass.simpleName
            } finally {
                k.fill('\u0000')
                mirando = false
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        BarraTitulo("Enigmessage")
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(24.dp))
            if (entrando) Girando() else Image(painterResource(R.drawable.signin_pair), "Enigmessage", Modifier.size(168.dp, 110.dp))
            Spacer(Modifier.height(16.dp))
            Text("Enigmessage", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = paleta.grupo)
            Text(Tr("app.tagline"), color = paleta.gris, fontSize = 13.sp)
            Spacer(Modifier.height(28.dp))

            Column(Modifier.widthIn(max = 420.dp).fillMaxWidth()) {
                if (primeraVez) {
                    Text(Tr("signin.choose_name"), color = paleta.texto)
                    OutlinedTextField(nombre, { nombre = it.take(Base.MAX_NOMBRE) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text(Tr("signin.your_name")) }, enabled = !entrando)
                    Spacer(Modifier.height(4.dp))
                    Text(Tr("signin.identity_note_phone"), color = paleta.gris, fontSize = 12.sp)
                    Spacer(Modifier.height(12.dp))
                }
                if (pideClave) {
                    Text(if (primeraVez) Tr("signin.choose_password", Boveda.MIN_CLAVE) else Tr("signin.password"), color = paleta.texto)
                    OutlinedTextField(clave, { clave = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        visualTransformation = PasswordVisualTransformation(), enabled = !entrando,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { entra() }))
                }
                if (primeraVez) {
                    Spacer(Modifier.height(6.dp))
                    Text(Tr("signin.repeat"), color = paleta.texto)
                    OutlinedTextField(repite, { repite = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        visualTransformation = PasswordVisualTransformation(), enabled = !entrando,
                        isError = repite.isNotEmpty() && repite != clave,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                    Spacer(Modifier.height(6.dp))
                    Text(Tr("signin.password_note_phone"), color = paleta.gris, fontSize = 12.sp)
                }
                Spacer(Modifier.height(16.dp))

                Text(Tr("signin.status"), color = paleta.texto)
                Box {
                    Row(
                        Modifier.fillMaxWidth().border(1.dp, paleta.borde, RoundedCornerShape(paleta.esquina))
                            .clickable(enabled = !entrando) { menu = true }.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Muneco(estado, 20.dp)
                        Text(estado.texto, Modifier.padding(start = 8.dp).weight(1f), color = colorDe(estado))
                        Text("▾", color = paleta.texto)
                    }
                    DropdownMenu(menu, { menu = false }) {
                        listOf(Estado.CONECTADO, Estado.OCUPADO, Estado.AUSENTE, Estado.INVISIBLE).forEach { e ->
                            DropdownMenuItem(text = { Text(e.texto) }, leadingIcon = { Muneco(e, 20.dp) }, onClick = { estado = e; menu = false })
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))

                when (val t = tor) {
                    is EstadoTor.Arrancando -> {
                        Text(Tr("signin.connecting_tor", t.tanto), color = paleta.texto)
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(progress = { t.tanto / 100f }, modifier = Modifier.fillMaxWidth())
                        if (t.fase.isNotBlank()) Text(faseTor(t.fase), color = paleta.gris, fontSize = 11.sp)
                    }
                    is EstadoTor.Listo -> Text(Tr("signin.publishing"), color = paleta.texto)
                    is EstadoTor.Fallo -> Text(Tr("signin.tor_failed", t.texto), color = paleta.texto, modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp))
                    EstadoTor.Parado -> if (mirando) Text(Tr("signin.checking_password"), color = paleta.texto)
                }
                error?.let { Text(it, color = paleta.texto, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).background(paleta.peligro).padding(8.dp)) }

                if (!entrando) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)) {
                        Boton(if (primeraVez) Tr("signin.create_and_sign_in") else Tr("signin.sign_in"), activo = vale, alPulsar = ::entra)
                        if (conHuella) Boton(Tr("bio.unlock_button"), alPulsar = ::entraConHuella)
                    }
                }
            }
        }
    }

    ofrece?.let { s ->
        fun acaba() {
            Sodio.borra(s)
            ofrece = null
            app.pref.huellaOfrecida = true
            conecta()
        }
        AlertDialog(
            onDismissRequest = {},
            title = { Text(Tr("bio.offer_title")) },
            text = { Text(Tr("bio.offer_text")) },
            confirmButton = { TextButton({
                val ci = runCatching { Huella.cifrador() }.getOrNull()
                if (ci == null || a == null) acaba()
                else pideHuella(a, Tr("bio.prompt_title"), ci, bien = { ok ->
                    runCatching { Huella.guarda(c, ok, s) }
                    acaba()
                }, mal = { acaba() })
            }) { Text(Tr("bio.enable")) } },
            dismissButton = { TextButton(::acaba) { Text(Tr("bio.not_now")) } },
        )
    }
}

// Las dos cabezas dando vueltas una alrededor de la otra mientras entra
@Composable
private fun Girando() {
    val t = rememberInfiniteTransition(label = "entrada")
    val giro by t.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "giro")
    Box(Modifier.size(172.dp, 124.dp), contentAlignment = Alignment.Center) {
        for (i in 0..1) {
            val g = giro + i * PI.toFloat()
            val k = 0.8f + 0.2f * sin(g)
            Image(painterResource(if (i == 0) R.drawable.head_purple else R.drawable.head_white), null,
                Modifier.size(66.dp, 60.dp).offset((cos(g) * 28).dp, (sin(g) * 10).dp).graphicsLayer { scaleX = k; scaleY = k })
        }
    }
}
