/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.tor

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.os.IBinder
import com.enigmessage.BuildConfig
import net.freehaven.tor.control.TorControlConnection
import org.torproject.jni.TorService
import java.io.File
import java.io.IOException

// Tor en Android: el proceso lo lanza TorService (tor-android) y el control lo llevamos nosotros
// por su socket local. La conexión de control de la librería a veces intenta antes de que exista
// el socket y no reintenta, así que no nos fiamos de ella.
class TorAndroid(private val c: Context) : Tor() {
    @Volatile private var atado = false
    private var sock: LocalSocket? = null

    private val enlace = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {}
        override fun onServiceDisconnected(name: ComponentName?) = para()
    }

    // AvoidDiskWrites: menos escrituras en la memoria del teléfono, que también gastan batería
    override fun torrcExtra(): String = "AvoidDiskWrites 1\n" +
        if (BuildConfig.DEBUG) "Log [rend]info [*]notice file ${File(c.filesDir, "tor-debug.log").absolutePath}\n" else ""

    override fun lanza(torrc: String) {
        val f = TorService.getTorrc(c)
        if (!f.exists() || f.readText() != torrc) f.writeText(torrc)
        if (!atado) atado = c.bindService(Intent(c, TorService::class.java), enlace, Context.BIND_AUTO_CREATE)
    }

    override fun abreControl(): TorControlConnection {
        val ruta = File(c.getDir("TorService", Context.MODE_PRIVATE), "data/ControlSocket")
        if (!ruta.exists()) throw IOException("aún no hay socket de control")
        val s = LocalSocket()
        try {
            s.connect(LocalSocketAddress(ruta.absolutePath, LocalSocketAddress.Namespace.FILESYSTEM))
            val con = TorControlConnection(s.inputStream, s.outputStream)
            con.launchThread(true)
            // El socket está en la carpeta privada de la app
            con.authenticate(ByteArray(0))
            sock = s
            return con
        } catch (e: Exception) {
            runCatching { s.close() }
            throw e
        }
    }

    override fun apaga() {
        runCatching { sock?.close() }
        sock = null
        if (atado) runCatching { c.unbindService(enlace) }
        atado = false
    }
}
