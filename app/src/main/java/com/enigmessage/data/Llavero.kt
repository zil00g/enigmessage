/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.enigmessage.crypto.Sodio
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

// Un secreto al azar de este teléfono, cifrado con una clave AES-GCM que vive en el Keystore
// (en hardware si el teléfono lo tiene) y no se puede sacar. Se mezcla con la contraseña para
// hacer la clave de la base de datos. Los nombres guardados son los de siempre.
object Llavero {
    private const val ALIAS = "enigmessage-db-key"
    private const val PREFS = "vault"
    private const val CLAVE = "db_pass"

    fun claveBase(c: Context): ByteArray {
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        p.getString(CLAVE, null)?.let { g ->
            val b = Base64.decode(g, Base64.NO_WRAP)
            val ci = Cipher.getInstance("AES/GCM/NoPadding")
            ci.init(Cipher.DECRYPT_MODE, clave(), GCMParameterSpec(128, b, 0, 12))
            return ci.doFinal(b, 12, b.size - 12)
        }
        val s = Sodio.azar(32)
        val ci = Cipher.getInstance("AES/GCM/NoPadding")
        ci.init(Cipher.ENCRYPT_MODE, clave())
        p.edit().putString(CLAVE, Base64.encodeToString(ci.iv + ci.doFinal(s), Base64.NO_WRAP)).apply()
        return s
    }

    // Borra el secreto y su clave del Keystore
    fun olvida(c: Context) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(CLAVE).commit()
        runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(ALIAS) }
    }

    private fun clave(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        g.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return g.generateKey()
    }
}
