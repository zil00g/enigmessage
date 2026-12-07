/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.enigmessage.App
import com.enigmessage.BuildConfig
import com.enigmessage.data.Estado
import com.enigmessage.i18n.Tr
import com.enigmessage.service.Servicio
import com.enigmessage.ui.screens.PantallaAnadir
import com.enigmessage.ui.screens.PantallaChat
import com.enigmessage.ui.screens.PantallaContactos
import com.enigmessage.ui.screens.PantallaEntrada
import com.enigmessage.ui.screens.PantallaInfo
import com.enigmessage.ui.screens.PantallaOpciones
import com.enigmessage.ui.theme.Aspecto
import com.enigmessage.ui.theme.Modo
import com.enigmessage.ui.theme.Tema
import com.enigmessage.ui.theme.paleta

sealed interface Pantalla {
    data object Contactos : Pantalla
    data class Chat(val id: Long) : Pantalla
    data class Info(val id: Long) : Pantalla
    data class Anadir(val enlace: String = "") : Pantalla
    data object Opciones : Pantalla
}

class Principal : FragmentActivity() {
    private var pantalla by mutableStateOf<Pantalla>(Pantalla.Contactos)
    private var bloqueada by mutableStateOf(false)
    private var modo by mutableStateOf(Modo.SISTEMA)
    private var aspecto by mutableStateOf(Aspecto.CLASICO)
    private var fueraDesde = 0L

