/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.enigmessage.crypto.Boveda
import com.enigmessage.i18n.Tr
import java.io.File
import javax.swing.SwingUtilities

// Lo de toda la app de escritorio: la sesión, qué ventanas hay abiertas y el aspecto
class EstadoApp {
    var sesion by mutableStateOf<Sesion?>(null)
    var conectado by mutableStateOf(false)

    val chats = mutableStateListOf<Long>()
    // Conversaciones a las que acaba de llegar un campanazo: su ventana tiembla
    val suenan = mutableStateListOf<Long>()
    var anadir by mutableStateOf(false)
    var opciones by mutableStateOf(false)
    var acerca by mutableStateOf(false)
    var infoDe by mutableStateOf<Long?>(null)
    var alFrente by mutableStateOf<Long?>(null)
    // Aviso corto debajo de la lista de contactos
    var aviso by mutableStateOf<String?>(null)

    var aspecto by mutableStateOf(Preferencias.aspecto)
    var modo by mutableStateOf(Preferencias.modo)

    fun abreChat(id: Long) {
        if (id !in chats) chats += id
        alFrente = id
    }

    // El principal ha desvinculado este equipo y la cuenta ya está vacía: se cierra la sesión y se
    // borran la base de datos y la contraseña. Lo siguiente es la pantalla de una cuenta nueva.
    fun borraTrasDesvincular() {
        sesion?.cierra()
        for (s in listOf("", "-wal", "-shm", "-journal")) File(Rutas.datos, "enigmessage.db$s").delete()
        Boveda(Rutas.datos).olvida()
        SwingUtilities.invokeLater {
            sal()
            aviso = Tr("devices.unlinked")
        }
    }

    fun sal() {
        sesion?.cierra()
        sesion = null
        conectado = false
        chats.clear()
        anadir = false; opciones = false; infoDe = null
    }
}
