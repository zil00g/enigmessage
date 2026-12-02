/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

// Todo lo que guarda la app, en SQLite cifrado. [cambios] le dice a la pantalla que vuelva a leer.
// Los nombres de tablas y columnas son los de siempre: hay bases de datos guardadas así.
class Base(private val sql: Sql) {
    private val cambios0 = MutableStateFlow(0L)
    val cambios: StateFlow<Long> = cambios0

    init {
        migra()
    }

    // La versión va en su propia tabla porque el SQLiteOpenHelper de Android ya usa PRAGMA user_version
    private fun migra() {
        sql.haz("CREATE TABLE IF NOT EXISTS schema_version (version INTEGER NOT NULL)")
        val v = sql.busca("SELECT version FROM schema_version") { it.ent(0) }.firstOrNull() ?: 0
        if (v >= VERSION) return
        sql.todoJunto {
            if (v < 1) {
                sql.haz("CREATE TABLE profile (id INTEGER PRIMARY KEY CHECK (id = 1), name TEXT NOT NULL, psm TEXT NOT NULL DEFAULT '', presence TEXT NOT NULL, pk BLOB NOT NULL, sk BLOB NOT NULL, onion_key TEXT, onion TEXT)")
                sql.haz("CREATE TABLE contacts (id INTEGER PRIMARY KEY AUTOINCREMENT, onion TEXT NOT NULL, pk BLOB NOT NULL UNIQUE, name TEXT NOT NULL, psm TEXT NOT NULL DEFAULT '', verified INTEGER NOT NULL DEFAULT 0, pending INTEGER NOT NULL DEFAULT 0, blocked INTEGER NOT NULL DEFAULT 0)")
                sql.haz("CREATE TABLE messages (id TEXT PRIMARY KEY, contact_id INTEGER NOT NULL REFERENCES contacts(id) ON DELETE CASCADE, outgoing INTEGER NOT NULL, kind TEXT NOT NULL, body TEXT NOT NULL, ts INTEGER NOT NULL, state TEXT NOT NULL, unread INTEGER NOT NULL DEFAULT 0)")
                sql.haz("CREATE INDEX messages_contact ON messages(contact_id, ts)")
                sql.haz("CREATE TABLE files (msg_id TEXT PRIMARY KEY REFERENCES messages(id) ON DELETE CASCADE, name TEXT NOT NULL, size INTEGER NOT NULL, sha256 TEXT NOT NULL, path TEXT, transfer TEXT NOT NULL, transferred INTEGER NOT NULL DEFAULT 0, verdict TEXT NOT NULL, report TEXT NOT NULL DEFAULT '')")
                sql.haz("CREATE TABLE settings (key TEXT PRIMARY KEY, value TEXT NOT NULL)")
            }
            if (v < 2) {
                sql.haz("ALTER TABLE profile ADD COLUMN avatar BLOB")
                sql.haz("ALTER TABLE profile ADD COLUMN avatar_hash TEXT")
                sql.haz("ALTER TABLE contacts ADD COLUMN avatar BLOB")
                sql.haz("ALTER TABLE contacts ADD COLUMN avatar_hash TEXT")
            }
            if (v < 3) {
                sql.haz("ALTER TABLE profile ADD COLUMN account_pk BLOB")
                sql.haz("ALTER TABLE profile ADD COLUMN device_name TEXT NOT NULL DEFAULT ''")
                sql.haz("ALTER TABLE profile ADD COLUMN device_list TEXT")
                sql.haz("ALTER TABLE profile ADD COLUMN device_sig TEXT")
                sql.haz("ALTER TABLE profile ADD COLUMN device_version INTEGER NOT NULL DEFAULT 0")
                sql.haz("ALTER TABLE contacts ADD COLUMN is_self INTEGER NOT NULL DEFAULT 0")
                sql.haz("ALTER TABLE contacts ADD COLUMN device_list TEXT")
                sql.haz("ALTER TABLE contacts ADD COLUMN device_sig TEXT")
                sql.haz("ALTER TABLE contacts ADD COLUMN device_version INTEGER NOT NULL DEFAULT 0")
                sql.haz("CREATE TABLE devices (contact_id INTEGER NOT NULL REFERENCES contacts(id) ON DELETE CASCADE, pk BLOB NOT NULL UNIQUE, onion TEXT NOT NULL, name TEXT NOT NULL DEFAULT '', added_at INTEGER NOT NULL DEFAULT 0)")
                sql.haz("CREATE INDEX devices_contact ON devices(contact_id)")
                // Qué dispositivo ha confirmado cada mensaje
                sql.haz("CREATE TABLE deliveries (msg_id TEXT NOT NULL REFERENCES messages(id) ON DELETE CASCADE, device_pk BLOB NOT NULL, PRIMARY KEY (msg_id, device_pk))")
                // Hasta entonces cada contacto era un solo dispositivo
                sql.haz("INSERT INTO devices (contact_id, pk, onion) SELECT id, pk, onion FROM contacts")
            }
            if (v < 4) {
                sql.haz("ALTER TABLE contacts ADD COLUMN invite_token BLOB")
                sql.haz("ALTER TABLE contacts ADD COLUMN invite_expiry INTEGER NOT NULL DEFAULT 0")
            }
            if (v < 5) {
                // Las claves de API ataban a la persona con todo lo que recibe. Fuera.
                sql.haz("DELETE FROM settings WHERE key IN ('vt_api_key', 'abusech_api_key', 'otx_api_key', 'metadefender_api_key', 'opensourcemalware_api_key')")
            }
            sql.haz("DELETE FROM schema_version")
            sql.haz("INSERT INTO schema_version (version) VALUES (?)", VERSION.toLong())
        }
    }

