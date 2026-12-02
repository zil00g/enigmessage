/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.desktop

import com.enigmessage.desktop.ui.Aspecto
import com.enigmessage.desktop.ui.Modo
import com.enigmessage.i18n.Idioma
import java.io.File
import java.util.Properties

// Lo que hace falta antes de entrar, como el aspecto. Aquí no va nada delicado: lo demás está
// dentro de la base de datos cifrada. Las claves y los valores son los de siempre.
object Preferencias {
    private val fichero get() = File(Rutas.datos, "prefs.properties")
    private val p = Properties().apply { runCatching { fichero.inputStream().use { load(it) } } }

    var aspecto: Aspecto
        get() = if (p.getProperty("skin") == "standard") Aspecto.ESTANDAR else Aspecto.CLASICO
        set(v) = pon("skin", if (v == Aspecto.ESTANDAR) "standard" else "classic")

    var modo: Modo
        get() = when (p.getProperty("theme")) { "light" -> Modo.CLARO; "dark" -> Modo.OSCURO; else -> Modo.SISTEMA }
        set(v) = pon("theme", when (v) { Modo.CLARO -> "light"; Modo.OSCURO -> "dark"; Modo.SISTEMA -> "system" })

    // null es el del sistema
    var idioma: Idioma?
        get() = Idioma.de(p.getProperty("lang"))
        set(v) = if (v == null) quita("lang") else pon("lang", v.tag)

    private fun quita(k: String) {
        p.remove(k)
        fichero.outputStream().use { p.store(it, null) }
    }

    private fun pon(k: String, v: String) {
        p.setProperty(k, v)
        fichero.outputStream().use { p.store(it, null) }
    }
}
