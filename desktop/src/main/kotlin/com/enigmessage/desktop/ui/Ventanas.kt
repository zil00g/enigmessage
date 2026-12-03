/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.desktop.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.loadImageBitmap
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberWindowState
import com.enigmessage.data.contenidoAvisos
import com.enigmessage.data.cifraFicheros
import com.enigmessage.data.Contenido
import com.enigmessage.crypto.numeroSeguridad
import com.enigmessage.data.Estado
import com.enigmessage.data.Invitacion
import com.enigmessage.desktop.EstadoApp
import com.enigmessage.desktop.Escudo
import com.enigmessage.desktop.Preferencias
import com.enigmessage.desktop.ProtegeCaptura
import com.enigmessage.desktop.Rutas
import com.enigmessage.desktop.Sesion
import com.enigmessage.desktop.renuevaTor
import com.enigmessage.i18n.Idioma
import com.enigmessage.i18n.Legal
import com.enigmessage.i18n.Tr
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.EncodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.MultiFormatReader
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.FileDialog
import java.awt.Frame
import java.awt.image.BufferedImage
import java.util.Locale
import javax.imageio.ImageIO

private fun dibujo(n: String) = BitmapPainter(Thread.currentThread().contextClassLoader.getResourceAsStream(n)!!.use { loadImageBitmap(it) })

private val icono: Painter by lazy { dibujo("icon.png") }
// En Linux el panel suele ser oscuro y va la silueta blanca. En Windows la bandeja es clara y va a color.
private val bandeja: Painter by lazy { dibujo(if (Rutas.windows) "tray.png" else "tray_mono.png") }
private val par: Painter by lazy { dibujo("signin_pair.png") }
private val morada: Painter by lazy { dibujo("head_purple.png") }
private val blanca: Painter by lazy { dibujo("head_white.png") }

fun iconoApp(): Painter = icono
fun iconoBandeja(): Painter = bandeja
fun parInicio(): Painter = par
fun cabezaMorada(): Painter = morada
fun cabezaBlanca(): Painter = blanca

@Composable
private fun Panel(contenido: @Composable ColumnScope.() -> Unit) {
    val rueda = rememberScrollState()
    Box(Modifier.fillMaxSize().background(paleta.pincelVentana)) {
        Column(Modifier.fillMaxSize().verticalScroll(rueda).padding(start = 16.dp, top = 16.dp, bottom = 16.dp, end = 22.dp)) { contenido() }
        // Sin la barra no se nota que hay más cosas debajo
        VerticalScrollbar(rememberScrollbarAdapter(rueda), Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(vertical = 2.dp))
    }
}

// Añadir contacto

@Composable
fun VentanaAnadir(app: EstadoApp, s: Sesion) {
    Window(onCloseRequest = { app.anadir = false }, title = Tr("add.title"), icon = iconoApp(),
        state = rememberWindowState(size = DpSize(720.dp, 560.dp), position = WindowPosition.PlatformDefault)) {
        ProtegeCaptura()
        Anadir(app, s, window)
    }
}