    private fun avisa() {
        cambios0.value = cambios0.value + 1
    }

    // UPDATE solo con lo que trae valor
    private fun cambia(tabla: String, v: Map<String, Any?>, donde: String, vararg args: Any?) {
        if (v.isEmpty()) return
        val set = v.keys.joinToString(", ") { "$it = ?" }
        sql.haz("UPDATE $tabla SET $set WHERE $donde", *(v.values.toList() + args.toList()).toTypedArray())
    }

    private fun Boolean.bit() = if (this) 1L else 0L

    // Perfil

    fun perfil(): Perfil? = sql.busca(
        "SELECT name, psm, presence, pk, sk, onion_key, onion, avatar_hash, account_pk, device_name FROM profile WHERE id = 1"
    ) {
        val pk = it.bytes(3)!!
        Perfil(it.texto(0)!!, it.texto(1)!!, Estado.de(it.texto(2)), pk, it.bytes(4)!!, it.texto(5), it.texto(6), it.texto(7),
            it.bytes(8) ?: pk, it.texto(9)!!)
    }.firstOrNull()

    // La lista firmada de mis dispositivos. null mientras solo hay uno.
    fun miLista(): Triple<String, String, Long>? =
        sql.busca("SELECT device_list, device_sig, device_version FROM profile WHERE id = 1 AND device_list IS NOT NULL") {
            Triple(it.texto(0)!!, it.texto(1)!!, it.num(2))
        }.firstOrNull()

    fun ponMiLista(firmada: String, firma: String, version: Long) {
        sql.haz("UPDATE profile SET device_list = ?, device_sig = ?, device_version = ? WHERE id = 1", firmada, firma, version)
        avisa()
    }

    fun entraEnCuenta(cuenta: ByteArray, nombreDisp: String) {
        sql.haz("UPDATE profile SET account_pk = ?, device_name = ? WHERE id = 1", cuenta, nombreDisp)
        avisa()
    }

    fun ponNombreDisp(n: String) {
        sql.haz("UPDATE profile SET device_name = ? WHERE id = 1", n.take(MAX_NOMBRE))
        avisa()
    }

    fun creaPerfil(nombre: String, publica: ByteArray, secreta: ByteArray) {
        sql.haz("INSERT INTO profile (id, name, presence, pk, sk) VALUES (1, ?, ?, ?, ?)", nombre, Estado.CONECTADO.cod, publica, secreta)
        avisa()
    }

    fun cambiaPerfil(nombre: String? = null, frase: String? = null, estado: Estado? = null, claveOnion: String? = null, onion: String? = null) {
        val v = buildMap {
            nombre?.let { put("name", it) }
            frase?.let { put("psm", it) }
            estado?.let { put("presence", it.cod) }
            claveOnion?.let { put("onion_key", it) }
            onion?.let { put("onion", it) }
        }
        cambia("profile", v, "id = 1")
        avisa()
    }

