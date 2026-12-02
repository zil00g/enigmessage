/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.i18n

import com.enigmessage.data.Entrega
import com.enigmessage.data.Fichero
import com.enigmessage.data.Paso
import com.enigmessage.data.Veredicto

// Título del aviso antes de abrir o guardar un fichero recibido
fun tituloAviso(f: Fichero, ejecutable: Boolean): String = when {
    f.veredicto == Veredicto.MALICIOSO -> "⚠ " + Tr("file.warn.title_dangerous")
    ejecutable -> "⚠ " + Tr("file.warn.title_executable")
    else -> Tr("file.warn.title_unverified")
}

fun textoAviso(f: Fichero, ejecutable: Boolean): String = when {
    f.veredicto == Veredicto.MALICIOSO -> Tr("file.warn.malicious") + "\n\n" + f.informe
    ejecutable -> Tr("file.warn.executable", f.nombre) + "\n\n" + f.informe
    f.veredicto == Veredicto.SOSPECHOSO -> Tr("file.warn.suspicious") + "\n\n" + f.informe
    f.veredicto == Veredicto.MIRANDO -> Tr("file.warn.pending")
    else -> Tr("file.warn.unknown")
}

// Cómo va un fichero que hemos mandado nosotros
fun comoVaEnvio(f: Fichero, e: Entrega): String = when (f.paso) {
    Paso.OFRECIDO -> if (e == Entrega.PENDIENTE) Tr("file.out.will_offer") else Tr("file.out.waiting")
    Paso.ACEPTADO, Paso.BAJANDO -> Tr("file.out.sending")
    Paso.HECHO -> Tr("file.out.done")
    Paso.RECHAZADO -> Tr("file.out.rejected")
    Paso.FALLIDO -> Tr("file.out.failed")
}
