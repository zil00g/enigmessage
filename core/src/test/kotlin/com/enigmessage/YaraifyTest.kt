/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage

import com.enigmessage.scan.Amenazas
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// Respuestas de verdad de YARAify, la de EICAR, el fichero de prueba de los antivirus
class YaraifyTest {
    private val a = Amenazas(TorFalso(mutableMapOf(), "nadie"))

    @Test
    fun sacaReglasYClamav() {
        val r = a.leeYaraify(javaClass.getResource("/yaraify-eicar.json")!!.readText())
        assertTrue(r.malo)
        assertTrue(r.texto!!.contains("EICAR", ignoreCase = true))
    }

    @Test
    fun hashDesconocidoNoEsAmenaza() {
        val r = a.leeYaraify("""{"query_status": "no_results"}""")
        assertFalse(r.malo || r.raro)
        assertTrue(r.contesto)
    }
}