    fun miAvatar(): ByteArray? = sql.busca("SELECT avatar FROM profile WHERE id = 1") { it.bytes(0) }.firstOrNull()

    // null quita la imagen
    fun ponMiAvatar(b: ByteArray?) {
        sql.haz("UPDATE profile SET avatar = ?, avatar_hash = ? WHERE id = 1", b, b?.let(Avatares::huella))
        avisa()
    }

    // Contactos

    private fun aContacto(f: Fila) = Contacto(
        id = f.num(0), onion = f.texto(1)!!, clave = f.bytes(2)!!, nombre = f.texto(3)!!,
        frase = f.texto(4)!!, verificado = f.ent(5) == 1, pendiente = f.ent(6) == 1,
        bloqueado = f.ent(7) == 1, sinLeer = f.ent(8), huellaAvatar = f.texto(9),
        soyYo = f.ent(10) == 1, versionLista = f.num(11),
    )

    private val colsContacto = "c.id, c.onion, c.pk, c.name, c.psm, c.verified, c.pending, c.blocked, " +
        "(SELECT COUNT(*) FROM messages m WHERE m.contact_id = c.id AND m.unread = 1), c.avatar_hash, c.is_self, c.device_version"

    // Los contactos de verdad, sin el que agrupa mis dispositivos
    fun contactos(): List<Contacto> =
        sql.busca("SELECT $colsContacto FROM contacts c WHERE c.is_self = 0 ORDER BY c.name COLLATE NOCASE", fila = ::aContacto)

    // Todo lo que hay que llamar: los contactos y, si tengo varios dispositivos, los míos
    fun todos(): List<Contacto> = sql.busca("SELECT $colsContacto FROM contacts c", fila = ::aContacto)

    fun yo(): Contacto? = sql.busca("SELECT $colsContacto FROM contacts c WHERE c.is_self = 1", fila = ::aContacto).firstOrNull()

    fun creaYo(cuenta: ByteArray, nombre: String): Long {
        yo()?.let { return it.id }
        val id = sql.busca("INSERT INTO contacts (onion, pk, name, verified, pending, is_self) VALUES ('', ?, ?, 1, 0, 1) RETURNING id",
            cuenta, nombre.take(MAX_NOMBRE)) { it.num(0) }.single()
        avisa()
        return id
    }

    fun contacto(id: Long): Contacto? = sql.busca("SELECT $colsContacto FROM contacts c WHERE c.id = ?", id, fila = ::aContacto).firstOrNull()

    fun contactoPorClave(clave: ByteArray): Contacto? =
        sql.busca("SELECT $colsContacto FROM contacts c WHERE c.pk = ?", clave, fila = ::aContacto).firstOrNull()

    fun anade(onion: String, clave: ByteArray, nombre: String, verificado: Boolean, pendiente: Boolean): Long {
        contactoPorClave(clave)?.let { ya ->
            val v = buildMap {
                // Un enlace sin verificar no puede cambiar la dirección de un contacto que ya existe:
                // no le suplantaría, pero nos dejaría sin poder hablar con él
                if (verificado || ya.pendiente) put("onion", onion)
                if (verificado) put("verified", 1L)
                if (!pendiente) put("pending", 0L)
            }
            cambia("contacts", v, "id = ?", ya.id)
            avisa()
            return ya.id
        }
        val id = sql.busca("INSERT INTO contacts (onion, pk, name, verified, pending) VALUES (?, ?, ?, ?, ?) RETURNING id",
            onion, clave, nombre.take(MAX_NOMBRE), verificado.bit(), pendiente.bit()) { it.num(0) }.single()
        // El principal de una cuenta tiene la misma clave que la cuenta
        sql.haz("INSERT OR IGNORE INTO devices (contact_id, pk, onion, added_at) VALUES (?, ?, ?, ?)", id, clave, onion, System.currentTimeMillis())
        avisa()
        return id
    }