@Composable
fun Anadir(app: EstadoApp, s: Sesion, ventana: Frame?) {
    val base = s.base
    // Dentro del contenido: el portapapeles solo existe con la ventana ya hecha
    val portapapeles = LocalClipboardManager.current
    val yo = remember { base.perfil() } ?: return
    // La invitación caduca a los 5 minutos: se hace otra antes, para que el QR que se ve siempre valga
    var vuelta by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay((Invitacion.VIDA - 60) * 1000); vuelta++ } }
    val mia = remember(yo.onion, vuelta) { s.red.miInvitacion() }
    val qr = remember(mia) { mia?.let { imagenQr(it) } }
    var enlace by remember { mutableStateOf("") }
    var aviso by remember { mutableStateOf<String?>(null) }

    fun anade(t: String) {
        val i = Invitacion.lee(t)
        aviso = when {
            i == null -> Tr("add.invalid")
            i.caducada() -> Tr("add.expired")
            s.red.esMia(i) -> Tr("add.own_invite")
            else -> {
                // Por enlace o por imagen no queda verificado: hay que comparar el número de seguridad
                val id = s.red.anade(i, verificado = false)
                app.anadir = false
                app.abreChat(id)
                null
            }
        }
    }

    fun deImagen() {
        val d = FileDialog(ventana ?: return, Tr("add.qr_image_title"), FileDialog.LOAD)
        d.isVisible = true
        val f = d.files.firstOrNull() ?: return
        val t = runCatching { leeQr(ImageIO.read(f)) }.getOrNull()
        if (t == null) aviso = Tr("add.no_qr_found") else anade(t)
    }

    Panel { Bloques({
        Text(Tr("add.your_code"), fontWeight = FontWeight.Bold, color = paleta.grupo, fontSize = 15.sp)
        Text(Tr("add.your_code_hint_desktop"), color = paleta.gris, fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))
        if (qr != null) {
            Image(qr, Tr("add.qr"), filterQuality = FilterQuality.None,
                modifier = Modifier.size(220.dp).background(Color.White).padding(6.dp).align(Alignment.CenterHorizontally))
        } else Text(Tr("add.not_published"), color = paleta.texto)
        Spacer(Modifier.height(8.dp))
        Boton(Tr("add.copy_link"), Modifier.fillMaxWidth(), activo = mia != null) {
            portapapeles.setText(AnnotatedString(mia!!))
            aviso = Tr("add.link_copied")
        }
    }, {
        Text(Tr("add.add_someone"), fontWeight = FontWeight.Bold, color = paleta.grupo, fontSize = 15.sp)
        Spacer(Modifier.height(6.dp))
        Text(Tr("add.paste_link"), color = paleta.texto, fontSize = 12.sp)
        OutlinedTextField(enlace, { enlace = it.take(400); aviso = null }, Modifier.fillMaxWidth(), placeholder = { Text("enigmessage:v3/…") })
        Spacer(Modifier.height(6.dp))
        Boton(Tr("contacts.add"), Modifier.fillMaxWidth(), activo = enlace.isNotBlank()) { anade(enlace) }
        Spacer(Modifier.height(6.dp))
        Boton(Tr("add.qr_from_image"), Modifier.fillMaxWidth(), alPulsar = ::deImagen)
        aviso?.let { Text(it, color = paleta.texto, fontSize = 12.sp, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).background(paleta.banda).padding(8.dp)) }
        Spacer(Modifier.height(10.dp))
        Text(Tr("add.unverified_note"), color = paleta.gris, fontSize = 11.sp)
    }) }
}

internal fun imagenQr(t: String) = run {
    val m = QRCodeWriter().encode(t, BarcodeFormat.QR_CODE, 440, 440,
        mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.MARGIN to 1))
    val i = BufferedImage(m.width, m.height, BufferedImage.TYPE_INT_RGB)
    for (x in 0 until m.width) for (y in 0 until m.height) i.setRGB(x, y, if (m[x, y]) 0x000000 else 0xFFFFFF)
    i.toComposeImageBitmap()
}

private fun leeQr(i: BufferedImage): String? {
    val luz = object : LuminanceSource(i.width, i.height) {
        private val l = ByteArray(width * height).also { r ->
            for (y in 0 until height) for (x in 0 until width) {
                val c = i.getRGB(x, y)
                r[y * width + x] = (((c shr 16 and 0xff) * 299 + (c shr 8 and 0xff) * 587 + (c and 0xff) * 114) / 1000).toByte()
            }
        }
        override fun getRow(y: Int, row: ByteArray?): ByteArray =
            (row?.takeIf { it.size >= width } ?: ByteArray(width)).also { System.arraycopy(l, y * width, it, 0, width) }
        override fun getMatrix(): ByteArray = l
    }
    return runCatching { MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(luz))).text }.getOrNull()
}

// Información del contacto

@Composable
fun VentanaInfo(app: EstadoApp, s: Sesion, id: Long) {
    val base = s.base
    val contacto by lee(base, base.contacto(id), id) { base.contacto(id) }
    val c = contacto
    if (c == null) {
        LaunchedEffect(Unit) { app.infoDe = null }
        return
    }
    Window(onCloseRequest = { app.infoDe = null }, title = c.nombre, icon = iconoApp(),
        state = rememberWindowState(size = DpSize(440.dp, 600.dp), position = WindowPosition.PlatformDefault)) {
        ProtegeCaptura()
        Info(app, s, id)
    }
}

