/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.scan

import com.enigmessage.crypto.Sodio
import com.enigmessage.data.Veredicto
import com.enigmessage.data.aHex
import com.enigmessage.i18n.Tr
import com.enigmessage.tor.Tor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

// Mira el SHA-256 de un fichero recibido en CIRCL, OTX y YARAify. Solo sale el hash, nunca el
// fichero, y todo va por Tor, cada consulta por su circuito. Ninguna lleva clave de API a
// propósito: una clave es una cuenta, y ataría a esa persona todo lo que le mandan.
class Amenazas(private val tor: Tor) {

    data class Resultado(val veredicto: Veredicto, val informe: String)

    internal class Respuesta(val malo: Boolean = false, val raro: Boolean = false, val limpio: Boolean = false,
                             val comun: Boolean = false, val texto: String? = null, val contesto: Boolean = true)

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun mira(sha256: String): Resultado = withContext(Dispatchers.IO) {
        require(Regex("^[0-9a-f]{64}$").matches(sha256))
        val r = mutableListOf<Respuesta>()

        val circl = seguro("CIRCL") { circl(sha256) }
        r += circl
        r += seguro("OTX") { otx(sha256, circl.comun) }
        r += seguro("YARAify") { yaraify(sha256) }

        val v = when {
            r.none { it.contesto } -> Veredicto.ERROR
            r.any { it.malo } -> Veredicto.MALICIOSO
            r.any { it.raro } -> Veredicto.SOSPECHOSO
            r.any { it.limpio || it.comun } -> Veredicto.LIMPIO
            else -> Veredicto.DESCONOCIDO
        }
        val resumen = when (v) {
            Veredicto.MALICIOSO -> "⚠ " + Tr("scan.malicious")
            Veredicto.SOSPECHOSO -> "⚠ " + Tr("scan.suspicious")
            Veredicto.LIMPIO -> "✓ " + Tr("scan.clean")
            Veredicto.DESCONOCIDO -> Tr("scan.unknown")
            Veredicto.ERROR -> Tr("scan.no_source")
            Veredicto.MIRANDO, Veredicto.SIN_MIRAR -> ""
        }
        Resultado(v, (listOf(resumen) + r.mapNotNull { it.texto }).joinToString("\n"))
    }

    private inline fun seguro(quien: String, haz: () -> Respuesta): Respuesta =
        try { haz() } catch (e: Exception) { Respuesta(texto = "$quien: " + Tr("scan.source_error", e.javaClass.simpleName), contesto = false) }

    // CIRCL hashlookup es solo orientativo. "KnownMalicious" no es de fiar, pero salir en muchos
    // paquetes conocidos quiere decir que es un fichero corriente.
    private fun circl(h: String): Respuesta {
        val (cod, cuerpo) = pide("https://hashlookup.circl.lu/lookup/sha256/$h")
        if (cod == 404) return Respuesta(texto = "CIRCL: " + Tr("scan.not_known"))
        if (cod != 200) return Respuesta(texto = "CIRCL: " + Tr("scan.http_error", cod), contesto = false)
        val o = json.parseToJsonElement(cuerpo).jsonObject
        val padres = o["hashlookup:parent-total"]?.jsonPrimitive?.intOrNull ?: (o["parents"] as? JsonArray)?.size ?: 0
        val km = o["KnownMalicious"]?.jsonPrimitive?.contentOrNull
        return when {
            padres >= CIRCL_COMUN -> Respuesta(comun = true, texto = "CIRCL: " + Tr("scan.circl_common", padres))
            km != null -> Respuesta(texto = "CIRCL: " + Tr("scan.circl_flagged", km))
            else -> Respuesta(limpio = true, texto = "CIRCL: " + Tr("scan.known"))
        }
    }

