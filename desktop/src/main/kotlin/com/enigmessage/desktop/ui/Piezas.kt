/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.desktop.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.enigmessage.data.Base
import com.enigmessage.data.Estado
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

fun colorDe(e: Estado) = when (e) {
    Estado.CONECTADO -> ColorEstado.conectado
    Estado.AUSENTE -> ColorEstado.ausente
    Estado.OCUPADO -> ColorEstado.ocupado
    Estado.INVISIBLE, Estado.DESCONECTADO -> ColorEstado.fuera
}

// El muñequito del contacto, del color de su estado. Dibujado a mano.
@Composable
fun Muneco(e: Estado, tam: Dp = 22.dp, modifier: Modifier = Modifier) {
    val c = colorDe(e)
    Canvas(modifier.size(tam)) {
        val w = size.width
        val h = size.height
        val sombra = Color.Black.copy(alpha = 0.25f)
        val cuerpo = Path().apply {
            moveTo(w * 0.18f, h * 0.95f)
            cubicTo(w * 0.18f, h * 0.55f, w * 0.82f, h * 0.55f, w * 0.82f, h * 0.95f)
            close()
        }
        drawPath(cuerpo, c)
        drawPath(cuerpo, sombra, style = Stroke(w * 0.04f))
        drawCircle(c, radius = w * 0.21f, center = Offset(w * 0.5f, h * 0.32f))
        drawCircle(sombra, radius = w * 0.21f, center = Offset(w * 0.5f, h * 0.32f), style = Stroke(w * 0.04f))
        when (e) {
            Estado.AUSENTE -> {
                drawCircle(Color.White, w * 0.18f, Offset(w * 0.8f, h * 0.8f))
                drawCircle(ColorEstado.ausente, w * 0.18f, Offset(w * 0.8f, h * 0.8f), style = Stroke(w * 0.05f))
                drawLine(ColorEstado.ausente, Offset(w * 0.8f, h * 0.8f), Offset(w * 0.8f, h * 0.68f), w * 0.05f)
                drawLine(ColorEstado.ausente, Offset(w * 0.8f, h * 0.8f), Offset(w * 0.9f, h * 0.8f), w * 0.05f)
            }
            Estado.OCUPADO -> {
                drawCircle(ColorEstado.ocupado, w * 0.18f, Offset(w * 0.8f, h * 0.8f))
                drawRect(Color.White, Offset(w * 0.69f, h * 0.77f), Size(w * 0.22f, h * 0.06f))
            }
            else -> {}
        }
    }
}

// El marco de la imagen, como el de las ventanas de conversación
@Composable
fun Foto(e: Estado, tam: Dp, modifier: Modifier = Modifier, imagen: ByteArray? = null) {
    val bmp = remember(imagen) { leeAvatar(imagen) }
    Box(
        modifier.size(tam).clip(RoundedCornerShape(6.dp))
            .background(paleta.banda)
            .border(2.dp, colorDe(e), RoundedCornerShape(6.dp)),
        contentAlignment = Alignment.Center,
    ) {
        if (bmp != null) Image(bmp, null, Modifier.fillMaxSize().padding(3.dp).clip(RoundedCornerShape(4.dp)), contentScale = ContentScale.Crop)
        else Muneco(e, tam * 0.72f)
    }
}

@Composable
fun BarraTitulo(titulo: String, sub: String? = null, atras: (() -> Unit)? = null, cosas: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().background(paleta.barra).heightIn(min = 44.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (atras != null) Text("◀", color = Color.White, fontSize = 18.sp, modifier = Modifier.clickable(onClick = atras).padding(8.dp))
        Column(Modifier.weight(1f).padding(start = 4.dp)) {
            Text(titulo, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub != null) Text(sub, color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        cosas()
    }
}

// Botón de la barra de herramientas: el icono arriba y el texto debajo
@Composable
fun Herramienta(icono: ImageVector, texto: String, activo: Boolean = true, alPulsar: () -> Unit) {
    Column(
        Modifier.clip(RoundedCornerShape(4.dp)).clickable(enabled = activo, onClick = alPulsar).padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icono, null, tint = if (activo) paleta.enlace else ColorEstado.fuera, modifier = Modifier.size(24.dp))
        Text(texto, fontSize = 11.sp, color = if (activo) paleta.grupo else ColorEstado.fuera, maxLines = 1)
    }
}

@Composable
fun Boton(texto: String, modifier: Modifier = Modifier, activo: Boolean = true, alPulsar: () -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(3.dp)).background(paleta.boton).border(1.dp, paleta.borde, RoundedCornerShape(3.dp))
            .clickable(enabled = activo, onClick = alPulsar).padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) { Text(texto, color = if (activo) paleta.texto else ColorEstado.fuera, fontSize = 14.sp, maxLines = 1, softWrap = false) }
}

@Composable
fun Banda(modifier: Modifier = Modifier, contenido: @Composable RowScope.() -> Unit) {
    Row(
        modifier.fillMaxWidth().background(paleta.pincelBanda).padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
        content = contenido,
    )
}

// Lee de la base de datos fuera del hilo de la pantalla y vuelve a leer cuando algo cambia
@Composable
fun <T> lee(base: Base, inicial: T, vararg claves: Any?, consulta: () -> T): State<T> =
    produceState(inicial, *claves) { base.cambios.collect { value = withContext(Dispatchers.IO) { consulta() } } }

fun tamano(b: Long): String = when {
    b < 1024 -> "$b B"
    b < 1024 * 1024 -> "%.1f KB".format(b / 1024.0)
    else -> "%.1f MB".format(b / 1024.0 / 1024.0)
}

// Bloques que se recolocan con el ancho: uno debajo de otro si la ventana es estrecha, y en dos o
// tres columnas si hay sitio. Cada uno va a la columna más corta, así no quedan huecos.
@Composable
fun Bloques(vararg bloques: @Composable ColumnScope.() -> Unit, minimo: Dp = 340.dp, hueco: Dp = 12.dp) {
    val forma = RoundedCornerShape(paleta.esquina)
    Layout(
        content = {
            bloques.forEach { b ->
                Column(
                    Modifier.clip(forma).background(paleta.banda.copy(alpha = 0.35f))
                        .border(1.dp, paleta.borde.copy(alpha = 0.5f), forma).padding(12.dp),
                    content = b,
                )
            }
        },
        modifier = Modifier.fillMaxWidth(),
    ) { medibles, limites ->
        val h = hueco.roundToPx()
        val cols = ((limites.maxWidth + h) / (minimo.roundToPx() + h)).coerceIn(1, minOf(3, medibles.size))
        val ancho = (limites.maxWidth - h * (cols - 1)) / cols
        val fondos = IntArray(cols)
        val puestos = medibles.map { m ->
            val p = m.measure(Constraints.fixedWidth(ancho))
            val c = fondos.indices.minBy { fondos[it] }
            val y = fondos[c]
            fondos[c] += p.height + h
            Triple(p, c * (ancho + h), y)
        }
        layout(limites.maxWidth, (fondos.max() - h).coerceAtLeast(0)) {
            puestos.forEach { (p, x, y) -> p.place(x, y) }
        }
    }
}
