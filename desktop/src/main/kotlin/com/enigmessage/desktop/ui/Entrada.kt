/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.desktop.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.enigmessage.crypto.Boveda
import com.enigmessage.crypto.Identidad
import com.enigmessage.data.Base
import com.enigmessage.data.ClaveMala
import com.enigmessage.data.Estado
import com.enigmessage.desktop.EstadoApp
import com.enigmessage.desktop.Rutas
import com.enigmessage.desktop.Sesion
import com.enigmessage.i18n.Tr
import com.enigmessage.i18n.faseTor
import com.enigmessage.tor.EstadoTor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@OptIn(ExperimentalCoroutinesApi::class)
@Composable
fun PantallaEntrada(app: EstadoApp) {
    val ambito = rememberCoroutineScope()
    val boveda = remember { Boveda(Rutas.datos) }
    var primeraVez by remember { mutableStateOf(!boveda.existe) }
    var nombre by remember { mutableStateOf("") }
    var clave by remember { mutableStateOf("") }
    var repite by remember { mutableStateOf("") }
    var estado by remember { mutableStateOf(Estado.CONECTADO) }
    var menu by remember { mutableStateOf(false) }
    var ocupado by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val sesiones = remember { MutableStateFlow<Sesion?>(null) }
    val tor by remember { sesiones.flatMapLatest { it?.tor?.estado ?: flowOf(EstadoTor.Parado) } }.collectAsState(EstadoTor.Parado)

    val vale = ocupado == null && clave.length >= Boveda.MIN_CLAVE && (!primeraVez || (nombre.isNotBlank() && clave == repite))

    fun entra() {
        if (!vale) return
        error = null
        val c = clave.toCharArray()
        clave = ""; repite = ""
        ambito.launch {
            ocupado = Tr("signin.checking_password")
            val s = try {
                withContext(Dispatchers.IO) {
                    val k = if (boveda.existe) boveda.abre(c) else boveda.crea(c)
                    Sesion.abre(k).also { s ->
                        s.red.alDesvincular = app::borraTrasDesvincular
                        if (s.base.perfil() == null) {
                            val id = Identidad.nueva()
                            s.base.creaPerfil(nombre.trim().ifBlank { Tr("chat.me") }, id.publica, id.secreta)
                        }
                        s.base.cambiaPerfil(estado = estado)
                    }
                }
            } catch (e: ClaveMala) {
                error = Tr("signin.wrong_password")
                ocupado = null
                return@launch
            } catch (e: Exception) {
                error = e.message ?: e.javaClass.simpleName
                ocupado = null
                return@launch
            } finally {
                c.fill('\u0000')
            }
            primeraVez = false
            app.sesion = s
            sesiones.value = s
            ocupado = Tr("signin.connecting_tor_plain")
            try {
                withContext(Dispatchers.IO) { s.conecta() }
                app.conectado = true
            } catch (e: Exception) {
                error = Tr("signin.tor_failed", e.message ?: e.javaClass.simpleName)
                app.sal()
                sesiones.value = null
            }
            ocupado = null
        }
    }

    val marca: @Composable () -> Unit = {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (ocupado != null) Girando() else Image(parInicio(), "Enigmessage", Modifier.size(156.dp, 102.dp))
            Spacer(Modifier.height(10.dp))
            Text("Enigmessage", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = paleta.grupo)
            Text(Tr("app.tagline"), color = paleta.gris, fontSize = 12.sp)
        }
    }
    val formulario: @Composable ColumnScope.() -> Unit = {
        if (primeraVez) {
            Text(Tr("signin.choose_name"), color = paleta.texto, fontSize = 13.sp)
            OutlinedTextField(nombre, { nombre = it.take(Base.MAX_NOMBRE) }, singleLine = true, modifier = Modifier.fillMaxWidth(), enabled = ocupado == null)
            Spacer(Modifier.height(10.dp))
        }
        Text(if (primeraVez) Tr("signin.choose_password", Boveda.MIN_CLAVE) else Tr("signin.password"), color = paleta.texto, fontSize = 13.sp)
        OutlinedTextField(clave, { clave = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            visualTransformation = PasswordVisualTransformation(), enabled = ocupado == null,
            keyboardActions = KeyboardActions(onDone = { entra() }))
        if (primeraVez) {
            Spacer(Modifier.height(6.dp))
            Text(Tr("signin.repeat"), color = paleta.texto, fontSize = 13.sp)
            OutlinedTextField(repite, { repite = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                visualTransformation = PasswordVisualTransformation(), enabled = ocupado == null,
                isError = repite.isNotEmpty() && repite != clave)
            Spacer(Modifier.height(6.dp))
            Text(Tr("signin.password_note"), color = paleta.gris, fontSize = 11.sp)
        }
        Spacer(Modifier.height(12.dp))

        Text(Tr("signin.status"), color = paleta.texto, fontSize = 13.sp)
        Box {
            Row(
                Modifier.fillMaxWidth().border(1.dp, paleta.borde, RoundedCornerShape(paleta.esquina))
                    .clickable(enabled = ocupado == null) { menu = true }.padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Muneco(estado, 18.dp)
                Text(estado.texto, Modifier.padding(start = 8.dp).weight(1f), color = colorDe(estado), fontSize = 13.sp)
                Text("▾", color = paleta.texto)
            }
            DropdownMenu(menu, { menu = false }) {
                listOf(Estado.CONECTADO, Estado.OCUPADO, Estado.AUSENTE, Estado.INVISIBLE).forEach { e ->
                    DropdownMenuItem(text = { Text(e.texto) }, leadingIcon = { Muneco(e, 18.dp) }, onClick = { estado = e; menu = false })
                }
            }
        }
        Spacer(Modifier.height(16.dp))

        ocupado?.let { m ->
            val t = tor
            Text(if (t is EstadoTor.Arrancando) "$m ${t.tanto}%" else m, color = paleta.texto, fontSize = 13.sp)
            Spacer(Modifier.height(4.dp))
            if (t is EstadoTor.Arrancando) {
                LinearProgressIndicator(progress = { t.tanto / 100f }, modifier = Modifier.fillMaxWidth())
                Text(faseTor(t.fase), color = paleta.gris, fontSize = 11.sp)
            } else {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }
        (error ?: app.aviso)?.let {
            Text(it, color = paleta.texto, fontSize = 13.sp, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).border(1.dp, paleta.borde).padding(8.dp))
        }
        if (ocupado == null) {
            Boton(if (primeraVez) Tr("signin.create_and_sign_in") else Tr("signin.sign_in"), Modifier.fillMaxWidth(), activo = vale, alPulsar = ::entra)
        }
    }

    Column(Modifier.fillMaxSize()) {
        BarraTitulo("Enigmessage")
        // Ancha: el emblema a un lado y el formulario al otro. Estrecha: uno encima del otro.
        BoxWithConstraints(Modifier.fillMaxSize()) {
            if (maxWidth >= 720.dp) {
                Row(Modifier.fillMaxSize().padding(24.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { marca() }
                    Spacer(Modifier.width(24.dp))
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), content = formulario)
                }
            } else {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(Modifier.height(12.dp))
                    marca()
                    Spacer(Modifier.height(20.dp))
                    Column(Modifier.fillMaxWidth(), content = formulario)
                }
            }
        }
    }
}

// Las dos cabezas dando vueltas una alrededor de la otra mientras entra
@Composable
private fun Girando() {
    val t = rememberInfiniteTransition(label = "entrada")
    val giro by t.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "giro")
    Box(Modifier.size(160.dp, 116.dp), contentAlignment = Alignment.Center) {
        for (i in 0..1) {
            val a = giro + i * PI.toFloat()
            val k = 0.8f + 0.2f * sin(a)
            Image(if (i == 0) cabezaMorada() else cabezaBlanca(), null,
                Modifier.size(60.dp, 54.dp).offset((cos(a) * 26).dp, (sin(a) * 9).dp).graphicsLayer { scaleX = k; scaleY = k })
        }
    }
}
