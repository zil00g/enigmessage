/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.data

// Lo poco que necesita la base de datos. Android va con SQLCipher y el escritorio con
// SQLite3 Multiple Ciphers por JDBC; las consultas son las mismas.
// Los parámetros pueden ser String, Long, Int, ByteArray o null.
interface Sql {
    // INSERT, UPDATE o DELETE. Devuelve cuántas filas ha cambiado.
    fun haz(sql: String, vararg args: Any?): Int

    fun <T> busca(sql: String, vararg args: Any?, fila: (Fila) -> T): List<T>

    fun <T> todoJunto(bloque: () -> T): T

    fun cierra()
}

interface Fila {
    fun texto(i: Int): String?
    fun num(i: Int): Long
    fun bytes(i: Int): ByteArray?
    fun nulo(i: Int): Boolean
    fun ent(i: Int): Int = num(i).toInt()
}
