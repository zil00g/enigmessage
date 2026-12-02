/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage

import android.content.Context

// Lo que hace falta antes de entrar: aspecto, idioma y bloqueo. Aquí no hay nada secreto, lo
// demás va en la base de datos cifrada. Las claves son las de siempre.
class Preferencias(c: Context) {
    private val sp = c.getSharedPreferences("prefs", Context.MODE_PRIVATE)

    var aspecto: String
        get() = sp.getString("skin", "classic") ?: "classic"
        set(v) = sp.edit().putString("skin", v).apply()

    var modo: String
        get() = sp.getString("theme", "system") ?: "system"
        set(v) = sp.edit().putString("theme", v).apply()

    // null es el idioma del teléfono
    var idioma: String?
        get() = sp.getString("lang", null)
        set(v) = sp.edit().apply { if (v == null) remove("lang") else putString("lang", v) }.apply()

    // Viene puesto: al volver a la app se pide la huella o el PIN
    var bloqueo: Boolean
        get() = sp.getBoolean("app_lock", true)
        set(v) = sp.edit().putBoolean("app_lock", v).apply()

    // Ya se ofreció entrar con la huella después de la contraseña, no se vuelve a preguntar
    var huellaOfrecida: Boolean
        get() = sp.getBoolean("fingerprint_offered", false)
        set(v) = sp.edit().putBoolean("fingerprint_offered", v).apply()
}
