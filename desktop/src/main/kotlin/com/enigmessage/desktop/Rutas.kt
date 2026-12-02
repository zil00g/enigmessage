/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.desktop

import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions

// Dónde guarda las cosas el escritorio. Esa carpeta solo la puede leer el usuario.
object Rutas {
    val windows = System.getProperty("os.name").orEmpty().startsWith("Windows")

    val datos: File by lazy {
        val casa = System.getProperty("user.home")
        // Para las pruebas, o para tener dos perfiles en el mismo equipo
        val otra = System.getProperty("enigmessage.dataDir")?.takeIf { it.isNotBlank() }
        val d = if (otra != null) File(otra) else if (windows) {
            File(System.getenv("APPDATA") ?: "$casa\\AppData\\Roaming", "Enigmessage")
        } else {
            File(System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() } ?: "$casa/.local/share", "enigmessage")
        }
        privada(d)
    }

    val tor: File by lazy { privada(File(datos, "tor")) }

    // La crea si hace falta y deja que solo entre el usuario. En Windows %APPDATA% ya es así.
    fun privada(d: File): File {
        d.mkdirs()
        if (!windows) runCatching { Files.setPosixFilePermissions(d.toPath(), PosixFilePermissions.fromString("rwx------")) }
        return d
    }

    // Lo que va con la app instalada, como el Tor de Windows
    val recursos: File? by lazy {
        System.getProperty("compose.application.resources.dir")?.let(::File)?.takeIf { it.isDirectory }
    }
}
