/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.i18n

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.InputStreamReader
import java.util.Locale
import java.util.Properties
import java.util.concurrent.ConcurrentHashMap

enum class Idioma(val tag: String, val nombre: String, val alReves: Boolean = false) {
    ES("es", "Español"),
    EN("en", "English"),
    PT("pt", "Português"),
    FR("fr", "Français"),
    IT("it", "Italiano"),
    DE("de", "Deutsch"),
    RU("ru", "Русский"),
    ZH_HANS("zh-Hans", "简体中文"),
    ZH_HANT("zh-Hant", "繁體中文"),
    JA("ja", "日本語"),
    HI("hi", "हिन्दी"),
    TH("th", "ไทย"),
    AR("ar", "العربية", alReves = true),
    HE("he", "עברית", alReves = true);

    val locale: Locale get() = Locale.forLanguageTag(tag)

    companion object {
        fun de(tag: String?): Idioma? = entries.firstOrNull { it.tag.equals(tag, ignoreCase = true) }

        // El del sistema si lo tenemos; si no, inglés
        fun delSistema(l: Locale): Idioma = when (l.language) {
            "es" -> ES; "en" -> EN; "pt" -> PT; "fr" -> FR; "it" -> IT; "de" -> DE; "ru" -> RU
            "ja" -> JA; "hi" -> HI; "th" -> TH; "ar" -> AR
            "he", "iw" -> HE
            "zh" -> if (l.script == "Hant" || l.country in setOf("TW", "HK", "MO")) ZH_HANT else ZH_HANS
            else -> EN
        }
    }
}

// Los textos están en i18n/<idioma>.properties dentro del núcleo, así Android, Debian y Windows
// dicen lo mismo. Si a un idioma le falta una frase va la inglesa, y si tampoco está, la española.
object Tr {
    private val idioma0 = MutableStateFlow(Idioma.delSistema(Locale.getDefault()))
    val idioma: StateFlow<Idioma> = idioma0
    val actual: Idioma get() = idioma0.value

    private val catalogos = ConcurrentHashMap<Idioma, Properties>()

    fun usa(i: Idioma) {
        idioma0.value = i
    }

    private fun catalogo(i: Idioma): Properties = catalogos.getOrPut(i) {
        Properties().apply {
            Tr::class.java.getResourceAsStream("/i18n/${i.tag}.properties")?.use { load(InputStreamReader(it, Charsets.UTF_8)) }
        }
    }

    operator fun invoke(clave: String, vararg args: Any?): String {
        val t = catalogo(actual).getProperty(clave) ?: catalogo(Idioma.EN).getProperty(clave) ?: catalogo(Idioma.ES).getProperty(clave) ?: clave
        return if (args.isEmpty()) t else String.format(actual.locale, t, *args)
    }

    // Para comprobar que ningún idioma se deja frases
    fun claves(i: Idioma): Set<String> = catalogo(i).stringPropertyNames()
}

// Las fases de arranque de Tor llegan en inglés; estas son las que más se ven
fun faseTor(t: String): String = when {
    t.startsWith("Connecting to a relay") || t.startsWith("Connected to a relay") -> Tr("tor.phase.relay")
    t.startsWith("Handshak") -> Tr("tor.phase.handshake")
    t.contains("directory", true) || t.contains("consensus", true) -> Tr("tor.phase.directory")
    t.contains("authority key", true) -> Tr("tor.phase.keys")
    t.contains("descriptor", true) -> Tr("tor.phase.descriptors")
    t.contains("circuit", true) -> Tr("tor.phase.circuit")
    t == "Done" -> Tr("tor.phase.done")
    else -> t
}

// Lo que se dice tras pulsar "Renovar conexión Tor"
fun textoRenovar(espera: Int): String = when {
    espera == 0 -> Tr("tor.renewed")
    espera > 0 -> Tr("tor.renew_wait", espera)
    else -> Tr("tor.not_ready")
}
