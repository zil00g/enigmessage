/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.data

import android.content.Context
import android.database.Cursor
import net.zetetic.database.sqlcipher.SQLiteDatabase
import net.zetetic.database.sqlcipher.SQLiteOpenHelper
import net.zetetic.database.sqlcipher.SQLiteStatement

// SQLCipher en Android. La clave la saca App y las tablas las hace Base.
class SqlAndroid(c: Context, clave: ByteArray, nombre: String = "enigmessage.db") : Sql {
    private val ayuda: SQLiteOpenHelper

    init {
        System.loadLibrary("sqlcipher")
        // La clave no se borra: SQLCipher se queda con ella y la usa cada vez que abre otra conexión
        // del pool (modo WAL). Tiene que vivir en memoria mientras la base esté abierta.
        ayuda = object : SQLiteOpenHelper(c, nombre, clave, null, 1, 1, null, null, true) {
            override fun onCreate(db: SQLiteDatabase) {}
            override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}
            override fun onConfigure(db: SQLiteDatabase) {
                db.setForeignKeyConstraintsEnabled(true)
            }
        }
        try {
            ayuda.writableDatabase.rawQuery("SELECT count(*) FROM sqlite_master", null).use { it.moveToFirst() }
        } catch (e: Exception) {
            ayuda.close()
            // Con otra clave SQLCipher no reconoce el fichero
            throw ClaveMala()
        }
    }

    private val db get() = ayuda.writableDatabase

    private fun SQLiteStatement.mete(args: Array<out Any?>) {
        args.forEachIndexed { i, a ->
            when (a) {
                null -> bindNull(i + 1)
                is String -> bindString(i + 1, a)
                is Long -> bindLong(i + 1, a)
                is Int -> bindLong(i + 1, a.toLong())
                is ByteArray -> bindBlob(i + 1, a)
                else -> throw IllegalArgumentException("tipo no soportado: ${a.javaClass}")
            }
        }
    }

    override fun haz(sql: String, vararg args: Any?): Int =
        db.compileStatement(sql).use { st ->
            st.mete(args)
            st.executeUpdateDelete()
        }

    override fun <T> busca(sql: String, vararg args: Any?, fila: (Fila) -> T): List<T> =
        db.rawQuery(sql, *args.map { if (it is Int) it.toLong() else it }.toTypedArray()).use { c ->
            val f = FilaCursor(c)
            buildList { while (c.moveToNext()) add(fila(f)) }
        }

    override fun <T> todoJunto(bloque: () -> T): T {
        db.beginTransaction()
        try {
            return bloque().also { db.setTransactionSuccessful() }
        } finally {
            db.endTransaction()
        }
    }

    override fun cierra() = ayuda.close()

    private class FilaCursor(private val c: Cursor) : Fila {
        override fun texto(i: Int): String? = c.getString(i)
        override fun num(i: Int): Long = c.getLong(i)
        override fun bytes(i: Int): ByteArray? = c.getBlob(i)
        override fun nulo(i: Int): Boolean = c.isNull(i)
    }
}
