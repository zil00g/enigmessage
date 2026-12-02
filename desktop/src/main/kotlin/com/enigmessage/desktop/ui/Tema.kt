/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.desktop.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Toda la app va en Cascadia Mono (SIL OFL). Los emojis y banderas que le falten los pone
// RespaldoEmoji. Si no carga, se usa la monoespaciada del sistema.
private val Cascadia: FontFamily = runCatching { FontFamily(Font("fonts/CascadiaCode.ttf")) }.getOrDefault(FontFamily.Monospace)

// Colores de la ventana. El Clásico va con azules claros y degradados; el Estándar, plano.
class Paleta(
    val oscuro: Boolean,
    val plano: Boolean = false,
    val tituloArriba: Color,
    val tituloAbajo: Color,
    val banda: Color,
    val bandaOscura: Color,
    val ventana: Color,
    val fondo: Color,
    val borde: Color,
    val texto: Color,
    val grupo: Color,
    val enlace: Color,
    val gris: Color,
    val dice: Color,
    val ojo: Color,
    val peligro: Color,
    val botonArriba: Color,
    val botonMedio: Color,
    val botonAbajo: Color,
) {
    val barra get() = if (plano) SolidColor(tituloAbajo) else Brush.verticalGradient(listOf(tituloArriba, tituloAbajo))
    val pincelBanda get() = if (plano) SolidColor(banda) else Brush.verticalGradient(listOf(fondo, banda, bandaOscura))
    val pincelVentana get() = if (plano) SolidColor(ventana) else Brush.verticalGradient(listOf(banda, ventana, fondo))
    val boton get() = if (plano) SolidColor(botonMedio) else Brush.verticalGradient(listOf(botonArriba, botonMedio, botonAbajo))
    val esquina get() = if (plano) 12.dp else 3.dp
}

val CLASICO_CLARO = Paleta(
    oscuro = false,
    tituloArriba = Color(0xFF3D7BD6), tituloAbajo = Color(0xFF1F55B5),
    banda = Color(0xFFDCE9F9), bandaOscura = Color(0xFFB7CFEE),
    ventana = Color(0xFFF4F8FD), fondo = Color.White,
    borde = Color(0xFF7DA2CE), texto = Color(0xFF111111),
    grupo = Color(0xFF1E3C78), enlace = Color(0xFF0B4DA2),
    gris = Color(0xFF6D7684), dice = Color(0xFF5A6575),
    ojo = Color(0xFFFFF4C2), peligro = Color(0xFFFBE0DC),
    botonArriba = Color.White, botonMedio = Color(0xFFE6EEF8), botonAbajo = Color(0xFFC9DAF0),
)

val CLASICO_OSCURO = Paleta(
    oscuro = true,
    tituloArriba = Color(0xFF34343A), tituloAbajo = Color(0xFF202024),
    banda = Color(0xFF1F1F23), bandaOscura = Color(0xFF17171A),
    ventana = Color(0xFF131316), fondo = Color(0xFF0F0F11),
    borde = Color(0xFF3C3C42), texto = Color(0xFFE6E6E8),
    grupo = Color(0xFFC8C8CE), enlace = Color(0xFFB6BCC4),
    gris = Color(0xFF8A8A90), dice = Color(0xFF9A9AA0),
    ojo = Color(0xFF3C3620), peligro = Color(0xFF3F2622),
    botonArriba = Color(0xFF2E2E33), botonMedio = Color(0xFF242428), botonAbajo = Color(0xFF1B1B1F),
)

