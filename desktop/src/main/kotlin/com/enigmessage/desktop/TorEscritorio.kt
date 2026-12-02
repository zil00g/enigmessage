/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.desktop

import com.enigmessage.Log
import com.enigmessage.i18n.Tr
import com.enigmessage.tor.Tor
import net.freehaven.tor.control.TorControlConnection
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.Socket
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

// Tor en el escritorio: un proceso propio, no el servicio del sistema, con su carpeta privada.
// Va atado a la app con __OwningControllerProcess y TAKEOWNERSHIP: si la app se cierra o se
// cuelga, Tor se cierra con ella. El control va por un puerto local con cookie.
class TorEscritorio : Tor() {
    private var proceso: Process? = null
    private var sock: Socket? = null

    private val ficheroPuerto get() = File(Rutas.tor, "control-port")
    private val ficheroCookie get() = File(Rutas.tor, "control-cookie")

    override fun torrcExtra(): String = buildString {
        appendLine("DataDirectory ${Rutas.tor.absolutePath}")
        appendLine("ControlPort auto")
        appendLine("ControlPortWriteToFile ${ficheroPuerto.absolutePath}")
        appendLine("CookieAuthentication 1")
        appendLine("CookieAuthFile ${ficheroCookie.absolutePath}")
        appendLine("__OwningControllerProcess ${ProcessHandle.current().pid()}")
        appendLine("AvoidDiskWrites 1")
        binario().parentFile?.let { b ->
            // El Tor de Windows trae al lado sus bases GeoIP
            File(b.parentFile, "data/geoip").takeIf { it.isFile }?.let { appendLine("GeoIPFile ${it.absolutePath}") }
            File(b.parentFile, "data/geoip6").takeIf { it.isFile }?.let { appendLine("GeoIPv6File ${it.absolutePath}") }
        }
    }

    override fun lanza(torrc: String) {
        if (proceso?.isAlive == true) return
        ficheroPuerto.delete()
        val conf = File(Rutas.tor, "torrc").apply { writeText(torrc) }
        val p = ProcessBuilder(binario().absolutePath, "-f", conf.absolutePath, "--ignore-missing-torrc")
            .redirectErrorStream(true)
            .start()
        proceso = p
        // Hay que leer lo que escribe, o Tor se bloquea cuando se llena la tubería
        thread(isDaemon = true, name = "tor-sale") { p.inputStream.bufferedReader().forEachLine { Log.d("tor", it) } }
    }

    override fun abreControl(): TorControlConnection {
        if (proceso?.isAlive != true) throw IOException("Tor se ha cerrado")
        val l = ficheroPuerto.takeIf { it.isFile }?.readText()?.trim() ?: throw IOException("aún no hay puerto de control")
        val puerto = l.substringAfterLast(':').toIntOrNull() ?: throw IOException("puerto de control ilegible")
        val s = Socket(InetAddress.getByName("127.0.0.1"), puerto)
        try {
            val c = TorControlConnection(s)
            c.launchThread(true)
            c.authenticate(ficheroCookie.readBytes())
            c.takeOwnership()
            sock = s
            return c
        } catch (e: Exception) {
            runCatching { s.close() }
            throw e
        }
    }

    override fun apaga() {
        // Con TAKEOWNERSHIP, Tor sale en cuanto pierde el control
        runCatching { sock?.close() }
        sock = null
        proceso?.let { p -> if (!p.waitFor(3, TimeUnit.SECONDS)) p.destroy() }
        proceso = null
    }

    companion object {
        // El que viene con la app (Windows) o el del sistema (el paquete "tor" de Debian, que se
        // actualiza con apt). Nunca uno del PATH, que cualquiera podría cambiar.
        fun binario(): File {
            val dentro = Rutas.recursos?.let { File(it, if (Rutas.windows) "tor/tor.exe" else "tor/tor") }
            return listOfNotNull(dentro, File("/usr/bin/tor"), File("/usr/sbin/tor")).firstOrNull { it.isFile && it.canExecute() }
                ?: throw IOException(Tr(if (Rutas.windows) "tor.missing_windows" else "tor.missing_linux"))
        }
    }
}
