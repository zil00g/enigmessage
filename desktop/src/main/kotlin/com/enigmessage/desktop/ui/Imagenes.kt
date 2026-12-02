/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.desktop.ui

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.enigmessage.data.Avatares
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam

// Una imagen recibida, lista para pintar, o null si no es una imagen con sentido
fun leeAvatar(b: ByteArray?): ImageBitmap? {
    if (b == null || !Avatares.pareceImagen(b)) return null
    return runCatching {
        val i = org.jetbrains.skia.Image.makeFromEncoded(b)
        // Una imagen pequeña que dice medir 30000x30000 no se pinta
        if (i.width !in 1..1024 || i.height !in 1..1024) null else i.toComposeImageBitmap()
    }.getOrNull()
}

// La imagen elegida, como JPEG cuadrado de 128x128. Al volver a codificarla se pierden los
// metadatos (GPS, cámara, fecha…), que nunca tienen que salir del equipo.
fun preparaAvatar(f: File): ByteArray? = runCatching {
    if (f.length() > 50L * 1024 * 1024) return null
    val orig = ImageIO.read(f) ?: return null
    val lado = minOf(orig.width, orig.height)
    val cuadrada = orig.getSubimage((orig.width - lado) / 2, (orig.height - lado) / 2, lado, lado)
    val L = Avatares.LADO
    val chica = BufferedImage(L, L, BufferedImage.TYPE_INT_RGB)
    chica.createGraphics().apply {
        // JPEG no tiene transparencia: lo transparente saldría negro, mejor blanco
        color = java.awt.Color.WHITE
        fillRect(0, 0, L, L)
        setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
        setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
        drawImage(cuadrada, 0, 0, L, L, null)
        dispose()
    }
    var calidad = 0.88f
    var r: ByteArray
    do {
        val w = ImageIO.getImageWritersByFormatName("jpeg").next()
        val ps = w.defaultWriteParam.apply { compressionMode = ImageWriteParam.MODE_EXPLICIT; compressionQuality = calidad }
        r = ByteArrayOutputStream().also { b ->
            ImageIO.createImageOutputStream(b).use { s ->
                w.output = s
                w.write(null, IIOImage(chica, null, null), ps)
            }
        }.toByteArray()
        w.dispose()
        calidad -= 0.1f
    } while (r.size > Avatares.MAX && calidad > 0.3f)
    r.takeIf { Avatares.pareceImagen(it) }
}.getOrNull()