    private val app get() = App.yo

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Sin capturas ni grabaciones, y en recientes sale en blanco. Solo la versión de pruebas
        // las deja, para poder revisar la pantalla mientras se trabaja en ella.
        if (!BuildConfig.DEBUG) window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        aplica()
        bloqueada = conBloqueo()
        intent?.let(::abreDe)

        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }

        setContent {
            val idioma by Tr.idioma.collectAsState()
            // Al cambiar de idioma se rehace todo. Árabe y hebreo van de derecha a izquierda.
            key(idioma) {
                CompositionLocalProvider(LocalLayoutDirection provides if (idioma.alReves) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                    Tema(modo, aspecto) {
                        Box(Modifier.fillMaxSize().background(paleta.pincelVentana)) {
                            if (bloqueada) Bloqueo(::desbloquea) else Raiz()
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun Raiz() {
        val enMarcha by Servicio.enMarcha.collectAsState()
        if (!enMarcha || app.sesion == null) {
            PantallaEntrada()
            return
        }
        BackHandler(enabled = pantalla != Pantalla.Contactos) { pantalla = atras(pantalla) }

        BoxWithConstraints(Modifier.fillMaxSize()) {
            // Tableta o móvil tumbado: la lista a la izquierda y la conversación al lado
            val ancho = (maxWidth * 0.36f).coerceIn(300.dp, 420.dp)
            if (maxWidth >= 720.dp) {
                Row(Modifier.fillMaxSize()) {
                    Box(Modifier.width(ancho).fillMaxHeight()) {
                        PantallaContactos(elegido = (pantalla as? Pantalla.Chat)?.id, ve = { pantalla = it })
                    }
                    VerticalDivider(color = paleta.borde)
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        when (val p = pantalla) {
                            Pantalla.Contactos -> Vacio()
                            else -> Detalle(p, ancha = true)
                        }
                    }
                }
            } else {
                when (val p = pantalla) {
                    Pantalla.Contactos -> PantallaContactos(elegido = null, ve = { pantalla = it })
                    else -> Detalle(p, ancha = false)
                }
            }
        }
    }

    @Composable
    private fun Detalle(p: Pantalla, ancha: Boolean) {
        val vuelve = { pantalla = atras(p) }
        when (p) {
            is Pantalla.Chat -> PantallaChat(p.id, ancha, atras = vuelve, ve = { pantalla = it })
            is Pantalla.Info -> PantallaInfo(p.id, atras = vuelve, ve = { pantalla = it })
            is Pantalla.Anadir -> PantallaAnadir(p.enlace, atras = vuelve, ve = { pantalla = it })
            Pantalla.Opciones -> PantallaOpciones(atras = vuelve, alCambiar = ::aplica)
            Pantalla.Contactos -> {}
        }
    }

    private fun atras(p: Pantalla): Pantalla = if (p is Pantalla.Info) Pantalla.Chat(p.id) else Pantalla.Contactos

    @Composable
    private fun Vacio() {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Muneco(Estado.CONECTADO, 96.dp)
            Spacer(Modifier.height(12.dp))
            Text(Tr("main.pick_contact"), color = paleta.gris)
        }
    }

    @Composable
    private fun Bloqueo(abre: () -> Unit) {
        Column(Modifier.fillMaxSize().navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Muneco(Estado.INVISIBLE, 96.dp)
            Spacer(Modifier.height(16.dp))
            Text(Tr("lock.locked"), fontWeight = FontWeight.Bold, color = paleta.texto)
            Spacer(Modifier.height(16.dp))
            Boton(Tr("lock.unlock"), alPulsar = abre)
        }
        LaunchedEffect(Unit) { abre() }
    }

    // El bloqueo solo tapa la pantalla: la sesión sigue abierta por debajo para recibir mensajes y
    // sus claves ya están en memoria. Las claves solo se sacan del Keystore al entrar con huella
    // (Huella.kt), y ahí la huella sí descifra el secreto.
    private fun desbloquea() {
        val con = if (Build.VERSION.SDK_INT >= 30) BIOMETRIC_STRONG or DEVICE_CREDENTIAL else BIOMETRIC_WEAK or DEVICE_CREDENTIAL
        if (BiometricManager.from(this).canAuthenticate(con) != BiometricManager.BIOMETRIC_SUCCESS) {
            sinBloqueo()
            return
        }
        val p = BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                bloqueada = false
            }

            override fun onAuthenticationError(codigo: Int, texto: CharSequence) {
                if (codigo in SIN_FORMA_DE_DESBLOQUEAR) sinBloqueo()
            }
        })
        p.authenticate(BiometricPrompt.PromptInfo.Builder().setTitle(Tr("lock.unlock_title")).setAllowedAuthenticators(con).build())
    }

    // El teléfono ya no tiene con qué desbloquear: se ha quitado el bloqueo de pantalla o no hay
    // sensor. No se abre sin más. Se cierra la sesión, que borra la clave de la memoria, y se
    // vuelve a pedir la contraseña. La sesión se cierra aquí mismo y no solo al pararse el
    // servicio, para que al quitar el bloqueo no se vean los chats ni un instante.
    private fun sinBloqueo() {
        app.pref.bloqueo = false
        app.cierra()
        Servicio.sal(this)
        bloqueada = false
        Toast.makeText(this, Tr("lock.unavailable"), Toast.LENGTH_LONG).show()
    }

    override fun onStop() {
        super.onStop()
        fueraDesde = SystemClock.elapsedRealtime()
        enPantalla = -1
    }

    override fun onStart() {
        super.onStart()
        if (conBloqueo() && fueraDesde != 0L && SystemClock.elapsedRealtime() - fueraDesde > BLOQUEA_TRAS) bloqueada = true
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        abreDe(intent)
    }

    private fun abreDe(i: Intent) {
        // Un enlace de invitación solo rellena el campo: añadir lo decide siempre la persona
        i.data?.toString()?.takeIf { it.startsWith("enigmessage:") && it.length < 400 }?.let {
            pantalla = Pantalla.Anadir(it)
            return
        }
        val id = i.getLongExtra(CONTACTO, -1)
        if (id > 0 && app.sesion?.base?.contacto(id) != null) pantalla = Pantalla.Chat(id)
    }

    // Solo con la sesión abierta: sin ella ya se pide la contraseña
    private fun conBloqueo() = app.pref.bloqueo && app.sesion != null

    private fun aplica() {
        app.ponIdioma()
        modo = when (app.pref.modo) {
            "light" -> Modo.CLARO
            "dark" -> Modo.OSCURO
            else -> Modo.SISTEMA
        }
        aspecto = if (app.pref.aspecto == "standard") Aspecto.ESTANDAR else Aspecto.CLASICO
    }

    companion object {
        const val CONTACTO = "contact"
        private const val BLOQUEA_TRAS = 30_000L

        // Errores de los que no se sale reintentando. Los demás, como cancelar o fallar la
        // huella, dejan la app bloqueada para volver a probar.
        private val SIN_FORMA_DE_DESBLOQUEAR = setOf(
            BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL,
            BiometricPrompt.ERROR_NO_BIOMETRICS,
            BiometricPrompt.ERROR_HW_NOT_PRESENT,
            BiometricPrompt.ERROR_SECURITY_UPDATE_REQUIRED,
        )

        // La conversación que se ve ahora mismo, para no avisar de lo que ya se está leyendo
        @Volatile var enPantalla: Long = -1
    }
}
