/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.net

import com.enigmessage.Log
import com.enigmessage.crypto.Canal
import com.enigmessage.crypto.Cofre
import com.enigmessage.crypto.Identidad
import com.enigmessage.crypto.Lista
import com.enigmessage.crypto.Sodio
import com.enigmessage.data.Avatares
import com.enigmessage.data.Base
import com.enigmessage.data.Contacto
import com.enigmessage.data.Dispositivo
import com.enigmessage.data.Entrega
import com.enigmessage.data.Estado
import com.enigmessage.data.Fichero
import com.enigmessage.data.Invitacion
import com.enigmessage.data.Mensaje
import com.enigmessage.data.Paso
import com.enigmessage.data.Tipo
import com.enigmessage.data.Veredicto
import com.enigmessage.data.aB64
import com.enigmessage.data.claveFicheros
import com.enigmessage.data.cifraFicheros
import com.enigmessage.data.aHex
import com.enigmessage.data.deB64
import com.enigmessage.data.deHex
import com.enigmessage.i18n.Tr
import com.enigmessage.scan.Amenazas
import com.enigmessage.tor.Tor
import kotlin.concurrent.thread
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.security.MessageDigest
import java.util.Base64
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Semaphore

sealed interface Suceso {
    data class Texto(val contacto: Long, val texto: String) : Suceso
    data class Campana(val contacto: Long) : Suceso
    data class Fichero(val contacto: Long, val nombre: String) : Suceso
    data class Solicitud(val contacto: Long, val nombre: String) : Suceso
    // Este dispositivo se acaba de vincular a una cuenta
    data object Vinculado : Suceso
    // El principal ha quitado este dispositivo de la cuenta
    data object Desvinculado : Suceso
}