@Composable
fun Info(app: EstadoApp, s: Sesion, id: Long) {
    val base = s.base
    val contacto by lee(base, base.contacto(id), id) { base.contacto(id) }
    val estados by s.red.estados.collectAsState()
    val yo = remember { base.perfil() }
    // true es bloquear, false es borrar
    var confirma by remember { mutableStateOf<Boolean?>(null) }

    val c = contacto
    if (c == null) {
        LaunchedEffect(Unit) { app.infoDe = null }
        return
    }
    val estado = estados[id] ?: Estado.DESCONECTADO
    val numero = remember(c.clave) { yo?.let { numeroSeguridad(it.cuenta, c.clave) } ?: "" }

    Panel { Bloques({
        Row(verticalAlignment = Alignment.CenterVertically) {
            val foto by lee(base, null as ByteArray?, id, c.huellaAvatar) { base.avatarDe(id) }
            Foto(estado, 84.dp, imagen = foto)
            Column(Modifier.padding(start = 12.dp)) {
                Text(c.nombre, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = paleta.texto)
                Text(estado.texto, color = colorDe(estado))
                if (c.frase.isNotBlank()) Text(c.frase, color = paleta.gris, fontSize = 12.sp)
            }
        }
        if (c.pendiente) {
            Spacer(Modifier.height(14.dp))
            Text(Tr("info.wants_to_add", c.nombre), color = paleta.texto, modifier = Modifier.fillMaxWidth().background(paleta.ojo).padding(10.dp))
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Boton(Tr("common.accept")) { s.red.aceptaSolicitud(id); app.infoDe = null; app.abreChat(id) }
                Boton(Tr("common.reject")) { s.red.quita(id, bloquear = false); app.infoDe = null }
                Boton(Tr("info.block")) { s.red.quita(id, bloquear = true); app.infoDe = null }
            }
        }
    }, {
        Seccion(Tr("info.safety_number"), arriba = 0.dp)
        Text(numero, fontFamily = FontFamily.Monospace, fontSize = 16.sp, color = paleta.texto, modifier = Modifier.fillMaxWidth().background(paleta.banda).padding(12.dp))
        Text(Tr("info.safety_hint", c.nombre), color = paleta.gris, fontSize = 11.sp)
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(Tr("info.verified"), color = paleta.texto, modifier = Modifier.weight(1f))
            Switch(c.verificado, { base.cambiaContacto(id, verificado = it) })
        }
    }, {
        Seccion(Tr("info.address"), arriba = 0.dp)
        Text("${c.onion}.onion", fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = paleta.gris)
        Spacer(Modifier.height(20.dp))
        if (!c.pendiente) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Boton(Tr("info.block")) { confirma = true }
            Boton(Tr("info.delete")) { confirma = false }
        }
    }) }

    confirma?.let { bloquea ->
        AlertDialog(
            onDismissRequest = { confirma = null },
            title = { Text(if (bloquea) Tr("info.block_q", c.nombre) else Tr("info.delete_q", c.nombre)) },
            text = { Text(Tr("info.delete_note") + if (bloquea) " " + Tr("info.block_note") else "") },
            confirmButton = { TextButton({
                confirma = null
                app.chats.remove(id)
                app.infoDe = null
                s.red.quita(id, bloquea)
            }) { Text(if (bloquea) Tr("info.block") else Tr("common.delete")) } },
            dismissButton = { TextButton({ confirma = null }) { Text(Tr("common.cancel")) } },
        )
    }
}

@Composable
internal fun Seccion(titulo: String, arriba: Dp = 12.dp) {
    Text(titulo, fontWeight = FontWeight.Bold, color = paleta.grupo, fontSize = 14.sp, modifier = Modifier.fillMaxWidth().padding(top = arriba, bottom = 4.dp))
}

// Opciones

@Composable
fun VentanaOpciones(app: EstadoApp, s: Sesion) {
    Window(onCloseRequest = { app.opciones = false }, title = Tr("contacts.options"), icon = iconoApp(),
        state = rememberWindowState(size = DpSize(760.dp, 720.dp), position = WindowPosition.PlatformDefault)) {
        ProtegeCaptura()
        Opciones(app, s)
    }
}

