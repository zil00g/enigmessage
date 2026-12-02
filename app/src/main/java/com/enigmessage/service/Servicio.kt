/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.service

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.enigmessage.data.contenidoAvisos
import com.enigmessage.data.aviso
import com.enigmessage.App
import com.enigmessage.R
import com.enigmessage.i18n.Tr
import com.enigmessage.net.Suceso
import com.enigmessage.tor.EstadoTor
import com.enigmessage.ui.Avisos
import com.enigmessage.ui.Principal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

// Mantiene Tor y las conexiones vivas con la app en segundo plano, para seguir recibiendo
// mensajes aunque esté cerrada.
class Servicio : LifecycleService() {
    private val app get() = App.yo

    // Al pasar de WiFi a datos, o al volver de un corte, las conexiones por Tor se quedan muertas y
    // la espera entre intentos puede tener a los contactos varios minutos fuera. En cuanto vuelve
    // la red se hace lo mismo que el botón "Renovar conexión Tor": circuitos nuevos y a llamar ya.
    private val conectividad by lazy { getSystemService(ConnectivityManager::class.java) }
    @Volatile private var habiaRed = true
    private val alCambiarRed = object : ConnectivityManager.NetworkCallback() {
        override fun onLost(network: Network) { habiaRed = false }
        override fun onAvailable(network: Network) {
            // onAvailable también salta al registrarse: solo se hace algo si venía de un corte
            val vuelve = !habiaRed
            habiaRed = true
            if (!vuelve || !enMarcha.value) return
            lifecycleScope.launch(Dispatchers.IO) {
                runCatching { app.tor.renueva() }
                runCatching { app.red.cortaTodo() }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        ServiceCompat.startForeground(this, ID_FIJA, fija(Tr("service.connecting")),
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
        if (app.sesion == null) {
            stopSelf()
            return
        }

        lifecycleScope.launch {
            try {
                app.tor.arranca()
                app.red.arranca()
                enMarcha.value = true
            } catch (e: Exception) {
                app.tor.falla(e.message ?: e.javaClass.simpleName)
            }
        }
        lifecycleScope.launch {
            app.tor.estado.collect { e ->
                val t = when (e) {
                    is EstadoTor.Listo -> Tr("service.signed_in")
                    is EstadoTor.Arrancando -> Tr("signin.connecting_tor", e.tanto)
                    is EstadoTor.Fallo -> Tr("contacts.tor_offline")
                    EstadoTor.Parado -> Tr("service.connecting")
                }
                avisa(ID_FIJA, fija(t))
            }
        }
        lifecycleScope.launch { app.red.sucesos.collect(::llega) }
        runCatching { conectividad?.registerDefaultNetworkCallback(alCambiarRed) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent?.action == SALIR) stopSelf()
        // Sin la contraseña no se abre la base de datos: si Android mata el proceso, el servicio
        // no vuelve solo y hay que entrar otra vez
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        runCatching { conectividad?.unregisterNetworkCallback(alCambiarRed) }
        app.cierra()
        app.tor.para()
        enMarcha.value = false
        super.onDestroy()
    }

    private val ultimaCampana = HashMap<Long, Long>()

    private fun llega(e: Suceso) {
        if (e is Suceso.Vinculado || e is Suceso.Desvinculado) {
            avisa(ID_DISPOSITIVOS, NotificationCompat.Builder(this, App.CANAL_MENSAJES).setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(getString(R.string.app_name))
                .setContentText(Tr(if (e is Suceso.Vinculado) "devices.linked" else "devices.unlinked"))
                .setAutoCancel(true).build())
            return
        }
        if (e is Suceso.Campana) {
            val ahora = System.currentTimeMillis()
            if (ahora - (ultimaCampana[e.contacto] ?: 0) < ENTRE_CAMPANAS) return
            ultimaCampana[e.contacto] = ahora
        }
        val id = deQuien(e)
        if (Principal.enPantalla == id) {
            if (e is Suceso.Campana) Avisos.campana(this)
            return
        }
        val nombre = app.base.contacto(id)?.nombre ?: "?"
        val t = when (e) {
            is Suceso.Texto -> e.texto
            is Suceso.Campana -> Tr("notify.bell", nombre)
            is Suceso.Fichero -> Tr("notify.file", e.nombre)
            is Suceso.Solicitud -> Tr("notify.request", nombre)
            Suceso.Vinculado, Suceso.Desvinculado -> return
        }
        if (e is Suceso.Campana) Avisos.campana(this) else Avisos.nuevo(this)
        // Lo que se enseña depende de la opción: todo, solo quién, o nada
        val (titulo, texto) = aviso(app.base.contenidoAvisos,
            if (e is Suceso.Solicitud) getString(R.string.app_name) else Tr("notify.says", nombre), t)
        val n = NotificationCompat.Builder(this, App.CANAL_MENSAJES)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(titulo)
            .setContentText(texto)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(
                NotificationCompat.Builder(this, App.CANAL_MENSAJES).setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle(getString(R.string.app_name)).setContentText(Tr("notify.new_message")).build()
            )
            .setContentIntent(abreChat(id))
            .build()
        avisa(id.toInt() + 1000, n)
    }

    private fun deQuien(e: Suceso) = when (e) {
        is Suceso.Texto -> e.contacto
        is Suceso.Campana -> e.contacto
        is Suceso.Fichero -> e.contacto
        is Suceso.Solicitud -> e.contacto
        Suceso.Vinculado, Suceso.Desvinculado -> -1L
    }

    private fun abreChat(id: Long): PendingIntent = PendingIntent.getActivity(
        this, id.toInt(),
        Intent(this, Principal::class.java).putExtra(Principal.CONTACTO, id)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun fija(t: String): Notification = NotificationCompat.Builder(this, App.CANAL_SERVICIO)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentTitle(getString(R.string.app_name))
        .setContentText(t)
        .setOngoing(true)
        .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, Principal::class.java), PendingIntent.FLAG_IMMUTABLE))
        .addAction(0, Tr("menu.sign_out"),
            PendingIntent.getService(this, 1, Intent(this, Servicio::class.java).setAction(SALIR), PendingIntent.FLAG_IMMUTABLE))
        .build()

    @Suppress("MissingPermission")
    private fun avisa(id: Int, n: Notification) {
        if (NotificationManagerCompat.from(this).areNotificationsEnabled()) NotificationManagerCompat.from(this).notify(id, n)
    }

    companion object {
        private const val ID_FIJA = 1
        private const val ID_DISPOSITIVOS = 2
        private const val ENTRE_CAMPANAS = 5_000L
        private const val SALIR = "com.enigmessage.SIGN_OUT"
        val enMarcha = MutableStateFlow(false)

        fun arranca(c: Context) {
            c.startForegroundService(Intent(c, Servicio::class.java))
        }

        fun sal(c: Context) {
            c.startService(Intent(c, Servicio::class.java).setAction(SALIR))
        }
    }
}