    fun cambiaContacto(id: Long, nombre: String? = null, frase: String? = null, verificado: Boolean? = null, pendiente: Boolean? = null, bloqueado: Boolean? = null) {
        val v = buildMap {
            nombre?.let { put("name", it.take(MAX_NOMBRE)) }
            frase?.let { put("psm", it.take(MAX_FRASE)) }
            verificado?.let { put("verified", it.bit()) }
            pendiente?.let { put("pending", it.bit()) }
            bloqueado?.let { put("blocked", it.bit()) }
        }
        cambia("contacts", v, "id = ?", id)
        avisa()
    }

    fun avatarDe(id: Long): ByteArray? = sql.busca("SELECT avatar FROM contacts WHERE id = ?", id) { it.bytes(0) }.firstOrNull()

    fun ponAvatarDe(id: Long, b: ByteArray?, huella: String?) {
        sql.haz("UPDATE contacts SET avatar = ?, avatar_hash = ? WHERE id = ?", b, huella, id)
        avisa()
    }

    fun guardaFicha(id: Long, ficha: ByteArray, caduca: Long) {
        sql.haz("UPDATE contacts SET invite_token = ?, invite_expiry = ? WHERE id = ?", ficha, caduca, id)
    }

    fun ficha(id: Long): ByteArray? = sql.busca("SELECT invite_token FROM contacts WHERE id = ?", id) { it.bytes(0) }.firstOrNull()

    fun gastaFicha(id: Long) {
        sql.haz("UPDATE contacts SET invite_token = NULL, invite_expiry = 0 WHERE id = ?", id)
    }

    fun fichasCaducadas(ahora: Long): List<Long> =
        sql.busca("SELECT id FROM contacts WHERE invite_token IS NOT NULL AND invite_expiry < ?", ahora) { it.num(0) }

    // También se van sus mensajes y dispositivos (ON DELETE CASCADE)
    fun borraContacto(id: Long) {
        sql.haz("DELETE FROM contacts WHERE id = ?", id)
        avisa()
    }

    // Dispositivos

    private fun aDisp(f: Fila) = Dispositivo(f.num(0), f.bytes(1)!!, f.texto(2)!!, f.texto(3)!!, f.num(4))

    fun disps(contacto: Long): List<Dispositivo> =
        sql.busca("SELECT contact_id, pk, onion, name, added_at FROM devices WHERE contact_id = ?", contacto, fila = ::aDisp)

    fun dispPorClave(clave: ByteArray): Dispositivo? =
        sql.busca("SELECT contact_id, pk, onion, name, added_at FROM devices WHERE pk = ?", clave, fila = ::aDisp).firstOrNull()

    fun listaDe(contacto: Long): Pair<String, String>? =
        sql.busca("SELECT device_list, device_sig FROM contacts WHERE id = ? AND device_list IS NOT NULL", contacto) {
            it.texto(0)!! to it.texto(1)!!
        }.firstOrNull()

    // Un dispositivo a prueba: no se fía de él hasta ver la lista firmada que lo trae
    fun anadeDisp(contacto: Long, clave: ByteArray, onion: String) {
        sql.haz("INSERT OR IGNORE INTO devices (contact_id, pk, onion, added_at) VALUES (?, ?, ?, ?)", contacto, clave, onion, System.currentTimeMillis())
        avisa()
    }

    // El principal (el de la clave de la cuenta) no se quita nunca
    fun quitaDisp(clave: ByteArray, contacto: Long) {
        sql.haz("DELETE FROM devices WHERE pk = ? AND contact_id = ? AND pk <> (SELECT c.pk FROM contacts c WHERE c.id = ?)", clave, contacto, contacto)
        avisa()
    }

    // Pone los dispositivos de una lista ya comprobada. Los nuevos se apuntan con la hora de ahora
    // y no reciben lo que se mandó antes de que existieran.
    fun cambiaDisps(contacto: Long, nuevos: List<Dispositivo>, firmada: String, firma: String, version: Long) {
        sql.todoJunto {
            val quedan = nuevos.map { it.clave }
            for (d in disps(contacto)) {
                if (quedan.none { it.contentEquals(d.clave) }) sql.haz("DELETE FROM devices WHERE pk = ?", d.clave)
            }
            for (d in nuevos) {
                // Una clave que ya es de otro contacto no se mueve: sería intentar suplantarle
                val ya = dispPorClave(d.clave)
                if (ya != null && ya.contacto != contacto) continue
                if (ya == null) {
                    sql.haz("INSERT INTO devices (contact_id, pk, onion, name, added_at) VALUES (?, ?, ?, ?, ?)",
                        contacto, d.clave, d.onion, d.nombre.take(MAX_NOMBRE), System.currentTimeMillis())
                } else {
                    sql.haz("UPDATE devices SET onion = ?, name = ? WHERE pk = ?", d.onion, d.nombre.take(MAX_NOMBRE), d.clave)
                }
            }
            sql.haz("UPDATE contacts SET device_list = ?, device_sig = ?, device_version = ? WHERE id = ?", firmada, firma, version, contacto)
        }
        avisa()
    }

