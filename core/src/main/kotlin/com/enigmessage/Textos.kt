/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage

// Los emoticonos de toda la vida, que se ven como emoji
val EMOTICONOS: Map<String, String> = linkedMapOf(
    ":)" to "🙂", ":D" to "😃", ";)" to "😉", ":(" to "🙁", ":P" to "😛", ":O" to "😮", ":'(" to "😢",
    ":@" to "😠", ":$" to "😳", "(H)" to "😎", ":S" to "😕", ":|" to "😐", "(A)" to "😇", "8-|" to "🤓",
    "(L)" to "❤️", "(U)" to "💔", "(Y)" to "👍", "(N)" to "👎", "(K)" to "💋", "(F)" to "🌹",
    "(*)" to "⭐", "(C)" to "☕", "(B)" to "🍺", "(^)" to "🎂", "(G)" to "🎁", "(S)" to "🌙",
    "(#)" to "☀️", "(8)" to "🎵", "(E)" to "✉️", "(MP)" to "📱", "(I)" to "💡", "(Z)" to "🙋\u200D♂️", "(X)" to "🙋\u200D♀️",
)

// Los largos primero, para que ":'(" no se quede en ":'" + "🙁"
private val POR_LARGO = EMOTICONOS.entries.sortedByDescending { it.key.length }

fun conEmoji(t: String): String {
    var r = t
    for ((cod, emoji) in POR_LARGO) r = r.replace(cod, emoji, ignoreCase = cod.startsWith("("))
    return r
}

private val EJECUTABLES = setOf(
    "apk", "apks", "xapk", "aab", "dex", "jar", "exe", "msi", "msix", "bat", "cmd", "com", "scr", "pif", "cpl", "ps1", "psm1",
    "vbs", "vbe", "js", "jse", "wsf", "wsh", "hta", "lnk", "url", "reg", "inf", "sh", "bash", "zsh", "py", "pyw", "pl", "rb",
    "elf", "so", "dll", "sys", "bin", "run", "appimage", "deb", "rpm", "dmg", "pkg", "iso", "img", "vhd", "vhdx",
    "docm", "dotm", "xlsm", "xltm", "xlam", "pptm", "potm", "ppam", "desktop",
    "chm", "msp", "mst", "appx", "appxbundle", "msixbundle", "scf", "ws", "wsc", "sct", "msc", "gadget", "jnlp", "cab",
    "settingcontent-ms", "library-ms", "application",
    "doc", "xls", "ppt", "xll", "iqy", "slk", "rtf", "one",
    "html", "htm", "mht", "mhtml", "svg",
    "command", "tool", "app",
)

// Programas, scripts, instaladores y documentos con macros: abrirlos puede ejecutar código
// Se mira el nombre ya sin puntos ni espacios al final, que Windows quita al guardar
fun ejecutable(nombre: String) = nombre.trimEnd('.', ' ').substringAfterLast('.', "").lowercase() in EJECUTABLES
