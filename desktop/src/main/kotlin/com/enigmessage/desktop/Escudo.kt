/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.desktop

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import java.awt.Window

// Que la ventana no salga en capturas, grabaciones ni al compartir pantalla. Solo lo hay en
// Windows 10 2004 o posterior. En Linux no existe nada parecido, así que ahí no hace nada.
object Escudo {
    private interface User32 : Library {
        fun SetWindowDisplayAffinity(hwnd: Pointer, affinity: Int): Boolean
    }

    private const val FUERA_DE_CAPTURAS = 0x11
    private val user32: User32? by lazy {
        if (Rutas.windows) runCatching { Native.load("user32", User32::class.java) }.getOrNull() else null
    }

    val hay: Boolean get() = user32 != null

    fun protege(v: Window) {
        val u = user32 ?: return
        runCatching { u.SetWindowDisplayAffinity(Native.getComponentPointer(v), FUERA_DE_CAPTURAS) }
    }
}