// Lleva las conexiones con los dispositivos de cada contacto y con mis otros dispositivos.
// Cada lado llama al otro por Tor. Lo que se manda a un contacto va a todos sus dispositivos, y
// lo que no han confirmado se repite al volver a conectar. Lo que mando lo copio a mis otros
// dispositivos como apuntes del contacto "yo", con los mismos acuses.
class Red(
    // Carpeta privada de la app: ahí van los ficheros mandados y recibidos
    private val carpeta: File,
    private val base: Base,
    private val tor: Tor,
    private val amenazas: Amenazas,
) {
    private val guarda = CoroutineExceptionHandler { _, e -> Log.d(ETIQUETA, "error en segundo plano", e) }
    // Cada conexión se pasa la vida en lecturas que bloquean. Van en hilos propios para no agotar
    // Dispatchers.IO, que comparten la base de datos y la pantalla. Cuántas hay ya lo limitan
    // los huecos de saludo y de desconocidos.
    private val hilosRed = Executors.newCachedThreadPool { r -> Thread(r, "red").apply { isDaemon = true } }
        .asCoroutineDispatcher()
    private var ambito = nuevoAmbito()
    private fun nuevoAmbito() = CoroutineScope(SupervisorJob() + hilosRed + guarda)

    // Saludos sin terminar a la vez: que nadie nos tumbe abriendo conexiones
    private val saludando = Semaphore(MAX_SALUDOS)
    // Y conexiones ya identificadas de gente que no está en la lista
    private val extranos = Semaphore(MAX_EXTRANOS)

    // Canales por dispositivo (clave en hex) y de qué contacto es cada dispositivo
    private val canales = ConcurrentHashMap<String, CopyOnWriteArraySet<Canal>>()
    private val dueno = ConcurrentHashMap<String, Long>()
    // Solo se manda por un canal cuando ya se sabe que el otro es quien dice ser
    private val listos = ConcurrentHashMap.newKeySet<Canal>()
    private val llamando = ConcurrentHashMap.newKeySet<String>()
    private val proxima = ConcurrentHashMap<String, Long>()
    private val espera = ConcurrentHashMap<String, Long>()

    private val bajadas = ConcurrentHashMap<String, Bajada>()
    private val abriendo = ConcurrentHashMap.newKeySet<String>()
    private class Subida(val disp: String, val trabajo: Job)
    private val subidas = ConcurrentHashMap<String, Subida>()
    private val toque = Channel<Unit>(Channel.CONFLATED)
    private var servidor: ServerSocket? = null
    @Volatile private var yo: Identidad? = null
    private var publicado: String? = null

    // Fichas de mis invitaciones que siguen vivas, con su caducidad en segundos
    private val fichas = ConcurrentHashMap<String, Long>()

    private class VinculoPendiente(val secreto: ByteArray, val nombre: String, val caduca: Long)
    @Volatile private var vinculo: VinculoPendiente? = null

    private val estados0 = MutableStateFlow<Map<Long, Estado>>(emptyMap())
    val estados: StateFlow<Map<Long, Estado>> = estados0

    private val sucesos0 = MutableSharedFlow<Suceso>(extraBufferCapacity = 64)
    val sucesos: SharedFlow<Suceso> = sucesos0

    private class Bajada(
        val contacto: Long, val disp: String, val id: String, val tam: Long, val parte: File, val sale: Cofre.Escritor,
        // Cuándo se pidió: si nadie manda nada en un rato, se puede volver a pedir
        val pedida: Long = System.currentTimeMillis(),
    ) {
        var llevado = Cofre.tamano(parte)
        var guardado = llevado
    }

    // La app lo llama cuando el principal ha desvinculado este dispositivo y ya se ha borrado todo:
    // ahí tiene que cerrar la sesión y quitar lo suyo, claves y contraseña
    @Volatile var alDesvincular: (() -> Unit)? = null

    private val recibidos get() = File(carpeta, "incoming").apply { mkdirs() }
    // Cada contacto tiene su carpeta: el id de un fichero lo pone quien lo manda
    private fun recibidosDe(contacto: Long) = File(recibidos, contacto.toString()).apply { mkdirs() }
    private val mandados get() = File(carpeta, "outgoing").apply { mkdirs() }

    // Arranca el servidor local, publica el .onion y empieza a llamar a los contactos
    fun arranca() {
        val p = base.perfil() ?: error("sin perfil")
        yo = Identidad(p.publica, p.secreta)
        if (!ambito.isActive) ambito = nuevoAmbito()
        val ss = ServerSocket(0, 32, InetAddress.getByName("127.0.0.1"))
        servidor = ss
        val (onion, clave) = tor.publica(p.claveOnion, ss.localPort)
        publicado = onion
        if (p.claveOnion == null || p.onion != onion) base.cambiaPerfil(claveOnion = clave, onion = onion)

        ambito.launch { atiende(ss) }
        ambito.launch { llama() }
        ambito.launch { pings() }
        ambito.launch { cifraLosDeAntes() }
    }

    fun para() {
        publicado?.let { runCatching { tor.retira(it) } }
        publicado = null
        runCatching { servidor?.close() }
        canales.values.flatten().forEach { it.cierra() }
        canales.clear()
        dueno.clear()
        listos.clear()
        bajadas.values.forEach { runCatching { it.sale.cierra(entero = false) } }
        bajadas.clear()
        estados0.value = emptyMap()
        ambito.cancel()
    }

    // Que intente ya con todo lo que esté desconectado
    fun reconecta() {
        proxima.clear()
        espera.clear()
        toque.trySend(Unit)
    }

    // Tras pedir circuitos nuevos a Tor: se cierran las conexiones para que se rehagan por ellos
    fun cortaTodo() {
        canales.values.flatten().forEach { it.cierra() }
        reconecta()
    }

    private val miCuenta: ByteArray get() = base.perfil()!!.cuenta

    // Conexiones

    private suspend fun atiende(ss: ServerSocket) {
        while (ambito.isActive && !ss.isClosed) {
            val s = runCatching { ss.accept() }.getOrNull() ?: break
            if (!saludando.tryAcquire()) {
                runCatching { s.close() }
                continue
            }
            ambito.launch {
                try {
                    val c = try {
                        Canal.atiende(s, yo!!, ::admite)
                    } finally {
                        saludando.release()
                    }
                    val d = base.dispPorClave(c.otro)
                    val quien = d?.let { base.contacto(it.contacto) }
                    when {
                        quien == null -> if (extranos.tryAcquire()) {
                            try { desconocido(c) } finally { extranos.release() }
                        } else c.cierra()
                        quien.bloqueado || quien.pendiente -> c.cierra()
                        else -> habla(quien.id, c.otro, c)
                    }
                } catch (e: Exception) {
                    Log.d(ETIQUETA, "entrante rechazada: ${e.message}")
                    runCatching { s.close() }
                }
            }
        }
    }

    // En el saludo, antes de decir quién soy: ¿le contesto a [otro]? A un dispositivo conocido sí,
    // salvo que esté bloqueado. A uno desconocido solo si trae un pase que valga. Aquí no se gasta
    // nada: la ficha se gasta luego, en desconocido().
    private fun admite(otro: ByteArray, b: ByteArray): Boolean {
        base.dispPorClave(otro)?.let { d -> return base.contacto(d.contacto)?.bloqueado == false }
        val p = Pase.de(b) ?: return false
        p.ficha?.let { f -> if ((fichas[f] ?: 0) >= System.currentTimeMillis() / 1000) return true }
        p.prueba?.let { pr ->
            val v = vinculo
            val trae = runCatching { pr.deB64() }.getOrNull()
            if (v != null && trae != null && System.currentTimeMillis() <= v.caduca &&
                MessageDigest.isEqual(prueba(v.secreto, otro, yo!!.publica), trae)) return true
        }
        val cuenta = p.cuenta?.let { runCatching { it.deB64() }.getOrNull() } ?: return false
        val suya = if (cuenta.contentEquals(miCuenta)) base.yo() else base.contactoPorClave(cuenta)
        if (suya == null || suya.bloqueado) return false
        return Lista.comprueba(p.lista ?: return false, p.firma ?: return false, cuenta)?.tiene(otro) == true
    }

    // Lo que enseño al llamar a un dispositivo de [contacto] para que me conteste: la ficha si aún
    // es de una invitación, y mi lista firmada si mi cuenta tiene varios dispositivos
    private fun miPase(contacto: Long): ByteArray {
        val l = base.miLista()
        val p = Pase(ficha = base.ficha(contacto)?.aB64(), cuenta = l?.let { miCuenta.aB64() }, lista = l?.first, firma = l?.second)
        return if (p == Pase()) ByteArray(0) else p.bytes()
    }

    // Un dispositivo que no conocemos. Puede ser el principal de mi cuenta vinculándome, un
    // dispositivo nuevo de un contacto (o mío) con su lista firmada, o alguien con mi invitación.
    private suspend fun desconocido(c: Canal) {
        var pasado = false
        try {
            val primero = runCatching { Trama.lee(c.recibe(30_000)) }.getOrNull() ?: return
            if (primero is Paquete.Vincula) {
                meVinculan(c, primero)
                return
            }
            val hola = primero as? Paquete.Hola ?: return
            if (!ONION.matches(hola.onion)) return
            val cuenta = hola.cuenta?.let { runCatching { it.deB64() }.getOrNull() } ?: c.otro
            if (cuenta.size != 32) return

            if (!cuenta.contentEquals(c.otro)) {
                // Dice ser un dispositivo de otra cuenta: solo vale si trae la lista firmada por ella
                val l = Lista.comprueba(hola.lista ?: return, hola.firma ?: return, cuenta) ?: return
                if (!l.tiene(c.otro)) return
                val ya = if (cuenta.contentEquals(miCuenta)) base.yo() else base.contactoPorClave(cuenta)
                if (ya != null && !ya.pendiente && !ya.bloqueado) {
                    if (l.version > ya.versionLista) adopta(ya, l)
                    if (base.dispPorClave(c.otro)?.contacto == ya.id) {
                        pasado = true
                        habla(ya.id, c.otro, c, hola)
                    } else if (ya.soyYo && l.version < ya.versionLista) {
                        // Un dispositivo mío desvinculado mientras estaba apagado: le paso la lista
                        // nueva, firmada por la cuenta, para que se entere y se borre
                        base.miLista()?.let { (f, fi, _) -> runCatching { c.manda(Trama.de(Paquete.NuevaLista(f, fi))) } }
                    }
                    return
                }
                if (cuenta.contentEquals(miCuenta)) return
                if (gasta(hola.ficha)) {
                    solicitud(cuenta, hola, l)
                    runCatching { c.manda(Trama.de(Paquete.FichaOk)) }
                }
                return
            }
            val suya = if (hola.lista != null && hola.firma != null) Lista.comprueba(hola.lista, hola.firma, cuenta) else null
            if (base.contactoPorClave(cuenta) == null && gasta(hola.ficha)) {
                solicitud(cuenta, hola, suya)
                runCatching { c.manda(Trama.de(Paquete.FichaOk)) }
            }
        } catch (_: Exception) {
        } finally {
            if (!pasado) c.cierra()
        }
    }

    // Una ficha solo vale una vez y antes de caducar
    private fun gasta(ficha: String?): Boolean {
        val f = ficha ?: return false
        val caduca = fichas.remove(f) ?: return false
        return caduca >= System.currentTimeMillis() / 1000
    }

    // Alguien con mi invitación: se guarda la solicitud y no se le acepta nada hasta que yo diga
    private fun solicitud(cuenta: ByteArray, hola: Paquete.Hola, l: Lista?) {
        if (base.contactoPorClave(cuenta) != null) return
        if (base.contactos().count { it.pendiente } >= MAX_PENDIENTES) return
        val nombre = limpia(hola.nombre, Base.MAX_NOMBRE).ifBlank { Tr("contact.unknown_name") }
        val onion = l?.onionDe(cuenta) ?: hola.onion
        val id = base.anade(onion, cuenta, nombre, verificado = false, pendiente = true)
        if (l != null) base.cambiaDisps(id, dispsDe(id, l), l.firmada, l.firma, l.version)
        Log.d(ETIQUETA, "solicitud guardada ($id)")
        sucesos0.tryEmit(Suceso.Solicitud(id, nombre))
    }

    private suspend fun llama() {
        while (ambito.isActive) {
            val ahora = System.currentTimeMillis()
            fichas.entries.removeIf { it.value < ahora / 1000 }
            for (id in base.fichasCaducadas(ahora / 1000)) quita(id, bloquear = false)
            val mia = yo?.publica
            for (c in base.todos()) {
                if (c.pendiente || c.bloqueado) continue
                for (d in base.disps(c.id)) {
                    val k = d.clave.aHex()
                    if (mia != null && d.clave.contentEquals(mia)) continue
                    if (d.onion.isBlank() || dispConectado(k) || k in llamando) continue
                    if ((proxima[k] ?: 0) > ahora) continue
                    llamando += k
                    ambito.launch { llamaA(c, d) }
                }
            }
            // Se duerme hasta el próximo reintento que toque, o hasta que pase algo. Antes se
            // despertaba cada 15 s aunque estuviera todo conectado.
            val siguiente = proxima.values.filter { it > ahora }.minOrNull()
            withTimeoutOrNull(siguiente?.let { (it - ahora).coerceIn(1_000, VUELTA) } ?: VUELTA) { toque.receive() }
        }
    }

    private suspend fun llamaA(c: Contacto, d: Dispositivo) {
        val k = d.clave.aHex()
        try {
            val s = tor.conecta(d.onion, aparte = k)
            val canal = try {
                Canal.llama(s, yo!!, d.clave, miPase(c.id))
            } catch (e: Exception) {
                runCatching { s.close() }
                throw e
            }
            llamando -= k
            val abierto = System.currentTimeMillis()
            habla(c.id, d.clave, canal)
            // Si el otro corta enseguida (aún no nos ha aceptado, por ejemplo) no se vuelve a llamar
            // al momento: sería un bucle gastando batería y Tor
            if (System.currentTimeMillis() - abierto < CORTA) castiga(k)
            else { espera.remove(k); proxima.remove(k) }
        } catch (e: Exception) {
            castiga(k)
            Log.d(ETIQUETA, "no se pudo conectar con ${c.id}: ${e.message}")
        } finally {
            llamando -= k
            // Que el bucle de llamadas vea cuándo toca el siguiente intento
            toque.trySend(Unit)
        }
    }

    // ¿Este dispositivo es de verdad de la cuenta del contacto? Su clave, o sale en su lista firmada.
    private fun deFiar(c: Contacto, clave: ByteArray): Boolean {
        if (clave.contentEquals(c.clave)) return true
        val (f, fi) = base.listaDe(c.id) ?: return false
        return Lista.comprueba(f, fi, c.clave)?.tiene(clave) == true
    }

    private suspend fun habla(contacto: Long, clave: ByteArray, c: Canal, primero: Paquete? = null) {
        val k = clave.aHex()
        dueno[k] = contacto
        canales.getOrPut(k) { CopyOnWriteArraySet() }.add(c)
        try {
            // Primero se apunta el canal y luego se mira la base de datos; quita() lo hace al revés.
            // Así, si alguien bloquea al contacto mientras conectábamos, uno de los dos ve al otro.
            val q = base.contacto(contacto) ?: return
            if (q.bloqueado || q.pendiente || base.dispPorClave(clave)?.contacto != contacto) return
            c.manda(Trama.de(hola(base.ficha(contacto))))

            var guardado = primero
            if (!clave.contentEquals(q.clave)) {
                // Un dispositivo que no es el principal tiene que decir él mismo, por este canal ya
                // identificado, de qué cuenta es, y estar en la lista firmada por ella. Si bastara con
                // la lista, un contacto podría meter en la suya un dispositivo ajeno y desviar mensajes.
                val p = guardado ?: runCatching { Trama.lee(c.recibe(60_000)) }.getOrNull()
                if (p is Paquete.FichaOk) base.gastaFicha(contacto)
                val h = p as? Paquete.Hola ?: return
                guardado = null
                val dice = h.cuenta?.let { runCatching { it.deB64() }.getOrNull() }
                if (dice == null || !dice.contentEquals(q.clave)) {
                    Log.d(ETIQUETA, "el dispositivo dice ser de otra cuenta: rechazado")
                    base.quitaDisp(clave, contacto)
                    return
                }
                // Primero la lista firmada que trae y comprobar que le incluye; solo después se hace caso
                // de lo que dice (nombre, estado, imagen)
                if (h.lista != null && h.firma != null) adoptaLista(q, h.lista, h.firma)
                if (!deFiar(base.contacto(contacto) ?: return, clave)) {
                    Log.d(ETIQUETA, "dispositivo sin lista firmada que lo traiga: rechazado")
                    base.quitaDisp(clave, contacto)
                    return
                }
                recibe(contacto, clave, h)
            }
            guardado?.let { recibe(contacto, clave, it) }

            listos += c
            Log.d(ETIQUETA, "canal abierto con $contacto")
            base.dispPorClave(clave)?.let { repite(contacto, it, por = c) }
            while (ambito.isActive) {
                val t = c.recibe()
                if (t.isEmpty()) continue
                when (t[0]) {
                    Trama.PAQUETE -> recibe(contacto, clave, Trama.lee(t))
                    Trama.TROZO -> trozo(contacto, k, t)
                }
            }
        } catch (e: Exception) {
            Log.d(ETIQUETA, "conexión con $contacto cerrada: ${e.message}")
        } finally {
            listos -= c
            c.cierra()
            val s = canales[k]
            s?.remove(c)
            if (s.isNullOrEmpty()) {
                canales.remove(k)
                dueno.remove(k)
                seFue(k)
                if (!conectado(contacto)) {
                    estados0.update { it - contacto }
                    sinNadieQueMande(contacto)
                }
            }
            toque.trySend(Unit)
        }
    }

    // El contacto se ha quedado sin dispositivos conectados: lo que aún no empezó a llegar no va a llegar
    private fun sinNadieQueMande(contacto: Long) {
        bajadas.entries.filter { it.value.contacto == contacto && it.value.disp.isEmpty() }.forEach { (id, b) ->
            runCatching { b.sale.cierra(entero = false) }
            bajadas.remove(id)
            base.cambiaFichero(id, paso = Paso.FALLIDO, llevado = Cofre.tamano(b.parte))
        }
    }

    private fun seFue(disp: String) {
        bajadas.entries.filter { it.value.disp == disp }.forEach { (id, b) ->
            runCatching { b.sale.cierra(entero = false) }
            bajadas.remove(id)
            base.cambiaFichero(id, paso = Paso.FALLIDO, llevado = Cofre.tamano(b.parte))
        }
        subidas.entries.filter { it.value.disp == disp }.forEach { (id, s) ->
            s.trabajo.cancel(); subidas.remove(id)
            base.cambiaFichero(id, paso = Paso.FALLIDO)
        }
    }

    private suspend fun pings() {
        val ping = Trama.de(Paquete.Ping)
        while (ambito.isActive) {
            delay(PING)
            canales.values.flatten().forEach { c -> runCatching { c.manda(ping) }.onFailure { c.cierra() } }
            // Algo pudo caer en una conexión que se estaba muriendo: se repite lo que lleve un rato
            // sin confirmar. El otro tira los repetidos por su id.
            for ((k, contacto) in dueno.entries.toList()) {
                val d = base.dispPorClave(k.deHex()) ?: continue
                repite(contacto, d, masViejoQue = REPITE_TRAS)
            }
        }
    }

    private fun dispConectado(disp: String) = canales[disp].orEmpty().any { it in listos }

    fun conectado(contacto: Long) = dueno.any { (k, c) -> c == contacto && dispConectado(k) }

    private fun mandaA(disp: String, t: ByteArray): Boolean {
        for (c in canales[disp].orEmpty()) {
            if (c !in listos) continue
            try {
                c.manda(t); return true
            } catch (_: IOException) {
                // Solo un fallo de red quiere decir que la conexión ha muerto. Cualquier otro error es
                // culpa nuestra y no debe tumbar una conexión buena.
                c.cierra()
            }
        }
        return false
    }

    // A todos los dispositivos conectados de un contacto. Dice si llegó a alguno.
    private fun mandaATodos(contacto: Long, t: ByteArray): Boolean {
        var alguno = false
        for ((k, c) in dueno.entries.toList()) if (c == contacto && mandaA(k, t)) alguno = true
        return alguno
    }

    private fun hola(ficha: ByteArray? = null): Paquete.Hola {
        val p = base.perfil()!!
        val l = base.miLista()
        return Paquete.Hola(
            p.nombre, p.frase, estadoPublico(p.estado), p.onion ?: "", p.huellaAvatar,
            lista = l?.first, firma = l?.second, cuenta = l?.let { p.cuenta.aB64() },
            ficha = ficha?.aB64(),
        )
    }

    private fun estadoPublico(e: Estado) = if (e == Estado.INVISIBLE) Estado.DESCONECTADO.cod else e.cod

    private fun castiga(disp: String) {
        // Empieza en 5 s para que el primer emparejamiento vaya rápido: tras escanear el QR el onion
        // del otro puede tardar en salir en Tor. Luego se dobla hasta 10 minutos.
        val e = ((espera[disp] ?: 2_500L) * 2).coerceAtMost(10 * 60_000L)
        espera[disp] = e
        proxima[disp] = System.currentTimeMillis() + e
    }

    // Le manda a un dispositivo lo que aún no ha confirmado, solo lo de después de que existiera.
    // Con [por] usa ese canal, el que se acaba de abrir. [masViejoQue] evita repetir lo de hace nada.
    private fun repite(contacto: Long, d: Dispositivo, por: Canal? = null, masViejoQue: Long = 0) {
        val tope = System.currentTimeMillis() - masViejoQue
        val falta = base.sinEntregar(contacto, d).filter { it.hora <= tope }
        if (falta.isNotEmpty()) Log.d(ETIQUETA, "reenviando ${falta.size} a $contacto")
        for (m in falta) {
            val p = when (m.tipo) {
                Tipo.TEXTO -> Paquete.Texto(m.id, m.hora, m.texto)
                Tipo.CAMPANA -> Paquete.Campana(m.id, m.hora)
                Tipo.FICHERO -> m.fichero?.let { Paquete.Ofrece(m.id, m.hora, it.nombre, it.tam, it.sha256) } ?: continue
                Tipo.SINCRO -> Paquete.Sincro(m.id, m.texto)
            }
            val t = Trama.de(p)
            val ok = if (por != null) runCatching { por.manda(t) }.isSuccess else mandaA(d.clave.aHex(), t)
            if (!ok) return
            if (m.entrega == Entrega.PENDIENTE) base.ponEntrega(m.id, Entrega.ENVIADO)
        }
    }

    // Lo que llega

    private fun recibe(contacto: Long, disp: ByteArray, p: Paquete) {
        if (p !is Paquete.Ping) Log.d(ETIQUETA, "recibido ${p.javaClass.simpleName} de $contacto")
        val k = disp.aHex()
        val q = base.contacto(contacto) ?: return
        when (p) {
            is Paquete.Hola -> {
                base.gastaFicha(contacto)
                if (p.lista != null && p.firma != null) adoptaLista(q, p.lista, p.firma)
                alDia(contacto, k, p.nombre, p.frase, p.estado, p.avatar)
            }
            is Paquete.Estado -> alDia(contacto, k, p.nombre, p.frase, p.estado, p.avatar)
            is Paquete.NuevaLista -> adoptaLista(q, p.lista, p.firma)
            is Paquete.PideAvatar -> mandaMiAvatar(k, p.huella)
            is Paquete.Avatar -> recibeAvatar(q, p)
            is Paquete.Ping -> {}
            is Paquete.FichaOk -> base.gastaFicha(contacto)
            is Paquete.Sincro -> if (q.soyYo) apunta(k, p)
            is Paquete.Texto -> {
                if (q.soyYo || !Trama.idValido(p.id) || p.texto.length > MAX_TEXTO) return
                val t = limpia(p.texto, MAX_TEXTO, saltos = true)
                if (base.mete(Mensaje("$contacto:${p.id}", contacto, false, Tipo.TEXTO, t, p.hora.sensata(), Entrega.ENTREGADO), sinLeer = true)) {
                    sucesos0.tryEmit(Suceso.Texto(contacto, t))
                }
                mandaA(k, Trama.de(Paquete.Recibido(p.id)))
            }
            is Paquete.Campana -> {
                if (q.soyYo || !Trama.idValido(p.id)) return
                if (base.mete(Mensaje("$contacto:${p.id}", contacto, false, Tipo.CAMPANA, "", p.hora.sensata(), Entrega.ENTREGADO), sinLeer = true)) {
                    sucesos0.tryEmit(Suceso.Campana(contacto))
                }
                mandaA(k, Trama.de(Paquete.Recibido(p.id)))
            }
            is Paquete.Recibido -> {
                if (base.contactoDe(p.id) != contacto) return
                base.entregado(p.id, disp)
                base.ponEntrega(p.id, Entrega.ENTREGADO)
            }
            is Paquete.Cuadra -> {
                if (base.contactoDe(p.id) != contacto) return
                base.fichero(p.id)?.let { f -> base.cambiaFichero(p.id, paso = Paso.HECHO, llevado = f.tam) }
            }
            is Paquete.Ofrece -> if (!q.soyYo) meOfrecen(contacto, k, p)
            is Paquete.Acepta -> loAceptan(contacto, k, p)
            is Paquete.Rechaza -> {
                if (base.contactoDe(p.id) != contacto) return
                subidas.entries.filter { it.key.startsWith("${p.id}/") && it.value.disp == k }.forEach { (id, s) ->
                    s.trabajo.cancel(); subidas.remove(id)
                }
                base.cambiaFichero(p.id, paso = Paso.RECHAZADO)
            }
            is Paquete.Acabado -> acabado(contacto, k, p.id)
            // La vinculación solo llega a un dispositivo que aún no conocemos (ver desconocido)
            is Paquete.Vincula, Paquete.Vinculado -> {}
            is Paquete.Mandado, is Paquete.NuevoContacto, is Paquete.Quitado -> {}
        }
    }

    private fun alDia(contacto: Long, disp: String, nombre: String, frase: String, estado: String, avatar: String?) {
        val q = base.contacto(contacto) ?: return
        val n = limpia(nombre, Base.MAX_NOMBRE)
        val f = limpia(frase, Base.MAX_FRASE)
        if (q.soyYo) {
            // Otro dispositivo mío: el nombre, la frase y la imagen son de la cuenta
            val p = base.perfil() ?: return
            if (n.isNotBlank() && (n != p.nombre || f != p.frase)) base.cambiaPerfil(nombre = n, frase = f)
            if (avatar != null && avatar != p.huellaAvatar && HEX64.matches(avatar)) mandaA(disp, Trama.de(Paquete.PideAvatar(avatar)))
            return
        }
        base.cambiaContacto(contacto, nombre = n.ifBlank { null }, frase = f)
        val e = Estado.de(estado).let { if (it == Estado.INVISIBLE) Estado.DESCONECTADO else it }
        estados0.update { it + (contacto to e) }

        // Solo se anuncia la huella de la imagen. Se pide entera si ha cambiado.
        val ya = q.huellaAvatar
        when {
            avatar == null && ya != null -> base.ponAvatarDe(contacto, null, null)
            avatar != null && avatar != ya && HEX64.matches(avatar) -> mandaA(disp, Trama.de(Paquete.PideAvatar(avatar)))
        }
    }

    // Dispositivos

    private fun dispsDe(contacto: Long, l: Lista) = l.disps.map { Dispositivo(contacto, it.clave.deB64(), it.onion, it.nombre, 0) }

    // Pone una lista firmada más nueva que la que había y corta a los que ya no están
    private fun adoptaLista(q: Contacto, firmada: String, firma: String) {
        val l = Lista.comprueba(firmada, firma, q.clave, despuesDe = q.versionLista) ?: return
        adopta(q, l)
    }

    private fun adopta(q: Contacto, l: Lista) {
        base.cambiaDisps(q.id, dispsDe(q.id, l), l.firmada, l.firma, l.version)
        for ((k, c) in dueno.entries.toList()) {
            if (c == q.id && !l.tiene(k.deHex())) canales.remove(k)?.forEach { it.cierra() }
        }
        if (q.soyYo) {
            base.ponMiLista(l.firmada, l.firma, l.version)
            if (!l.tiene(yo!!.publica)) {
                // El principal me ha quitado de la cuenta: dejo de hablar con nadie
                Log.d(ETIQUETA, "este dispositivo ha sido desvinculado")
                sucesos0.tryEmit(Suceso.Desvinculado)
                borraTrasDesvincular()
            }
        }
        toque.trySend(Unit)
    }

    // La lista firmada ya no me trae: se borra la cuenta, la conversación y los ficheros.
    // Va en su propio hilo porque para() cancela las corrutinas y esta puede ser una de ellas.
    private fun borraTrasDesvincular() {
        thread(name = "desvincular") {
            para()
            runCatching { base.borraTodo() }
            File(carpeta, "incoming").deleteRecursively()
            File(carpeta, "outgoing").deleteRecursively()
            alDesvincular?.invoke()
        }
    }

    // Mis dispositivos según mi lista firmada, o solo este si nunca he vinculado ninguno
    fun misDisps(): List<Lista.Disp> {
        val p = base.perfil() ?: return emptyList()
        val (f, fi, _) = base.miLista() ?: return listOf(Lista.Disp(p.publica.aB64(), p.onion ?: "", p.nombreDisp))
        return Lista.comprueba(f, fi, p.cuenta)?.disps.orEmpty()
    }

    // Solo un dispositivo sin contactos ni otros dispositivos puede unirse a otra cuenta
    fun puedeUnirse(): Boolean {
        val p = base.perfil() ?: return false
        return p.principal && base.miLista() == null && base.contactos().isEmpty()
    }

    // El código del QR de este dispositivo cuando aún no tiene contactos y quiere vincularse
    fun empiezaVinculo(nombreDisp: String): String {
        val p = base.perfil() ?: error("sin perfil")
        check(puedeUnirse()) { "este dispositivo ya está en uso" }
        val onion = p.onion ?: error("sin dirección todavía")
        val secreto = Sodio.azar(32)
        val n = limpia(nombreDisp, Base.MAX_NOMBRE).ifBlank { "?" }
        vinculo = VinculoPendiente(secreto, n, System.currentTimeMillis() + VIDA_VINCULO)
        return "$PREFIJO_VINCULO$onion/${p.publica.aB64()}/${secreto.aB64()}/${n.toByteArray().aB64()}"
    }

    fun cancelaVinculo() {
        vinculo?.secreto?.let(Sodio::borra)
        vinculo = null
    }

    private fun prueba(secreto: ByteArray, cuenta: ByteArray, disp: ByteArray) = Sodio.resumen("ENIG-link", secreto, cuenta, disp)

    // En el dispositivo que se vincula: el principal ha escaneado el QR y nos manda su oferta
    private fun meVinculan(c: Canal, v: Paquete.Vincula) {
        val pv = vinculo ?: return
        if (!puedeUnirse()) { cancelaVinculo(); return }
        if (System.currentTimeMillis() > pv.caduca) { cancelaVinculo(); return }
        val debe = prueba(pv.secreto, c.otro, yo!!.publica)
        val trae = runCatching { v.prueba.deB64() }.getOrNull() ?: return
        if (!MessageDigest.isEqual(debe, trae)) return
        val l = Lista.comprueba(v.lista, v.firma, c.otro) ?: return
        if (!l.tiene(yo!!.publica)) return

        base.entraEnCuenta(c.otro, pv.nombre)
        base.cambiaPerfil(nombre = limpia(v.nombre, Base.MAX_NOMBRE).ifBlank { null }, frase = limpia(v.frase, Base.MAX_FRASE))
        base.ponMiLista(l.firmada, l.firma, l.version)
        val mio = base.creaYo(c.otro, v.nombre)
        base.cambiaDisps(mio, dispsDe(mio, l), l.firmada, l.firma, l.version)
        cancelaVinculo()
        runCatching { c.manda(Trama.de(Paquete.Vinculado)) }
        sucesos0.tryEmit(Suceso.Vinculado)
        reconecta()
    }

    // En el principal: vincula el dispositivo del QR. Devuelve el error para enseñarlo, o null si fue bien.
    // Los contactos se le pasan luego como apuntes.
    suspend fun vincula(codigo: String): String? = withContext(Dispatchers.IO) {
        val t = codigo.trim()
        val p = t.removePrefix(PREFIJO_VINCULO).split('/')
        if (!t.startsWith(PREFIJO_VINCULO) || p.size != 4 || !ONION.matches(p[0])) return@withContext Tr("link.invalid")
        val disp = runCatching { p[1].deB64() }.getOrNull()?.takeIf { it.size == 32 } ?: return@withContext Tr("link.invalid")
        val secreto = runCatching { p[2].deB64() }.getOrNull()?.takeIf { it.size == 32 } ?: return@withContext Tr("link.invalid")
        val nombre = limpia(runCatching { String(p[3].deB64()) }.getOrDefault(""), Base.MAX_NOMBRE).ifBlank { "?" }
        val perfil = base.perfil() ?: return@withContext Tr("link.invalid")
        if (!perfil.principal) return@withContext Tr("link.only_primary")
        if (base.dispPorClave(disp) != null) return@withContext Tr("link.already")
        val hay = misDisps()
        if (hay.size >= Lista.MAX) return@withContext Tr("link.too_many", Lista.MAX)

        val version = (base.miLista()?.third ?: 0) + 1
        val l = Lista.firma(yo!!, version, hay + Lista.Disp(disp.aB64(), p[0], nombre))
        val c = try {
            Canal.llama(tor.conecta(p[0], aparte = disp.aHex()), yo!!, disp, Pase(prueba = prueba(secreto, perfil.publica, disp).aB64()).bytes())
        } catch (e: Exception) {
            return@withContext Tr("link.unreachable")
        }
        try {
            c.manda(Trama.de(Paquete.Vincula(prueba(secreto, perfil.publica, disp).aB64(), nombre, perfil.nombre,
                perfil.frase, l.firmada, l.firma, emptyList())))
            val r = Trama.lee(c.recibe(90_000))
            if (r != Paquete.Vinculado) return@withContext Tr("link.failed")
        } catch (e: Exception) {
            return@withContext Tr("link.failed")
        } finally {
            c.cierra()
            Sodio.borra(secreto)
        }

        base.ponMiLista(l.firmada, l.firma, l.version)
        val mio = base.creaYo(perfil.publica, perfil.nombre)
        base.cambiaDisps(mio, dispsDe(mio, l), l.firmada, l.firma, l.version)
        // El nuevo recibe mis contactos como apuntes, que se entregan seguro
        for (q in base.contactos()) if (!q.pendiente && !q.bloqueado) apunte(Paquete.NuevoContacto(vinculado(q)))
        aTodos(Paquete.NuevaLista(l.firmada, l.firma))
        reconecta()
        null
    }

    // En el principal: quita un dispositivo de la cuenta
    fun desvincula(disp: ByteArray) {
        val p = base.perfil() ?: return
        check(p.principal) { "solo el dispositivo principal" }
        if (disp.contentEquals(p.publica)) return
        val version = (base.miLista()?.third ?: 0) + 1
        val l = Lista.firma(yo!!, version, misDisps().filterNot { it.clave.deB64().contentEquals(disp) })
        // Primero se reparte la lista, para que el quitado se entere, y luego se aplica aquí
        aTodos(Paquete.NuevaLista(l.firmada, l.firma))
        base.yo()?.let { adopta(it, l) }
        base.ponMiLista(l.firmada, l.firma, l.version)
    }

    private fun aTodos(p: Paquete) {
        val t = Trama.de(p)
        for (k in canales.keys.toList()) mandaA(k, t)
    }

    // Apuntes entre mis dispositivos

    private fun vinculado(q: Contacto): Paquete.ContactoVinculado {
        val l = base.listaDe(q.id)
        return Paquete.ContactoVinculado(
            q.clave.aB64(), q.nombre, q.verificado,
            base.disps(q.id).map { Paquete.DispVinculado(it.clave.aB64(), it.onion) },
            firma = l?.second, lista = l?.first,
        )
    }

    // Un apunte para mis otros dispositivos. Se entrega y se repite como cualquier mensaje.
    private fun apunte(dentro: Paquete) {
        val mio = base.yo() ?: return
        val m = Mensaje(UUID.randomUUID().toString(), mio.id, true, Tipo.SINCRO,
            Trama.json.encodeToString(Paquete.serializer(), dentro), System.currentTimeMillis(), Entrega.PENDIENTE)
        base.mete(m)
        ambito.launch { if (mandaATodos(mio.id, Trama.de(Paquete.Sincro(m.id, m.texto)))) base.ponEntrega(m.id, Entrega.ENVIADO) }
    }

    private fun apunta(disp: String, s: Paquete.Sincro) {
        if (!Trama.idValido(s.id) || s.dentro.length > Canal.MAX_TRAMA) return
        when (val d = runCatching { Trama.json.decodeFromString(Paquete.serializer(), s.dentro) }.getOrNull()) {
            is Paquete.Mandado -> {
                val q = runCatching { base.contactoPorClave(d.contacto.deB64()) }.getOrNull() ?: return
                if (q.soyYo || !Trama.idValido(d.id) || d.texto.length > MAX_TEXTO) return
                val tipo = if (d.tipo == "bell") Tipo.CAMPANA else Tipo.TEXTO
                val t = if (d.tipo == "file") "📄 " + nombreSeguro(d.texto) else limpia(d.texto, MAX_TEXTO, saltos = true)
                if (base.mete(Mensaje(d.id, q.id, true, tipo, t, d.hora.sensata(), Entrega.ENVIADO))) {
                    // Ya lo mandó el otro dispositivo: desde aquí no hay que mandarlo otra vez
                    for (x in base.disps(q.id)) base.entregado(d.id, x.clave)
                }
            }
            is Paquete.NuevoContacto -> importa(d.contacto)
            is Paquete.Quitado -> {
                val q = runCatching { base.contactoPorClave(d.contacto.deB64()) }.getOrNull()
                if (q != null && !q.soyYo) quita(q.id, d.bloqueado, sincro = false)
            }
            else -> return
        }
        mandaA(disp, Trama.de(Paquete.Recibido(s.id)))
    }

    private fun importa(v: Paquete.ContactoVinculado) {
        val cuenta = runCatching { v.cuenta.deB64() }.getOrNull()?.takeIf { it.size == 32 } ?: return
        if (cuenta.contentEquals(miCuenta) || base.contactoPorClave(cuenta)?.soyYo == true) return
        val nombre = limpia(v.nombre, Base.MAX_NOMBRE).ifBlank { Tr("contact.default_name") }
        val principal = v.disps.firstOrNull { it.clave == v.cuenta }
        val id = base.anade(principal?.onion?.takeIf { ONION.matches(it) } ?: "", cuenta, nombre, verificado = v.verificado, pendiente = false)
        base.cambiaContacto(id, bloqueado = false)
        val l = if (v.lista != null && v.firma != null) Lista.comprueba(v.lista, v.firma, cuenta) else null
        if (l != null) {
            base.cambiaDisps(id, dispsDe(id, l), l.firmada, l.firma, l.version)
        } else {
            // Sin lista firmada los demás quedan a prueba hasta que la enseñen (ver habla)
            for (d in v.disps) {
                val k = runCatching { d.clave.deB64() }.getOrNull()?.takeIf { it.size == 32 } ?: continue
                if (ONION.matches(d.onion)) base.anadeDisp(id, k, d.onion)
            }
        }
        toque.trySend(Unit)
    }

    // Imágenes de usuario

    private val avatarMandado = ConcurrentHashMap<String, Long>()

    private fun mandaMiAvatar(disp: String, huella: String) {
        // Como mucho una vez cada 10 s por dispositivo, que nadie nos haga mandarla en bucle
        val ahora = System.currentTimeMillis()
        if (ahora - (avatarMandado[disp] ?: 0) < 10_000) return
        val b = base.miAvatar() ?: return
        if (Avatares.huella(b) != huella) return
        avatarMandado[disp] = ahora
        mandaA(disp, Trama.de(Paquete.Avatar(huella, Base64.getEncoder().encodeToString(b))))
    }

    private fun recibeAvatar(q: Contacto, p: Paquete.Avatar) {
        if (p.datos.length > Avatares.MAX * 4 / 3 + 4) return
        val b = runCatching { Base64.getDecoder().decode(p.datos) }.getOrNull() ?: return
        if (!Avatares.pareceImagen(b) || Avatares.huella(b) != p.huella) return
        if (q.soyYo) base.ponMiAvatar(b) else base.ponAvatarDe(q.id, b, p.huella)
    }

    // Cambia o quita (con null) mi imagen y se lo dice a los conectados
    fun ponMiAvatar(b: ByteArray?) {
        require(b == null || Avatares.pareceImagen(b)) { "imagen no válida" }
        base.ponMiAvatar(b)
        avisaEstado()
    }

    // Ficheros

    private fun meOfrecen(contacto: Long, disp: String, p: Paquete.Ofrece) {
        if (!Trama.idValido(p.id) || p.tam !in 0..MAX_FICHERO || !HEX64.matches(p.sha256)) return
        val id = "$contacto:${p.id}"
        val nombre = nombreSeguro(p.nombre)
        val nuevo = base.meteFichero(Mensaje(id, contacto, false, Tipo.FICHERO, nombre, p.hora.sensata(), Entrega.ENTREGADO),
            Fichero(id, nombre, p.tam, p.sha256, null, Paso.OFRECIDO, 0, Veredicto.SIN_MIRAR, Tr("scan.not_scanned")), sinLeer = true)
        mandaA(disp, Trama.de(Paquete.Recibido(p.id)))
        if (!nuevo) return
        sucesos0.tryEmit(Suceso.Fichero(contacto, nombre))
    }

    // El usuario pulsa "Analizar": se mira el hash antes de decidir si lo baja.
    // No se hace solo al llegar la oferta: así un hash raro no sirve para saber cuándo estás conectado.
    fun miraHash(mensaje: String, sha256: String) {
        base.cambiaFichero(mensaje, veredicto = Veredicto.MIRANDO, informe = Tr("scan.checking"))
        ambito.launch {
            val r = runCatching { amenazas.mira(sha256) }
                .getOrElse { Amenazas.Resultado(Veredicto.ERROR, Tr("scan.error", it.message ?: it.javaClass.simpleName)) }
            base.cambiaFichero(mensaje, veredicto = r.veredicto, informe = r.informe)
        }
    }

    // El usuario acepta (o vuelve a intentar) bajar un fichero. Se pide a todos los dispositivos
    // del contacto y contesta el que lo tiene.
    fun aceptaFichero(mensaje: String): Boolean {
        val f = base.fichero(mensaje) ?: return false
        val contacto = base.contactoDe(mensaje) ?: return false
        if (f.paso == Paso.HECHO) return true
        bajadas[mensaje]?.let { ya ->
            // Una que nadie ha empezado a mandar en un minuto se da por perdida y se vuelve a pedir
            if (ya.disp.isNotEmpty() || System.currentTimeMillis() - ya.pedida < ESPERA_BAJADA) return true
            bajadas.remove(mensaje)
            runCatching { ya.sale.cierra(entero = false) }
        }
        if (!conectado(contacto)) return false
        // Se aparta antes de nada: dos pulsaciones seguidas no abren dos veces el mismo fichero
        if (!abriendo.add(mensaje)) return true
        // Lo llama la pantalla: abrir el fichero y escribir en el socket va aparte
        ambito.launch { try {
            val id = mensaje.substringAfter(':')
            // Se sigue la que ya hubiera a medias; si no hay, cifrada o no según la opción
            val dir = recibidosDe(contacto)
            val cifrada = File(dir, "$id.part${Cofre.EXT}")
            val enClaro = File(dir, "$id.part")
            val parte = when {
                cifrada.exists() -> cifrada
                enClaro.exists() -> enClaro
                base.cifraFicheros -> cifrada
                else -> enClaro
            }
            // Si quedó otra a medias en el otro formato, de cuando la opción era otra, sobra
            (if (parte == cifrada) enClaro else cifrada).delete()
            if (Cofre.tamano(parte) > f.tam) parte.delete()
            val k = base.claveFicheros()
            val sale = runCatching { Cofre.escribe(parte, k, sigue = true) }.getOrElse { parte.delete(); Cofre.escribe(parte, k) }
            val b = Bajada(contacto, "", id, f.tam, parte, sale)
            if (bajadas.putIfAbsent(mensaje, b) != null) { b.sale.cierra(entero = false); return@launch }
            base.cambiaFichero(mensaje, paso = Paso.BAJANDO, llevado = b.llevado)
            if (!mandaATodos(contacto, Trama.de(Paquete.Acepta(id, b.llevado)))) {
                bajadas.remove(mensaje); runCatching { b.sale.cierra(entero = false) }
                base.cambiaFichero(mensaje, paso = Paso.FALLIDO)
            }
        } finally {
            abriendo.remove(mensaje)
        } }
        return true
    }

    // Con la opción puesta, lo que se guardó en claro antes (versiones de antes, o con la opción
    // quitada) se cifra al arrancar. El de en claro se borra después de apuntar el nuevo.
    private fun cifraLosDeAntes() {
        if (!base.cifraFicheros) return
        val k = base.claveFicheros()
        val guardados = base.ficherosGuardados()
        // Si la app se cerró justo después de apuntar el cifrado y antes de borrar el de en claro,
        // ese se ha quedado suelto: se borra ahora
        for ((_, ruta) in guardados) {
            if (ruta.endsWith(Cofre.EXT)) File(ruta.removeSuffix(Cofre.EXT)).takeIf { it.isFile }?.delete()
        }
        for ((id, ruta) in guardados) {
            val viejo = File(ruta)
            if (Cofre.cifrado(viejo) || !viejo.isFile) continue
            if (subidas.keys.any { it.startsWith("$id/") }) continue
            val nuevo = File(viejo.path + Cofre.EXT)
            try {
                viejo.inputStream().use { e ->
                    Cofre.escribe(nuevo, k).use { s ->
                        val buf = ByteArray(64 * 1024)
                        while (true) { val n = e.read(buf); if (n < 0) break; s.escribe(buf, 0, n) }
                    }
                }
                base.cambiaFichero(id, ruta = nuevo.absolutePath, avisar = false)
                if (!viejo.delete()) viejo.deleteOnExit()
            } catch (e: Exception) {
                nuevo.delete()
                Log.d(ETIQUETA, "no se pudo cifrar un fichero guardado: ${e.message}")
            }
        }
    }

    // El contenido en claro de un fichero guardado en la app, para copiarlo donde diga el usuario
    fun abreFichero(ruta: String, desde: Long = 0): InputStream = Cofre.lee(File(ruta), base.claveFicheros(), desde)

    fun rechazaFichero(mensaje: String) {
        val contacto = base.contactoDe(mensaje) ?: return
        bajadas.remove(mensaje)?.let { runCatching { it.sale.cierra(entero = false) }; it.parte.delete() }
        base.cambiaFichero(mensaje, paso = Paso.RECHAZADO)
        ambito.launch { mandaATodos(contacto, Trama.de(Paquete.Rechaza(mensaje.substringAfter(':')))) }
    }

    private fun trozo(contacto: Long, disp: String, t: ByteArray) {
        val id = Trama.idTrozo(t)
        val mensaje = "$contacto:$id"
        var b = bajadas[mensaje] ?: return
        if (b.disp.isEmpty()) {
            // El primer trozo dice qué dispositivo manda el fichero. Los de otro se ignoran.
            b = Bajada(b.contacto, disp, b.id, b.tam, b.parte, b.sale, b.pedida).also { it.llevado = b.llevado; it.guardado = b.guardado }
            bajadas[mensaje] = b
        } else if (b.disp != disp) return
        val n = t.size - Trama.CABECERA
        if (b.llevado + n > b.tam) {
            fallaBajada(mensaje, b, Tr("file.too_big_announced"))
            return
        }
        try {
            b.sale.escribe(t, Trama.CABECERA, n)
        } catch (e: Exception) {
            // Disco lleno, por ejemplo: falla este fichero, no la conexión
            fallaBajada(mensaje, b, Tr("file.save_failed", e.message ?: e.javaClass.simpleName))
            return
        }
        b.llevado += n
        if (b.llevado - b.guardado >= PASO_PROGRESO) {
            b.guardado = b.llevado
            base.cambiaFichero(mensaje, llevado = b.llevado)
        }
    }

    private fun acabado(contacto: Long, disp: String, id: String) {
        val mensaje = "$contacto:$id"
        val b = bajadas[mensaje] ?: return
        // Un fichero vacío no manda ningún trozo y no se sabe quién lo envía: vale el que lo termina.
        // El tamaño y el SHA-256 se comprueban igual más abajo.
        if (b.disp.isNotEmpty() && b.disp != disp) return
        bajadas.remove(mensaje)
        val f = base.fichero(mensaje)
        if (f == null) {
            runCatching { b.sale.cierra(entero = false) }
            b.parte.delete()
            return
        }
        // Cualquier fallo al cerrarlo o al comprobarlo lo deja como fallido, con su botón de
        // reintentar, y no corta la conexión
        val bien = runCatching {
            b.sale.cierra(entero = true)
            Cofre.tamano(b.parte) == f.tam && abreFichero(b.parte.path).use { sha256(it) } == f.sha256
        }.getOrDefault(false)
        val destino = File(recibidosDe(contacto), id + if (Cofre.cifrado(b.parte)) Cofre.EXT else "")
        if (!bien || !b.parte.renameTo(destino)) {
            b.parte.delete()
            base.cambiaFichero(mensaje, paso = Paso.FALLIDO, llevado = 0, informe = f.informe + "\n⚠ " + Tr("file.hash_mismatch"))
            return
        }
        base.cambiaFichero(mensaje, paso = Paso.HECHO, llevado = f.tam, ruta = destino.absolutePath)
        mandaA(disp, Trama.de(Paquete.Cuadra(id)))
    }

    private fun fallaBajada(mensaje: String, b: Bajada, porque: String) {
        bajadas.remove(mensaje)
        runCatching { b.sale.cierra(entero = false) }
        b.parte.delete()
        val f = base.fichero(mensaje)
        base.cambiaFichero(mensaje, paso = Paso.FALLIDO, llevado = 0, informe = (f?.informe ?: "") + "\n⚠ $porque")
    }

    private fun loAceptan(contacto: Long, disp: String, p: Paquete.Acepta) {
        if (base.contactoDe(p.id) != contacto) return
        val f = base.fichero(p.id) ?: return
        val ruta = f.ruta ?: return
        // Cada dispositivo del contacto puede bajarlo una vez a la vez
        val clave = "${p.id}/$disp"
        if (p.desde !in 0..f.tam || subidas.containsKey(clave)) return
        base.cambiaFichero(p.id, paso = Paso.BAJANDO, llevado = p.desde)
        val t = ambito.launch(start = CoroutineStart.LAZY) {
            try {
                abreFichero(ruta, p.desde).use { entra ->
                    val buf = ByteArray(Trama.TAM_TROZO)
                    var ido = p.desde
                    var guardado = ido
                    while (isActive) {
                        val n = entra.readNBytes(buf, 0, buf.size)
                        if (n <= 0) break
                        if (!mandaA(disp, Trama.trozo(p.id, buf, n))) throw IOException("desconectado")
                        ido += n
                        if (ido - guardado >= PASO_PROGRESO) { guardado = ido; base.cambiaFichero(p.id, llevado = ido) }
                    }
                    base.cambiaFichero(p.id, llevado = ido)
                }
                mandaA(disp, Trama.de(Paquete.Acabado(p.id)))
            } catch (e: Exception) {
                base.cambiaFichero(p.id, paso = Paso.FALLIDO)
            } finally {
                subidas.remove(clave)
            }
        }
        subidas[clave] = Subida(disp, t)
        t.start()
    }

    // Lo que manda la pantalla

    fun mandaTexto(contacto: Long, texto: String) {
        val t = texto.trim().take(MAX_TEXTO)
        if (t.isEmpty()) return
        val m = Mensaje(UUID.randomUUID().toString(), contacto, true, Tipo.TEXTO, t, System.currentTimeMillis(), Entrega.PENDIENTE)
        base.mete(m)
        mandado(contacto, m, "text", t)
        ambito.launch { if (mandaATodos(contacto, Trama.de(Paquete.Texto(m.id, m.hora, t)))) base.ponEntrega(m.id, Entrega.ENVIADO) }
    }

    fun mandaCampana(contacto: Long) {
        val m = Mensaje(UUID.randomUUID().toString(), contacto, true, Tipo.CAMPANA, "", System.currentTimeMillis(), Entrega.PENDIENTE)
        base.mete(m)
        mandado(contacto, m, "bell", "")
        ambito.launch { if (mandaATodos(contacto, Trama.de(Paquete.Campana(m.id, m.hora)))) base.ponEntrega(m.id, Entrega.ENVIADO) }
    }

    private fun mandado(contacto: Long, m: Mensaje, tipo: String, texto: String) {
        val q = base.contacto(contacto) ?: return
        apunte(Paquete.Mandado(q.clave.aB64(), m.id, m.hora, tipo, texto))
    }

    // Copia el fichero elegido a la carpeta privada, saca su SHA-256 y lo ofrece.
    // [abre] da el original: en Android sale de un Uri y en el escritorio de un File.
    // Devuelve el error para enseñarlo, o null si fue bien.
    suspend fun mandaFichero(contacto: Long, original: String?, abre: () -> InputStream?): String? = withContext(Dispatchers.IO) {
        val nombre = nombreSeguro(original ?: Tr("file.default_name"))
        val id = UUID.randomUUID().toString()
        val destino = File(mandados, id + if (base.cifraFicheros) Cofre.EXT else "")
        val md = MessageDigest.getInstance("SHA-256")
        var tam = 0L
        abre()?.use { entra ->
            val sale = Cofre.escribe(destino, base.claveFicheros())
            // Si no se llega al final, por pasarse del tope o por un error, no queda nada a medias
            var entero = false
            try {
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = entra.read(buf)
                    if (n < 0) break
                    tam += n
                    if (tam > MAX_FICHERO) return@withContext Tr("file.over_limit", MAX_FICHERO / 1024 / 1024)
                    md.update(buf, 0, n)
                    sale.escribe(buf, 0, n)
                }
                entero = true
            } finally {
                sale.cierra(entero)
                if (!entero) destino.delete()
            }
        } ?: return@withContext Tr("file.cannot_read")
        val hash = md.digest().aHex()
        val ahora = System.currentTimeMillis()
        val m = Mensaje(id, contacto, true, Tipo.FICHERO, nombre, ahora, Entrega.PENDIENTE)
        base.meteFichero(m, Fichero(id, nombre, tam, hash, destino.absolutePath, Paso.OFRECIDO, 0, Veredicto.LIMPIO, ""), sinLeer = false)
        mandado(contacto, m, "file", nombre)
        if (mandaATodos(contacto, Trama.de(Paquete.Ofrece(id, ahora, nombre, tam, hash)))) base.ponEntrega(id, Entrega.ENVIADO)
        null
    }

    // Mi invitación. En un vinculado lleva la clave de este dispositivo además de la de la cuenta.
    // Cada vez sale una ficha nueva, que vale una sola vez y durante 5 minutos.
    fun miInvitacion(): String? {
        val p = base.perfil() ?: return null
        val onion = p.onion ?: return null
        val caduca = System.currentTimeMillis() / 1000 + Invitacion.VIDA
        val ficha = Sodio.azar(Invitacion.FICHA)
        fichas[ficha.aB64()] = caduca
        return Invitacion(onion, p.cuenta, p.nombre, p.publica, caduca, ficha).texto()
    }

    // ¿Es una invitación de mi propia cuenta, de este dispositivo o de otro mío?
    fun esMia(i: Invitacion) = i.cuenta.contentEquals(miCuenta)

    // Añade un contacto desde su invitación y se lo pasa a mis otros dispositivos. Con [verificado],
    // un QR escaneado en persona, puede además corregir la dirección de un contacto que ya estaba.
    fun anade(i: Invitacion, verificado: Boolean): Long {
        val mismo = i.disp.contentEquals(i.cuenta)
        val nuevo = base.contactoPorClave(i.cuenta) == null
        val id = base.anade(if (mismo) i.onion else "", i.cuenta, i.nombre, verificado = verificado, pendiente = false)
        base.cambiaContacto(id, bloqueado = false)
        // De un dispositivo vinculado: queda a prueba hasta que enseñe la lista firmada
        if (!mismo) base.anadeDisp(id, i.disp, i.onion)
        // La ficha se gasta en el primer saludo. Si caduca antes, el contacto a medias se borra.
        if (nuevo) base.guardaFicha(id, i.ficha, i.caduca)
        base.contacto(id)?.let { apunte(Paquete.NuevoContacto(vinculado(it))) }
        reconecta()
        return id
    }

    fun aceptaSolicitud(contacto: Long) {
        base.cambiaContacto(contacto, pendiente = false, bloqueado = false)
        base.contacto(contacto)?.let { apunte(Paquete.NuevoContacto(vinculado(it))) }
        reconecta()
    }

    // Borra la conversación y los ficheros, también del disco. Con [bloquear] el contacto se queda
    // en la lista como bloqueado para rechazar sus conexiones; si no, desaparece del todo.
    fun quita(contacto: Long, bloquear: Boolean, sincro: Boolean = true) {
        val q = base.contacto(contacto) ?: return
        if (q.soyYo) return
        // Lo que esté a medias vive en la carpeta del contacto, que se borra entera más abajo
        val ficheros = base.rutas(contacto).map(::File)
        val claves = base.disps(contacto).map { it.clave.aHex() }
        // Primero la base de datos y luego las conexiones (ver habla)
        if (bloquear) {
            base.borraMensajes(contacto)
            base.cambiaContacto(contacto, bloqueado = true, pendiente = false)
        } else {
            base.borraContacto(contacto)
        }
        for (k in claves + dueno.filterValues { it == contacto }.keys) {
            canales.remove(k)?.forEach { it.cierra() }
            dueno.remove(k)
            seFue(k)
        }
        estados0.update { it - contacto }
        ficheros.forEach { it.delete() }
        File(recibidos, contacto.toString()).deleteRecursively()
        if (sincro) apunte(Paquete.Quitado(q.clave.aB64(), bloquear))
    }

    // Avisa a todos, contactos y mis otros dispositivos, de un cambio de nombre, frase, estado o imagen
    fun avisaEstado() {
        val p = base.perfil() ?: return
        val t = Trama.de(Paquete.Estado(p.nombre, p.frase, estadoPublico(p.estado), p.huellaAvatar))
        ambito.launch { canales.keys.toList().forEach { mandaA(it, t) } }
    }

    companion object {
        private const val ETIQUETA = "Red"
        const val MAX_TEXTO = 8000
        const val MAX_FICHERO = 200L * 1024 * 1024
        const val PREFIJO_VINCULO = "enigmessage-link:v1/"
        private const val VIDA_VINCULO = 10 * 60_000L
        private const val MAX_PENDIENTES = 50
        private const val MAX_SALUDOS = 8
        private const val ESPERA_BAJADA = 60_000L
        private const val MAX_EXTRANOS = 16
        private val HEX64 = Regex("^[0-9a-f]{64}$")
        private val ONION = Regex("^[a-z2-7]{56}$")
        private const val CORTA = 30_000L
        // Un ping cada 2 minutos: la mitad de despertares de la radio que antes. Canal da por
        // muerta una conexión callada durante 5.
        private const val PING = 120_000L
        private const val VUELTA = 60_000L
        private const val REPITE_TRAS = 30_000L
        private const val PASO_PROGRESO = 256L * 1024

        private fun Long.sensata(): Long {
            val ahora = System.currentTimeMillis()
            return if (this in (ahora - 365L * 86_400_000)..(ahora + 300_000)) this else ahora
        }

        // Fuera los caracteres de control y los de formato de Unicode (U+202E y compañía cambian el
        // sentido del texto y hacen pasar "fdp.exe" por ".pdf"; U+200B no se ve). Se deja U+200D,
        // que une los emojis compuestos. Se corta por caracteres completos, sin partir un emoji.
        fun limpia(s: String, max: Int, saltos: Boolean = false): String {
            val sb = StringBuilder()
            var n = 0
            s.codePoints().forEach { cp ->
                val vale = when (Character.getType(cp).toByte()) {
                    Character.CONTROL -> saltos && cp == '\n'.code
                    Character.FORMAT -> cp == 0x200D
                    else -> true
                }
                if (vale && n < max) { sb.appendCodePoint(cp); n++ }
            }
            return sb.toString().trim()
        }

        private val RESERVADOS = Regex("^(con|prn|aux|nul|com[1-9]|lpt[1-9])(\\..*)?$", RegexOption.IGNORE_CASE)

        // Un nombre de fichero que no engañe ni en Linux ni en Windows: sin rutas, sin los caracteres
        // que Windows no admite (los dos puntos abren un flujo alternativo en NTFS), sin puntos ni
        // espacios al final (Windows los quita y "programa.exe." acabaría siendo "programa.exe")
        // y sin los nombres reservados de Windows
        fun nombreSeguro(n: String): String {
            val b = limpia(n.substringAfterLast('/').substringAfterLast('\\'), 120)
                .replace(Regex("[:*?\"<>|]"), "_")
                .trim('.', ' ')
            return when {
                b.isBlank() -> Tr("file.default_name")
                RESERVADOS.matches(b) -> "_$b"
                else -> b
            }
        }

        fun sha256(s: InputStream): String {
            val md = MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(64 * 1024)
            while (true) { val n = s.read(buf); if (n < 0) break; md.update(buf, 0, n) }
            return md.digest().aHex()
        }
    }
}
