/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.i18n

// Copyright, la GPL y los avisos de terceros, tal como van dentro de la app
object Legal {
    const val COPYRIGHT = "Copyright (C) 2026 zil00g <zil00g@protonmail.com>"

    val licencias: String by lazy { lee("LICENSE.txt") + "\n\n" + lee("THIRD-PARTY-NOTICES.txt") }

    private fun lee(n: String): String =
        Legal::class.java.getResourceAsStream("/legal/$n")?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
}
