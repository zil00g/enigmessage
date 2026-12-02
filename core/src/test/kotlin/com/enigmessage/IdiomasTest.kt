/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage

import com.enigmessage.i18n.Idioma
import com.enigmessage.i18n.Tr
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale
import java.util.Properties

class IdiomasTest {
    private val es = Tr.claves(Idioma.ES)

    @After
    fun vuelve() = Tr.usa(Idioma.ES)

    @Test
    fun todosTienenTodas() {
        assertTrue(es.size > 200)
        for (i in Idioma.entries) {
            val k = Tr.claves(i)
            assertEquals("faltan en ${i.tag}", emptySet<String>(), es - k)
            assertEquals("sobran en ${i.tag}", emptySet<String>(), k - es)
        }
    }

    @Test
    fun loQueUsaElCodigoExiste() {
        // Se ejecuta desde core/, así que se miran también Android y el escritorio
        val usada = Regex("""Tr\("([a-z0-9_.]+)"""")
        val faltan = sequenceOf("../core/src/main", "../app/src/main", "../desktop/src/main")
            .map(::File).filter { it.isDirectory }
            .flatMap { it.walkTopDown() }.filter { it.extension == "kt" }
            .flatMap { f -> usada.findAll(f.readText()).map { it.groupValues[1] } }
            .filter { it !in es }
            .toSet()
        assertEquals(emptySet<String>(), faltan)
        listOf("online", "away", "busy", "hidden", "offline").forEach { assertTrue("presence.$it" in es) }
    }

    @Test
    fun cadaFraseSeFormatea() {
        val numero = Regex("%(\\d+)\\\$d")
        for (i in Idioma.entries) {
            Tr.usa(i)
            val c = catalogo(i)
            for (k in es) {
                // Los huecos %n$d llevan número y el resto texto: uno mal escrito haría saltar String.format
                val nums = numero.findAll(c.getProperty(k)).map { it.groupValues[1].toInt() }.toSet()
                val args = Array<Any?>(4) { n -> if (n + 1 in nums) 7 else "x" }
                assertTrue(Tr(k, *args).isNotBlank())
            }
        }
    }

    private fun catalogo(i: Idioma) = Properties().apply {
        Tr::class.java.getResourceAsStream("/i18n/${i.tag}.properties")!!.reader(Charsets.UTF_8).use { load(it) }
    }

    @Test
    fun idiomaDelSistema() {
        assertEquals(Idioma.ZH_HANT, Idioma.delSistema(Locale.forLanguageTag("zh-TW")))
        assertEquals(Idioma.ZH_HANS, Idioma.delSistema(Locale.forLanguageTag("zh-CN")))
        assertEquals(Idioma.HE, Idioma.delSistema(Locale.forLanguageTag("iw")))
        assertEquals(Idioma.EN, Idioma.delSistema(Locale.forLanguageTag("ko")))
        assertTrue(Idioma.AR.alReves && Idioma.HE.alReves && !Idioma.ES.alReves)
    }
}