val ESTANDAR_CLARO = Paleta(
    oscuro = false, plano = true,
    tituloArriba = Color(0xFF2563C9), tituloAbajo = Color(0xFF2563C9),
    banda = Color(0xFFEEF2F8), bandaOscura = Color(0xFFEEF2F8),
    ventana = Color(0xFFF7F9FC), fondo = Color.White,
    borde = Color(0xFFD5DCE6), texto = Color(0xFF15191F),
    grupo = Color(0xFF3A4556), enlace = Color(0xFF2563C9),
    gris = Color(0xFF6B7280), dice = Color(0xFF6B7280),
    ojo = Color(0xFFFFF6D6), peligro = Color(0xFFFDE4E1),
    botonArriba = Color(0xFFE3EBF8), botonMedio = Color(0xFFE3EBF8), botonAbajo = Color(0xFFE3EBF8),
)

val ESTANDAR_OSCURO = Paleta(
    oscuro = true, plano = true,
    tituloArriba = Color(0xFF202023), tituloAbajo = Color(0xFF202023),
    banda = Color(0xFF1C1C1F), bandaOscura = Color(0xFF1C1C1F),
    ventana = Color(0xFF121214), fondo = Color(0xFF17171A),
    borde = Color(0xFF303035), texto = Color(0xFFE6E6E8),
    grupo = Color(0xFFBEBEC4), enlace = Color(0xFFB6BCC4),
    gris = Color(0xFF8C8C92), dice = Color(0xFF8C8C92),
    ojo = Color(0xFF3A3420), peligro = Color(0xFF402422),
    botonArriba = Color(0xFF26262A), botonMedio = Color(0xFF26262A), botonAbajo = Color(0xFF26262A),
)

// Los colores de estado son iguales de día y de noche
object ColorEstado {
    val conectado = Color(0xFF3FA535)
    val ausente = Color(0xFFE59A1A)
    val ocupado = Color(0xFFD23A2A)
    val fuera = Color(0xFF9AA3AE)
}

val LocalPaleta = staticCompositionLocalOf { CLASICO_CLARO }

val paleta: Paleta
    @Composable @ReadOnlyComposable get() = LocalPaleta.current

enum class Modo { SISTEMA, CLARO, OSCURO }

enum class Aspecto { CLASICO, ESTANDAR }

@Composable
fun Tema(modo: Modo = Modo.SISTEMA, aspecto: Aspecto = Aspecto.CLASICO, contenido: @Composable () -> Unit) {
    val oscuro = when (modo) {
        Modo.SISTEMA -> isSystemInDarkTheme()
        Modo.CLARO -> false
        Modo.OSCURO -> true
    }
    val p = when (aspecto) {
        Aspecto.CLASICO -> if (oscuro) CLASICO_OSCURO else CLASICO_CLARO
        Aspecto.ESTANDAR -> if (oscuro) ESTANDAR_OSCURO else ESTANDAR_CLARO
    }
    val f = Cascadia
    val colores = if (oscuro) darkColorScheme(
        primary = p.enlace, onPrimary = Color.Black, secondary = p.enlace,
        background = p.ventana, surface = p.fondo, surfaceVariant = p.banda, outline = p.borde,
        onBackground = p.texto, onSurface = p.texto,
    ) else lightColorScheme(
        primary = p.tituloAbajo, onPrimary = Color.White, secondary = p.enlace,
        background = p.ventana, surface = p.fondo, surfaceVariant = p.banda, outline = p.borde,
        onBackground = p.texto, onSurface = p.texto,
    )
    CompositionLocalProvider(LocalPaleta provides p) {
        MaterialTheme(
            colorScheme = colores,
            typography = Typography(
                bodyLarge = TextStyle(fontFamily = f, fontSize = 15.sp),
                bodyMedium = TextStyle(fontFamily = f, fontSize = 14.sp),
                bodySmall = TextStyle(fontFamily = f, fontSize = 12.sp),
                titleMedium = TextStyle(fontFamily = f, fontSize = 16.sp),
                labelLarge = TextStyle(fontFamily = f, fontSize = 14.sp),
            ),
            shapes = Shapes(small = RoundedCornerShape(p.esquina), medium = RoundedCornerShape(p.esquina), large = RoundedCornerShape(p.esquina * 2)),
            content = contenido,
        )
    }
}