    private fun otx(h: String, comun: Boolean): Respuesta {
        val (cod, cuerpo) = pide("https://otx.alienvault.com/api/v1/indicators/file/$h/general")
        if (cod != 200) return Respuesta(texto = if (cod == 404) null else "OTX: " + Tr("scan.http_error", cod), contesto = cod == 404)
        val pulsos = json.parseToJsonElement(cuerpo).jsonObject["pulse_info"]?.jsonObject
        val n = pulsos?.get("count")?.jsonPrimitive?.intOrNull ?: 0
        if (n == 0) return Respuesta()
        val nombre = pulsos?.get("pulses")?.jsonArray?.firstOrNull()?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull?.take(60)
        // Aunque CIRCL lo vea corriente, salir en informes de amenazas merece por lo menos un aviso
        return Respuesta(malo = n >= OTX_MIN && !comun, raro = true,
            texto = "OTX: " + Tr("scan.otx_pulses", n) + (nombre?.let { " ($it)" } ?: ""))
    }

    // YARAify, de abuse.ch: reglas YARA públicas y ClamAV pasadas por el fichero, si alguien lo
    // subió antes. Una regla YARA sola puede ser genérica (un empaquetador, por ejemplo) y cuenta
    // como sospechoso; una firma de ClamAV cuenta como malicioso.
    private fun yaraify(h: String): Respuesta {
        val (cod, cuerpo) = pide("https://yaraify-api.abuse.ch/api/v1/", json = """{"query":"lookup_hash","search_term":"$h"}""")
        if (cod != 200) return Respuesta(texto = "YARAify: " + Tr("scan.http_error", cod), contesto = false)
        return leeYaraify(cuerpo)
    }

    internal fun leeYaraify(cuerpo: String): Respuesta {
        val o = json.parseToJsonElement(cuerpo).jsonObject
        return when (o.txt("query_status") ?: o.txt("error")) {
            "ok" -> {
                val tareas = (o["data"] as? JsonObject)?.get("tasks") as? JsonArray ?: JsonArray(emptyList())
                fun de(campo: String) = tareas.flatMap { t -> ((t as? JsonObject)?.get(campo) as? JsonArray).orEmpty() }
                val reglas = (de("static_results") + tareas.flatMap { t ->
                    ((t as? JsonObject)?.get("unpack_results") as? JsonArray).orEmpty().flatMap { u ->
                        ((u as? JsonObject)?.get("unpacked_yara_matches") as? JsonArray).orEmpty()
                    }
                }).mapNotNull { (it as? JsonObject)?.txt("rule_name") }.filter { it != "xxx" }.distinct()
                val clam = de("clamav_results").mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.distinct()
                val lineas = buildList {
                    if (reglas.isNotEmpty()) add(Tr("scan.yara_rules", reglas.take(5).joinToString(", ") + if (reglas.size > 5) "…" else ""))
                    if (clam.isNotEmpty()) add("ClamAV: " + clam.take(3).joinToString(", "))
                }
                if (lineas.isEmpty()) Respuesta(texto = "YARAify: " + Tr("scan.yara_none"))
                else Respuesta(malo = clam.isNotEmpty(), raro = true, texto = "YARAify: " + lineas.joinToString(" · "))
            }
            "no_results", "hash_not_found" -> Respuesta(texto = "YARAify: " + Tr("scan.not_known"))
            else -> Respuesta(contesto = false)
        }
    }

    private fun JsonObject.txt(c: String): String? = (this[c] as? JsonPrimitive)?.contentOrNull

    // HTTPS por el túnel HTTP CONNECT de Tor, que resuelve también el DNS. Cada petición va por su
    // circuito, así ningún servicio sabe que dos consultas vienen de la misma persona.
    // No se manda nada que diga qué app es ni desde qué equipo.
    private fun pide(url: String, cab: Map<String, String> = emptyMap(), formulario: String? = null, json: String? = null): Pair<Int, String> {
        // Algunos bloquean parte de las salidas de Tor, abuse.ch casi todas. Cada intento sale por otra.
        val veces = if (URI(url).host.endsWith(".abuse.ch")) 10 else 2
        var ultimo = runCatching { unaVez(url, cab, formulario, json) }
        repeat(veces - 1) {
            val cod = ultimo.getOrNull()?.first
            if (cod != null && cod !in REPETIR) return ultimo.getOrThrow()
            val otro = runCatching { unaVez(url, cab, formulario, json) }
            if (otro.isSuccess || ultimo.isFailure) ultimo = otro
        }
        return ultimo.getOrThrow()
    }