@Composable
fun Opciones(app: EstadoApp, s: Sesion) {
    val ambito = rememberCoroutineScope()
    var aviso by remember { mutableStateOf<String?>(null) }

    Panel { Bloques({
        Seccion(Tr("settings.appearance"), arriba = 0.dp)
        Opcion(Tr("settings.skin_classic"), app.aspecto == Aspecto.CLASICO) { app.aspecto = Aspecto.CLASICO; Preferencias.aspecto = Aspecto.CLASICO }
        Opcion(Tr("settings.skin_standard"), app.aspecto == Aspecto.ESTANDAR) { app.aspecto = Aspecto.ESTANDAR; Preferencias.aspecto = Aspecto.ESTANDAR }
        Spacer(Modifier.height(4.dp))
        Opcion(Tr("settings.theme_system"), app.modo == Modo.SISTEMA) { app.modo = Modo.SISTEMA; Preferencias.modo = Modo.SISTEMA }
        Opcion(Tr("settings.theme_light"), app.modo == Modo.CLARO) { app.modo = Modo.CLARO; Preferencias.modo = Modo.CLARO }
        Opcion(Tr("settings.theme_dark"), app.modo == Modo.OSCURO) { app.modo = Modo.OSCURO; Preferencias.modo = Modo.OSCURO }
    }, {
        Seccion(Tr("settings.security"), arriba = 0.dp)
        Text(if (Escudo.hay) Tr("settings.capture_protected") else Tr("settings.capture_unprotected"), color = paleta.gris, fontSize = 12.sp)
        Text(Tr("settings.data_location", Rutas.datos.absolutePath), color = paleta.gris, fontSize = 12.sp)
        var cifra by remember { mutableStateOf(s.base.cifraFicheros) }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(Tr("settings.files_encrypt"), color = paleta.texto, fontSize = 13.sp, modifier = Modifier.weight(1f))
            Switch(cifra, { cifra = it; s.base.cifraFicheros = it })
        }
        Text(Tr("settings.files_encrypt_hint"), color = paleta.gris, fontSize = 12.sp)
        Text(Tr("settings.files_encrypt_old_hint"), color = paleta.gris, fontSize = 12.sp)
        var avisos by remember { mutableStateOf(s.base.contenidoAvisos) }
        Text(Tr("settings.notify"), color = paleta.texto, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
        for ((c, k) in listOf(Contenido.TODO to "settings.notify_all", Contenido.NOMBRE to "settings.notify_name", Contenido.NADA to "settings.notify_none")) {
            Opcion(Tr(k), avisos == c) { avisos = c; s.base.contenidoAvisos = c }
        }
        Text(Tr("settings.notify_hint"), color = paleta.gris, fontSize = 12.sp)
        Text(Tr("settings.invisible_hint"), color = paleta.gris, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
    }, {
        Seccion(Tr("settings.connection"), arriba = 0.dp)
        Boton(Tr("settings.renew_tor"), Modifier.fillMaxWidth()) {
            ambito.launch { aviso = withContext(Dispatchers.IO) { renuevaTor(s) } }
        }
        aviso?.let { Text(it, color = paleta.gris, fontSize = 12.sp) }
    }, {
        Seccion(Tr("settings.scan"), arriba = 0.dp)
        Text(Tr("settings.scan_hint"), color = paleta.gris, fontSize = 12.sp)
    }, {
        SeccionDispositivos(s)
    }, {
        Seccion(Tr("settings.language"), arriba = 0.dp)
        var idioma by remember { mutableStateOf(Preferencias.idioma) }
        Opcion(Tr("settings.theme_system"), idioma == null) {
            idioma = null; Preferencias.idioma = null; Tr.usa(Idioma.delSistema(Locale.getDefault()))
        }
        Idioma.entries.forEach { i ->
            Opcion(i.nombre, idioma == i) { idioma = i; Preferencias.idioma = i; Tr.usa(i) }
        }
    }) }
}

@Composable
private fun Opcion(texto: String, elegida: Boolean, alPulsar: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = alPulsar), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(elegida, alPulsar)
        Text(texto, color = paleta.texto, fontSize = 13.sp)
    }
}

// Acerca de

@Composable
fun VentanaAcerca(app: EstadoApp) {
    var licencias by remember { mutableStateOf(false) }
    Window(onCloseRequest = { app.acerca = false }, title = Tr("menu.about"), icon = iconoApp(), resizable = false,
        state = rememberWindowState(size = DpSize(440.dp, 520.dp), position = WindowPosition.PlatformDefault)) {
        Acerca { licencias = true }
    }
    if (licencias) {
        Window(onCloseRequest = { licencias = false }, title = Tr("about.view_licenses"), icon = iconoApp(),
            state = rememberWindowState(size = DpSize(720.dp, 640.dp), position = WindowPosition.PlatformDefault)) {
            Panel { SelectionContainer { Text(Legal.licencias, color = paleta.texto, fontSize = 12.sp, fontFamily = FontFamily.Monospace) } }
        }
    }
}

@Composable
fun Acerca(verLicencias: () -> Unit) {
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(iconoApp(), null, Modifier.size(72.dp))
            Column(Modifier.padding(start = 12.dp)) {
                Text("Enigmessage", fontWeight = FontWeight.Bold, fontSize = 20.sp, color = paleta.grupo)
                Text(Tr("about.version", System.getProperty("jpackage.app-version") ?: "dev"), color = paleta.gris, fontSize = 12.sp)
                Text(Legal.COPYRIGHT, color = paleta.gris, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(Tr("about.text"), color = paleta.texto, fontSize = 12.sp)
        Spacer(Modifier.height(10.dp))
        Text(Tr("about.license"), color = paleta.texto, fontSize = 12.sp)
        Spacer(Modifier.height(12.dp))
        Boton(Tr("about.view_licenses"), Modifier.fillMaxWidth(), alPulsar = verLicencias)
    }
}
