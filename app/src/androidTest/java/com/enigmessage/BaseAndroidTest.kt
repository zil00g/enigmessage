/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.enigmessage.crypto.Identidad
import com.enigmessage.crypto.Sodio
import com.enigmessage.data.Base
import com.enigmessage.data.ClaveMala
import com.enigmessage.data.Entrega
import com.enigmessage.data.Mensaje
import com.enigmessage.data.SqlAndroid
import com.enigmessage.data.Tipo
import net.zetetic.database.sqlcipher.SQLiteDatabase
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class BaseAndroidTest {
    private val c = InstrumentationRegistry.getInstrumentation().targetContext
    private val nombre = "test-${UUID.randomUUID()}.db"
    private val clave = Sodio.azar(32)

    @After
    fun recoge() {
        c.deleteDatabase(nombre)
    }

    @Test
    fun lecturasALaVezYVolverAAbrir() {
        val b = Base(SqlAndroid(c, clave, nombre))
        val bob = Identidad.nueva()
        val id = b.anade("a".repeat(56), bob.publica, "Bob", verificado = true, pendiente = false)
        repeat(50) { b.mete(Mensaje(UUID.randomUUID().toString(), id, true, Tipo.TEXTO, "m$it", it.toLong(), Entrega.ENVIADO)) }

        // Varias lecturas a la vez obligan a SQLCipher a abrir más conexiones del pool
        val hilos = Executors.newFixedThreadPool(6)
        val tareas = List(30) { hilos.submit<Int> { b.mensajes(id).size } }
        tareas.forEach { assertEquals(50, it.get(20, TimeUnit.SECONDS)) }
        hilos.shutdown()

        assertEquals("Bob", Base(SqlAndroid(c, clave, nombre)).contactoPorClave(bob.publica)?.nombre)
    }

    @Test(expected = ClaveMala::class)
    fun claveMalaNoAbre() {
        Base(SqlAndroid(c, clave, nombre)).ponAjuste("x", "y")
        Base(SqlAndroid(c, Sodio.azar(32), nombre))
    }

    @Test
    fun conCerosNoSeLee() {
        Base(SqlAndroid(c, clave, nombre)).ponAjuste("x", "y")
        System.loadLibrary("sqlcipher")
        try {
            SQLiteDatabase.openDatabase(c.getDatabasePath(nombre).path, ByteArray(32), null,
                SQLiteDatabase.OPEN_READONLY, null, null).use { it.rawQuery("SELECT count(*) FROM settings", null).use { q -> q.moveToFirst() } }
            fail("la base de datos se abrió con una clave de ceros")
        } catch (e: Exception) {
            assertTrue(e.javaClass.simpleName, e.message.orEmpty().contains("not a database"))
        }
    }
}
