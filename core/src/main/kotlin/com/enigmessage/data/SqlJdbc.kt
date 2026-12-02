/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.data

import com.enigmessage.i18n.Tr
import org.sqlite.mc.SQLiteMCSqlCipherConfig
import java.io.File
import java.sql.Connection
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.sql.SQLException
import java.sql.Types

// SQLite cifrado para el escritorio, en formato SQLCipher 4. La clave ya viene de Argon2id,
// así que se pasa en crudo y no se vuelve a pasar por el PBKDF2 de dentro, que es más flojo.
// Con una conexión y un cerrojo le sobra al escritorio.
class SqlJdbc(f: File, clave: ByteArray) : Sql {
    private val con: Connection
    private val cerrojo = Any()

    init {
        require(clave.size == 32) { "la clave debe tener 32 bytes" }
        val c = SQLiteMCSqlCipherConfig.getV4Defaults().withRawUnsaltedKey(clave).build()
        c.enforceForeignKeys(true)
        // Con la clave mala falla al conectar o en la primera lectura, según la versión de SQLite
        con = try {
            c.createConnection("jdbc:sqlite:${f.absolutePath}")
        } catch (e: SQLException) {
            throw ClaveMala()
        }
        try {
            con.createStatement().use { it.executeQuery("SELECT count(*) FROM sqlite_master").close() }
        } catch (e: SQLException) {
            con.close()
            throw ClaveMala()
        }
    }

    private fun PreparedStatement.mete(args: Array<out Any?>) {
        args.forEachIndexed { i, a ->
            when (a) {
                null -> setNull(i + 1, Types.NULL)
                is String -> setString(i + 1, a)
                is Long -> setLong(i + 1, a)
                is Int -> setLong(i + 1, a.toLong())
                is ByteArray -> setBytes(i + 1, a)
                else -> throw IllegalArgumentException("tipo no soportado: ${a.javaClass}")
            }
        }
    }

    override fun haz(sql: String, vararg args: Any?): Int = synchronized(cerrojo) {
        con.prepareStatement(sql).use { st ->
            st.mete(args)
            st.executeUpdate()
        }
    }

    override fun <T> busca(sql: String, vararg args: Any?, fila: (Fila) -> T): List<T> = synchronized(cerrojo) {
        con.prepareStatement(sql).use { st ->
            st.mete(args)
            st.executeQuery().use { rs ->
                val f = FilaJdbc(rs)
                buildList { while (rs.next()) add(fila(f)) }
            }
        }
    }

    override fun <T> todoJunto(bloque: () -> T): T = synchronized(cerrojo) {
        con.autoCommit = false
        try {
            bloque().also { con.commit() }
        } catch (e: Throwable) {
            con.rollback()
            throw e
        } finally {
            con.autoCommit = true
        }
    }

    override fun cierra() = synchronized(cerrojo) { con.close() }

    private class FilaJdbc(private val rs: ResultSet) : Fila {
        override fun texto(i: Int): String? = rs.getString(i + 1)
        override fun num(i: Int): Long = rs.getLong(i + 1)
        override fun bytes(i: Int): ByteArray? = rs.getBytes(i + 1)
        override fun nulo(i: Int): Boolean = rs.getObject(i + 1) == null
    }
}

class ClaveMala : Exception(Tr("signin.wrong_password"))