    private fun unaVez(url: String, cab: Map<String, String>, formulario: String?, json: String?): Pair<Int, String> {
        val u = URI(url)
        val host = u.host
        require(u.scheme == "https" && host != null) { "solo HTTPS" }
        val puerto = if (u.port > 0) u.port else 443
        val carga = (formulario ?: json)?.toByteArray()
        val ruta = (u.rawPath ?: "/").ifEmpty { "/" } + (u.rawQuery?.let { "?$it" } ?: "")
        for ((k, v) in cab) require(k.none { it < ' ' } && v.none { it < ' ' }) { "cabecera no válida" }

        val s = Socket()
        try {
            s.connect(InetSocketAddress("127.0.0.1", tor.puertoHttp()), 10_000)
            s.soTimeout = 60_000
            val aparte = Sodio.azar(16).aHex()
            s.getOutputStream().apply {
                write("CONNECT $host:$puerto HTTP/1.1\r\nHost: $host:$puerto\r\nX-Tor-Stream-Isolation: $aparte\r\n\r\n".toByteArray())
                flush()
            }
            val tunel = cabeceras(s.getInputStream())
            if (tunel.substringAfter(' ').take(3).toIntOrNull() != 200) throw IOException("Tor: ${tunel.lineSequence().first()}")

            val tls = (SSLSocketFactory.getDefault() as SSLSocketFactory).createSocket(s, host, puerto, true) as SSLSocket
            // que compruebe el nombre del certificado
            tls.sslParameters = tls.sslParameters.apply { endpointIdentificationAlgorithm = "HTTPS" }
            tls.use { t ->
                t.startHandshake()
                val p = StringBuilder()
                    .append(if (carga != null) "POST" else "GET").append(' ').append(ruta).append(" HTTP/1.0\r\n")
                    .append("Host: ").append(host).append("\r\n")
                    .append("User-Agent: Mozilla/5.0\r\n")
                    .append("Accept: application/json\r\n")
                    .append("Connection: close\r\n")
                cab.forEach { (k, v) -> p.append(k).append(": ").append(v).append("\r\n") }
                if (carga != null) {
                    p.append("Content-Type: ").append(if (formulario != null) "application/x-www-form-urlencoded" else "application/json").append("\r\n")
                    p.append("Content-Length: ").append(carga.size).append("\r\n")
                }
                p.append("\r\n")
                val sale = t.getOutputStream()
                sale.write(p.toString().toByteArray())
                carga?.let(sale::write)
                sale.flush()

                // HTTP/1.0 y Connection: close, así el cuerpo llega entero hasta que el servidor cierra
                val entra = t.getInputStream().buffered()
                val cod = cabeceras(entra).substringAfter(' ').take(3).toIntOrNull() ?: throw IOException("respuesta HTTP no válida")
                return cod to entra.readNBytes(MAX_RESPUESTA).decodeToString()
            }
        } finally {
            runCatching { s.close() }
        }
    }

    // La línea de estado y las cabeceras, hasta la línea en blanco, con tope de tamaño
    private fun cabeceras(entra: InputStream): String {
        val b = ByteArrayOutputStream()
        var ult4 = 0
        while (true) {
            val c = entra.read()
            if (c < 0) throw IOException("conexión cerrada")
            b.write(c)
            ult4 = (ult4 shl 8) or c
            if (ult4 == 0x0d0a0d0a) break
            if (b.size() > 32 * 1024) throw IOException("cabeceras demasiado largas")
        }
        return b.toString(Charsets.ISO_8859_1)
    }

    companion object {
        // Las claves que se guardaban antes. Ya no se usan y se borran al actualizar.
        val CLAVES_VIEJAS = listOf("vt_api_key", "abusech_api_key", "otx_api_key", "metadefender_api_key", "opensourcemalware_api_key")
        private const val OTX_MIN = 2
        private const val CIRCL_COMUN = 5
        private const val MAX_RESPUESTA = 2_000_000
        private val REPETIR = setOf(403, 502, 503, 504)
    }
}
