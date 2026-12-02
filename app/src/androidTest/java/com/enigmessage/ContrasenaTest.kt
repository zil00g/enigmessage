/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.enigmessage.data.ClaveMala
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

// La contraseña de principio a fin: crear, cerrar, la mala y la buena
@RunWith(AndroidJUnit4::class)
class ContrasenaTest {
    private val app = App.yo

    @Before
    fun deCero() {
        app.cierra()
        File(app.filesDir, "vault.json").delete()
        app.deleteDatabase("enigmessage.db")
    }

    @Test
    fun creaCierraYAbre() {
        app.abre("una contraseña larga".toCharArray(), "Alex")
        assertEquals("Alex", app.base.perfil()!!.nombre)
        app.base.ponAjuste("prueba", "42")
        app.cierra()
        assertNull(app.sesion)

        try {
            app.abre("otra contraseña larga".toCharArray(), null)
            fail("abrió con la contraseña equivocada")
        } catch (_: ClaveMala) {
        }
        assertNull(app.sesion)

        app.abre("una contraseña larga".toCharArray(), null)
        assertNotNull(app.sesion)
        assertEquals("42", app.base.ajuste("prueba"))
        assertEquals("Alex", app.base.perfil()!!.nombre)
        app.cierra()
    }
}
