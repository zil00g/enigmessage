/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.enigmessage.crypto.Boveda
import com.enigmessage.crypto.Identidad
import com.enigmessage.crypto.Sodio
import com.enigmessage.data.Base
import com.enigmessage.data.Huella
import com.enigmessage.data.Llavero
import com.enigmessage.data.SqlAndroid
import com.enigmessage.i18n.Idioma
import com.enigmessage.i18n.Tr
import com.enigmessage.net.Red
import com.enigmessage.scan.Amenazas
import com.enigmessage.service.Servicio
import com.enigmessage.tor.Tor
import com.enigmessage.tor.TorAndroid
import com.goterl.lazysodium.LazySodiumAndroid
import com.goterl.lazysodium.SodiumAndroid
import java.security.MessageDigest
import java.util.Locale

// Lo que hay mientras la sesión está abierta: la base de datos abierta y las conexiones
class Sesion(val base: Base, tor: Tor, app: App) {
    val red = Red(app.filesDir, base, tor, Amenazas(tor))
}

class App : Application() {
    lateinit var tor: Tor private set
    lateinit var pref: Preferencias private set

    // Argon2id con 256 MB: lo más que aguanta un móvil sin quedarse sin memoria
    val boveda by lazy { Boveda(filesDir, pasadas = 3, memoria = 256L * 1024 * 1024) }

    @Volatile var sesion: Sesion? = null
        private set

    val base: Base get() = sesion?.base ?: error("no hay sesión abierta")
    val red: Red get() = sesion?.red ?: error("no hay sesión abierta")

    override fun onCreate() {
        super.onCreate()
        yo = this
        Sodio.pon(LazySodiumAndroid(SodiumAndroid()))
        if (BuildConfig.DEBUG) Log.salida = { e, t, x -> android.util.Log.d(e, t, x) }

        pref = Preferencias(this)
        ponIdioma()
        tor = TorAndroid(this)

        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CANAL_SERVICIO, Tr("channel.service"), NotificationManager.IMPORTANCE_MIN))
        nm.createNotificationChannel(NotificationChannel(CANAL_MENSAJES, Tr("channel.messages"), NotificationManager.IMPORTANCE_HIGH))
    }

    // Abre la sesión con la contraseña. Con [guardaSecreto] devuelve una copia de lo que sale de
    // ella, para poder activar la huella; quien la reciba la tiene que borrar al acabar.
    // Si la contraseña no es la buena salta ClaveMala.
    fun abre(clave: CharArray, nombreNuevo: String?, guardaSecreto: Boolean = false): ByteArray? {
        val secreto = if (boveda.existe) boveda.abre(clave) else boveda.crea(clave)
        val copia = if (guardaSecreto) secreto.copyOf() else null
        try {
            entra(secreto, nombreNuevo)
        } catch (e: Exception) {
            Sodio.borra(copia)
            throw e
        }
        return copia
    }

    // Con el secreto de la contraseña que guarda la huella (ver Huella)
    fun abreConSecreto(secreto: ByteArray) = entra(secreto, null)

    // Comprueba la contraseña sin abrir nada y devuelve lo que sale de ella
    fun secretoDe(clave: CharArray): ByteArray = boveda.abre(clave)

    // Resumen del secreto con que se abrió la sesión: así se puede comprobar la contraseña al
    // activar la huella sin volver a abrir la base de datos ni guardar nada
    private var prueba: ByteArray? = null

    // Estas mezclas ya están guardadas así en los teléfonos: no se pueden cambiar
    private fun pruebaDe(secreto: ByteArray) = Sodio.pegado("ENIG-check".toByteArray(), secreto)

    fun esElSecreto(secreto: ByteArray): Boolean = prueba?.let { MessageDigest.isEqual(it, pruebaDe(secreto)) } == true

    // La clave de la base de datos mezcla la contraseña (Argon2id) con un secreto del Keystore del
    // teléfono: quien copie los datos no puede probar contraseñas en otro sitio, y quien tenga el
    // teléfono no abre nada sin la contraseña
    private fun entra(secreto: ByteArray, nombreNuevo: String?) {
        val p = pruebaDe(secreto)
        val disp = Llavero.claveBase(this)
        val k = Sodio.pegado("ENIG-db-android".toByteArray(), secreto, disp)
        Sodio.borra(secreto)
        Sodio.borra(disp)
        val b = Base(SqlAndroid(this, k))
        if (b.perfil() == null) {
            val id = Identidad.nueva()
            b.creaPerfil(nombreNuevo?.trim()?.ifBlank { null } ?: Tr("chat.me"), id.publica, id.secreta)
        }
        sesion = Sesion(b, tor, this).also { it.red.alDesvincular = ::borraTrasDesvincular }
        prueba = p
    }

    // Cierra la sesión: la base de datos se cierra y su clave se va de la memoria
    fun cierra() {
        sesion?.let { s ->
            runCatching { s.red.para() }
            runCatching { s.base.cierra() }
        }
        sesion = null
        prueba = null
    }

    // El principal ha desvinculado este teléfono y la cuenta ya está vacía: fuera también la base
    // de datos, la contraseña y las claves del Keystore. Sin ellas, lo que quede en la memoria no se
    // puede descifrar. La próxima vez la app arranca como recién instalada.
    private fun borraTrasDesvincular() {
        cierra()
        deleteDatabase("enigmessage.db")
        boveda.olvida()
        Llavero.olvida(this)
        Huella.quita(this)
        pref.huellaOfrecida = false
        Servicio.sal(this)
    }

    fun ponIdioma() {
        Tr.usa(Idioma.de(pref.idioma) ?: Idioma.delSistema(Locale.getDefault()))
    }

    companion object {
        const val CANAL_SERVICIO = "service"
        const val CANAL_MENSAJES = "messages"
        lateinit var yo: App private set
    }
}
