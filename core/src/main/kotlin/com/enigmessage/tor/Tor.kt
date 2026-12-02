/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.tor

import com.enigmessage.Log
import com.enigmessage.i18n.Tr
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import net.freehaven.tor.control.TorControlCommands
import net.freehaven.tor.control.TorControlConnection
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket

sealed interface EstadoTor {
    data object Parado : EstadoTor
    data class Arrancando(val tanto: Int, val fase: String) : EstadoTor
    data object Listo : EstadoTor
    data class Fallo(val texto: String) : EstadoTor
}

// Lo de Tor que es igual en todas partes: arrancar, el servicio onion, circuitos nuevos y
// conexiones SOCKS5 a otros .onion. Cada plataforma solo dice cómo se lanza y cómo se le habla.
abstract class Tor {
    private val estado0 = MutableStateFlow<EstadoTor>(EstadoTor.Parado)
    val estado: StateFlow<EstadoTor> = estado0

    @Volatile private var con: TorControlConnection? = null
    @Volatile private var socks = 0
    @Volatile private var http = 0
    private var ultimoNewnym = 0L

    // Lanza Tor con este torrc, sin esperar a que arranque
    protected abstract fun lanza(torrc: String)

    // Abre y autentica la conexión de control. Puede fallar mientras Tor arranca.
    protected abstract fun abreControl(): TorControlConnection

    protected abstract fun apaga()

    // Lo que la plataforma necesite añadir al torrc: puerto de control, logs…
    protected open fun torrcExtra(): String = ""

    protected val control: TorControlConnection
        get() = con ?: throw IOException(Tr("tor.not_running"))

    suspend fun arranca() {
        if (con == null) {
            estado0.value = EstadoTor.Arrancando(0, Tr("tor.starting"))
            lanza(torrc())
            // Se reintenta hasta que Tor escuche: según el sistema tarda más o menos
            con = withTimeoutOrNull(60_000) {
                var c: TorControlConnection? = null
                while (c == null) {
                    c = runCatching { abreControl() }.getOrNull()
                    if (c == null) delay(300)
                }
                c
            } ?: throw IOException(Tr("tor.could_not_start"))
        }
        withTimeout(5 * 60_000) {
            while (true) {
                val f = control.getInfo("status/bootstrap-phase")
                val tanto = Regex("PROGRESS=(\\d+)").find(f)?.groupValues?.get(1)?.toInt() ?: 0
                if (tanto >= 100) break
                estado0.value = EstadoTor.Arrancando(tanto, Regex("SUMMARY=\"([^\"]*)\"").find(f)?.groupValues?.get(1) ?: "")
                delay(500)
            }
        }
        socks = puerto("net/listeners/socks")
        http = puerto("net/listeners/httptunnel")
        estado0.value = EstadoTor.Listo
    }

    private fun torrc() = buildString {
        // ExtendedErrors: el SOCKS dice por qué falla una conexión a un .onion (0xF0-0xF7)
        appendLine("SocksPort auto ExtendedErrors IsolateSOCKSAuth")
        appendLine("HTTPTunnelPort auto")
        appendLine("SafeLogging 1")
        append(torrcExtra())
    }

    // Llega algo como "127.0.0.1:43521", con comillas
    private fun puerto(clave: String): Int =
        control.getInfo(clave).trim().trim('"').substringAfterLast(':').toIntOrNull() ?: throw IOException("Tor no tiene $clave")

    fun para() {
        con = null
        socks = 0
        http = 0
        runCatching { apaga() }
        estado0.value = EstadoTor.Parado
    }

    fun falla(t: String) {
        estado0.value = EstadoTor.Fallo(t)
    }

    // Publica el onion apuntando a [puerto]. Sin clave crea una nueva.
    // Devuelve la dirección sin ".onion" y la clave privada para guardarla.
    open fun publica(clave: String?, puerto: Int): Pair<String, String> {
        val r = control.addOnion(clave ?: "NEW:ED25519-V3", mapOf(PUERTO to "127.0.0.1:$puerto"), null)
        val dir = r[TorControlCommands.HS_ADDRESS] ?: throw IOException("Tor no devolvió la dirección onion")
        // Viene como "ED25519-V3:<base64>", lo mismo que acepta ADD_ONION
        return dir to (r[TorControlCommands.HS_PRIVKEY] ?: clave!!)
    }

