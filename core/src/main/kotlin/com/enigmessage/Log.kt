/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage

// Por defecto no escribe nada. Solo las compilaciones de depuración le enchufan una salida,
// así en lo publicado no queda rastro en ningún log.
object Log {
    @Volatile var salida: ((etiqueta: String, texto: String, error: Throwable?) -> Unit)? = null

    fun d(etiqueta: String, texto: String, error: Throwable? = null) {
        salida?.invoke(etiqueta, texto, error)
    }
}