    // Entregas por dispositivo

    fun entregado(mensaje: String, disp: ByteArray) {
        sql.haz("INSERT OR IGNORE INTO deliveries (msg_id, device_pk) VALUES (?, ?)", mensaje, disp)
    }

    // Lo que un dispositivo del contacto aún no ha confirmado, desde que ese dispositivo existe
    fun sinEntregar(contacto: Long, d: Dispositivo): List<Mensaje> = sql.busca(
        "SELECT $colsMensaje FROM messages m LEFT JOIN files f ON f.msg_id = m.id " +
            "WHERE m.contact_id = ? AND m.outgoing = 1 AND m.ts >= ? AND m.state <> 'FAILED' " +
            "AND NOT EXISTS (SELECT 1 FROM deliveries d WHERE d.msg_id = m.id AND d.device_pk = ?) ORDER BY m.ts",
        contacto, d.desde, d.clave, fila = ::aMensaje,
    )

    // Mensajes

    fun mete(m: Mensaje, sinLeer: Boolean = false): Boolean {
        val ok = sql.haz(
            "INSERT OR IGNORE INTO messages (id, contact_id, outgoing, kind, body, ts, state, unread) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
            m.id, m.contacto, m.mio.bit(), m.tipo.cod, m.texto, m.hora, m.entrega.cod, sinLeer.bit(),
        ) > 0
        if (ok) avisa()
        return ok
    }

    fun ponEntrega(id: String, e: Entrega) {
        sql.haz("UPDATE messages SET state = ? WHERE id = ?", e.cod, id)
        avisa()
    }

    fun leido(contacto: Long) {
        if (sql.haz("UPDATE messages SET unread = 0 WHERE contact_id = ? AND unread = 1", contacto) > 0) avisa()
    }

    private fun aMensaje(f: Fila): Mensaje {
        val fichero = if (f.nulo(7)) null else Fichero(
            f.texto(0)!!, f.texto(7)!!, f.num(8), f.texto(9)!!, f.texto(10),
            Paso.de(f.texto(11)!!), f.num(12), Veredicto.de(f.texto(13)!!), f.texto(14)!!,
        )
        return Mensaje(f.texto(0)!!, f.num(1), f.ent(2) == 1, Tipo.de(f.texto(3)!!), f.texto(4)!!,
            f.num(5), Entrega.de(f.texto(6)!!), fichero)
    }

    private val colsMensaje = "m.id, m.contact_id, m.outgoing, m.kind, m.body, m.ts, m.state, " +
        "f.name, f.size, f.sha256, f.path, f.transfer, f.transferred, f.verdict, f.report"

    fun mensajes(contacto: Long, max: Int = 500): List<Mensaje> = sql.busca(
        "SELECT * FROM (SELECT $colsMensaje FROM messages m LEFT JOIN files f ON f.msg_id = m.id " +
            "WHERE m.contact_id = ? ORDER BY m.ts DESC LIMIT ?) ORDER BY ts",
        contacto, max.toLong(), fila = ::aMensaje,
    )

    // Lo mandado que el otro aún no ha confirmado
    fun sinConfirmar(contacto: Long): List<Mensaje> = sql.busca(
        "SELECT $colsMensaje FROM messages m LEFT JOIN files f ON f.msg_id = m.id " +
            "WHERE m.contact_id = ? AND m.outgoing = 1 AND m.state IN ('PENDING', 'SENT') ORDER BY m.ts",
        contacto, fila = ::aMensaje,
    )