    open fun retira(dir: String) {
        control.delOnion(dir)
    }

    // El botón "Renovar conexión Tor". Tor solo lo acepta cada 10 s o así:
    // devuelve los segundos que faltan, o 0 si se ha hecho.
    fun renueva(): Int {
        val ahora = System.nanoTime() / 1_000_000
        val falta = CADA_NEWNYM - (ahora - ultimoNewnym)
        if (ultimoNewnym != 0L && falta > 0) return ((falta + 999) / 1000).toInt()
        control.signal("NEWNYM")
        ultimoNewnym = ahora
        Log.d(ETIQUETA, "NEWNYM enviado")
        return 0
    }

    // Puerto HTTP CONNECT de Tor: por ahí van las consultas de hashes, para no dar la IP
    open fun puertoHttp(): Int = http.takeIf { it > 0 } ?: throw IOException(Tr("tor.not_ready"))

    // Conexión TCP a otro .onion por el SOCKS5 de Tor. [aparte] es distinto para cada contacto:
    // Tor separa los circuitos por el usuario SOCKS, así ni el nodo de guardia puede ligar a dos contactos.
    open fun conecta(onion: String, aparte: String, espera: Int = 120_000): Socket {
        val p = socks.takeIf { it > 0 } ?: throw IOException(Tr("tor.not_ready"))
        val s = Socket()
        try {
            s.connect(InetSocketAddress("127.0.0.1", p), 10_000)
            s.soTimeout = espera
            val sale = DataOutputStream(s.getOutputStream())
            val entra = DataInputStream(s.getInputStream())
            // Usuario y clave de SOCKS (RFC 1929). Tor no los comprueba, solo separa circuitos con ellos.
            sale.write(byteArrayOf(5, 1, 2)); sale.flush()
            if (entra.readByte() != 5.toByte() || entra.readByte() != 2.toByte()) throw IOException("SOCKS: método rechazado")
            val u = aparte.toByteArray(Charsets.US_ASCII).let { if (it.size > 255) it.copyOf(255) else it }
            sale.writeByte(1); sale.writeByte(u.size); sale.write(u); sale.writeByte(0); sale.flush()
            if (entra.readByte() != 1.toByte() || entra.readByte() != 0.toByte()) throw IOException("SOCKS: autenticación rechazada")
            val host = "$onion.onion".toByteArray(Charsets.US_ASCII)
            sale.write(byteArrayOf(5, 1, 0, 3, host.size.toByte())); sale.write(host); sale.writeShort(PUERTO); sale.flush()
            val r = ByteArray(4).also { entra.readFully(it) }
            if (r[1] != 0.toByte()) throw IOException(fallo(r[1].toInt() and 0xff))
            when (r[3].toInt()) {
                1 -> entra.readFully(ByteArray(4 + 2))
                4 -> entra.readFully(ByteArray(16 + 2))
                3 -> entra.readFully(ByteArray((entra.readByte().toInt() and 0xff) + 2))
            }
            s.soTimeout = 0
            return s
        } catch (e: Exception) {
            runCatching { s.close() }
            throw e
        }
    }

    private fun fallo(c: Int) = when (c) {
        0xF0 -> Tr("tor.err.offline")
        0xF1, 0xF6 -> Tr("tor.err.bad_address")
        0xF2, 0xF3 -> Tr("tor.err.unreachable_tor")
        0x04 -> Tr("tor.err.unreachable")
        0x06 -> Tr("tor.err.timeout")
        else -> Tr("tor.err.other", c)
    }

    companion object {
        const val PUERTO = 7778
        private const val CADA_NEWNYM = 10_000L
        private const val ETIQUETA = "Tor"
    }
}
