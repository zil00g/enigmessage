/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.enigmessage.data.Avatares
import java.io.ByteArrayOutputStream

// Una imagen recibida, lista para pintar, o null si no es una imagen con sentido
fun leeAvatar(b: ByteArray?): ImageBitmap? {
    if (b == null || !Avatares.pareceImagen(b)) return null
    // Primero solo el tamaño: una imagen de 40 KB que dice medir 30000x30000 no se abre
    val m = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(b, 0, b.size, m)
    if (m.outWidth !in 1..1024 || m.outHeight !in 1..1024) return null
    return runCatching { BitmapFactory.decodeByteArray(b, 0, b.size)?.asImageBitmap() }.getOrNull()
}

// La foto elegida, como JPEG cuadrado de 128x128. Al volver a codificarla se pierden los
// metadatos (GPS, modelo del teléfono, fecha…), que nunca tienen que salir del teléfono.
fun preparaAvatar(c: Context, uri: Uri): ByteArray? = runCatching {
    val L = Avatares.LADO
    val orig: Bitmap = if (Build.VERSION.SDK_INT >= 28) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.contentResolver, uri)) { d, info, _ ->
            // Se abre ya reducida: una foto de 50 megapíxeles no tiene por qué entrar entera en memoria
            val lado = minOf(info.size.width, info.size.height)
            val escala = maxOf(1, lado / (L * 2))
            d.setTargetSize(info.size.width / escala, info.size.height / escala)
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    } else {
        c.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 4 })!! }
    }
    val lado = minOf(orig.width, orig.height)
    val cuadrada = Bitmap.createBitmap(orig, (orig.width - lado) / 2, (orig.height - lado) / 2, lado, lado)
    val chica = Bitmap.createScaledBitmap(cuadrada, L, L, true)
    // JPEG no tiene transparencia: lo transparente saldría negro, así que va sobre blanco
    val fondo = Bitmap.createBitmap(L, L, Bitmap.Config.ARGB_8888).also {
        Canvas(it).apply { drawColor(Color.WHITE); drawBitmap(chica, 0f, 0f, null) }
    }
    var calidad = 88
    var r: ByteArray
    do {
        r = ByteArrayOutputStream().also { fondo.compress(Bitmap.CompressFormat.JPEG, calidad, it) }.toByteArray()
        calidad -= 10
    } while (r.size > Avatares.MAX && calidad > 30)
    r.takeIf { Avatares.pareceImagen(it) }
}.getOrNull()