    fun borraMensajes(contacto: Long) {
        sql.haz("DELETE FROM messages WHERE contact_id = ?", contacto)
        avisa()
    }

    fun contactoDe(mensaje: String): Long? =
        sql.busca("SELECT contact_id FROM messages WHERE id = ?", mensaje) { it.num(0) }.firstOrNull()

    // Ficheros

    // Todos los ficheros que hay en disco, con el mensaje al que van
    fun ficherosGuardados(): List<Pair<String, String>> =
        sql.busca("SELECT msg_id, path FROM files WHERE path IS NOT NULL") { it.texto(0)!! to it.texto(1)!! }

    fun rutas(contacto: Long): List<String> = sql.busca(
        "SELECT f.path FROM files f JOIN messages m ON m.id = f.msg_id WHERE m.contact_id = ? AND f.path IS NOT NULL", contacto,
    ) { it.texto(0)!! }

    // El mensaje y su fichero van juntos y se avisa al final, para que nunca se vea uno sin el otro
    fun meteFichero(m: Mensaje, f: Fichero, sinLeer: Boolean): Boolean {
        val ok = sql.todoJunto {
            val dentro = sql.haz(
                "INSERT OR IGNORE INTO messages (id, contact_id, outgoing, kind, body, ts, state, unread) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                m.id, m.contacto, m.mio.bit(), m.tipo.cod, m.texto, m.hora, m.entrega.cod, sinLeer.bit(),
            ) > 0
            if (dentro) sql.haz(
                "INSERT OR IGNORE INTO files (msg_id, name, size, sha256, path, transfer, transferred, verdict, report) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                f.mensaje, f.nombre, f.tam, f.sha256, f.ruta, f.paso.cod, f.llevado, f.veredicto.cod, f.informe,
            )
            dentro
        }
        if (ok) avisa()
        return ok
    }

    fun meteSoloFichero(f: Fichero) {
        sql.haz(
            "INSERT OR IGNORE INTO files (msg_id, name, size, sha256, path, transfer, transferred, verdict, report) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
            f.mensaje, f.nombre, f.tam, f.sha256, f.ruta, f.paso.cod, f.llevado, f.veredicto.cod, f.informe,
        )
        avisa()
    }

    fun fichero(mensaje: String): Fichero? = sql.busca(
        "SELECT msg_id, name, size, sha256, path, transfer, transferred, verdict, report FROM files WHERE msg_id = ?", mensaje,
    ) {
        Fichero(it.texto(0)!!, it.texto(1)!!, it.num(2), it.texto(3)!!, it.texto(4),
            Paso.de(it.texto(5)!!), it.num(6), Veredicto.de(it.texto(7)!!), it.texto(8)!!)
    }.firstOrNull()

    fun cambiaFichero(mensaje: String, paso: Paso? = null, llevado: Long? = null, ruta: String? = null,
                      veredicto: Veredicto? = null, informe: String? = null, avisar: Boolean = true) {
        val v = buildMap {
            paso?.let { put("transfer", it.cod) }
            llevado?.let { put("transferred", it) }
            ruta?.let { put("path", it) }
            veredicto?.let { put("verdict", it.cod) }
            informe?.let { put("report", it) }
        }
        cambia("files", v, "msg_id = ?", mensaje)
        if (avisar) avisa()
    }

    // Ajustes: claves de las API y poco más

    fun ajuste(clave: String): String? = sql.busca("SELECT value FROM settings WHERE key = ?", clave) { it.texto(0) }.firstOrNull()

    fun ponAjuste(clave: String, valor: String?) {
        if (valor.isNullOrBlank()) sql.haz("DELETE FROM settings WHERE key = ?", clave)
        else sql.haz("INSERT OR REPLACE INTO settings (key, value) VALUES (?, ?)", clave, valor.trim())
        avisa()
    }

    // Este dispositivo lo han desvinculado: se va todo, también la identidad
    fun borraTodo() {
        sql.todoJunto {
            for (t in listOf("deliveries", "files", "messages", "devices", "contacts", "settings", "profile")) sql.haz("DELETE FROM $t")
        }
        avisa()
    }

    fun cierra() = sql.cierra()

    companion object {
        const val MAX_NOMBRE = 64
        const val MAX_FRASE = 128
        private const val VERSION = 5
    }
}
