/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.data

import com.enigmessage.crypto.Sodio
import com.enigmessage.i18n.Tr

// Opciones de seguridad. Van dentro de la base de datos cifrada, no en las preferencias.

// Lo que enseñan los avisos de mensajes nuevos
enum class Contenido(val cod: String) {
    TODO("all"),
    NOMBRE("name"),
    NADA("none");

    companion object {
        // Por defecto solo quién escribe: el texto de una notificación lo puede guardar el sistema
        // fuera de la base cifrada (Windows guarda su historial en disco, sin cifrar)
        fun de(cod: String?) = entries.firstOrNull { it.cod == cod } ?: NOMBRE
    }
}

var Base.contenidoAvisos: Contenido
    get() = Contenido.de(ajuste("notify_content"))
    set(v) = ponAjuste("notify_content", v.cod)

// Viene puesto: los ficheros nuevos se guardan cifrados dentro de la app
var Base.cifraFicheros: Boolean
    get() = ajuste("encrypt_files") != "0"
    set(v) = ponAjuste("encrypt_files", if (v) "1" else "0")

// La clave de los ficheros cifrados. Sale una al azar la primera vez y se queda en la base de
// datos, que ya va cifrada con la contraseña. Si se borra la cuenta, se va con ella.
fun Base.claveFicheros(): ByteArray {
    ajuste("files_key")?.let { return it.deB64() }
    val k = Sodio.azar(32)
    ponAjuste("files_key", k.aB64())
    return k
}

// Título y texto de un aviso según lo que se haya elegido enseñar
fun aviso(c: Contenido, titulo: String, texto: String): Pair<String, String> = when (c) {
    Contenido.TODO -> titulo to texto
    Contenido.NOMBRE -> titulo to Tr("notify.new_message")
    Contenido.NADA -> "Enigmessage" to Tr("notify.new_message")
}
