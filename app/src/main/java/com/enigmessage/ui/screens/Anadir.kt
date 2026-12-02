/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.PersistableBundle
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.createBitmap
import androidx.core.graphics.set
import com.enigmessage.App
import com.enigmessage.data.Invitacion
import com.enigmessage.i18n.Tr
import com.enigmessage.ui.BarraTitulo
import com.enigmessage.ui.Boton
import com.enigmessage.ui.Pantalla
import com.enigmessage.ui.theme.paleta
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.delay

@Composable
fun PantallaAnadir(enlaceInicial: String, atras: () -> Unit, ve: (Pantalla) -> Unit) {
    val app = App.yo
    val c = LocalContext.current
    val yo = remember { app.base.perfil() } ?: return
    // La invitación caduca a los 5 minutos: se hace otra antes, así el QR que se ve siempre vale
    var vuelta by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay((Invitacion.VIDA - 60) * 1000); vuelta++ } }
    val mia = remember(yo.onion, vuelta) { app.red.miInvitacion() }
    val qr = remember(mia) { mia?.let { imagenQr(it) } }
    var enlace by remember(enlaceInicial) { mutableStateOf(enlaceInicial) }
    var error by remember { mutableStateOf<String?>(null) }

    fun anade(t: String, escaneado: Boolean) {
        val i = Invitacion.lee(t)
        when {
            i == null -> error = Tr("add.invalid")
            i.caducada() -> error = Tr("add.expired")
            app.red.esMia(i) -> error = Tr("add.own_invite")
            else -> {
                // Escaneado en persona queda verificado: nadie ha podido cambiar la clave por el camino
                val id = app.red.anade(i, verificado = escaneado)
                Toast.makeText(c, Tr("add.added", i.nombre), Toast.LENGTH_SHORT).show()
                ve(Pantalla.Chat(id))
            }
        }
    }

    val escaner = rememberLauncherForActivityResult(ScanContract()) { r -> r.contents?.let { anade(it, escaneado = true) } }

    Column(Modifier.fillMaxSize()) {
        BarraTitulo(Tr("add.title"), atras = atras)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().navigationBarsPadding().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 520.dp).fillMaxWidth()) {
                Text(Tr("add.your_code"), fontWeight = FontWeight.Bold, color = paleta.grupo, fontSize = 16.sp)
                Text(Tr("add.your_code_hint_phone"), color = paleta.gris, fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                if (qr != null) {
                    Image(qr.asImageBitmap(), Tr("add.qr"), filterQuality = FilterQuality.None,
                        modifier = Modifier.size(240.dp).background(Color.White).padding(8.dp).align(Alignment.CenterHorizontally))
                } else Text(Tr("add.not_published"), color = paleta.texto)
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                    Boton(Tr("add.share_link"), activo = mia != null) {
                        c.startActivity(Intent.createChooser(
                            Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, mia), Tr("add.share_invite")))
                    }
                    Boton(Tr("add.copy"), activo = mia != null) {
                        copia(c, mia!!)
                        Toast.makeText(c, Tr("add.copied"), Toast.LENGTH_SHORT).show()
                    }
                }

                HorizontalDivider(Modifier.padding(vertical = 20.dp), color = paleta.borde)

                Text(Tr("add.add_someone"), fontWeight = FontWeight.Bold, color = paleta.grupo, fontSize = 16.sp)
                Spacer(Modifier.height(8.dp))
                Boton(Tr("add.scan"), Modifier.fillMaxWidth()) { escaner.launch(opcionesEscaner()) }
                Spacer(Modifier.height(14.dp))
                Text(Tr("add.or_paste"), color = paleta.texto, fontSize = 13.sp)
                OutlinedTextField(enlace, { enlace = it.take(400); error = null }, Modifier.fillMaxWidth(), placeholder = { Text("enigmessage:v3/…") })
                Spacer(Modifier.height(8.dp))
                Boton(Tr("contacts.add"), Modifier.fillMaxWidth(), activo = enlace.isNotBlank()) { anade(enlace, escaneado = false) }
                error?.let { Text(it, color = paleta.texto, modifier = Modifier.fillMaxWidth().background(paleta.peligro).padding(8.dp)) }
                Spacer(Modifier.height(10.dp))
                Text(Tr("add.unverified_note"), color = paleta.gris, fontSize = 12.sp)
            }
        }
    }
}

internal fun opcionesEscaner() = ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE).setBeepEnabled(false)
    .setOrientationLocked(false).setPrompt(Tr("add.scan_prompt"))

// Al portapapeles, marcado como delicado para que Android 13+ no lo enseñe en la vista previa
internal fun copia(c: Context, t: String) {
    val clip = ClipData.newPlainText("Enigmessage", t)
    if (Build.VERSION.SDK_INT >= 33) clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
    c.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
}

internal fun imagenQr(t: String, lado: Int = 512): Bitmap {
    val m = QRCodeWriter().encode(t, BarcodeFormat.QR_CODE, lado, lado,
        mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.MARGIN to 1))
    val b = createBitmap(m.width, m.height, Bitmap.Config.RGB_565)
    for (x in 0 until m.width) for (y in 0 until m.height) b[x, y] = if (m[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE
    return b
}
