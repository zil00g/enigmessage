/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.data

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

// Entrar solo con la huella. Lo que sale de la contraseña se guarda cifrado con una clave del
// Keystore que solo se usa tras una huella fuerte, y que el sistema tira si se añade o se quita
// una huella del teléfono. Entonces vuelve a hacer falta la contraseña. El secreto propio del
// teléfono (Llavero) se sigue mezclando igual que con la contraseña.
object Huella {
    private const val ALIAS = "enigmessage-biometric"
    private const val PREFS = "vault"
    private const val GUARDADO = "bio_secret"

    fun hay(c: Context): Boolean =
        BiometricManager.from(c).canAuthenticate(BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS

    fun activa(c: Context): Boolean = prefs(c).contains(GUARDADO)

    // Para guardar el secreto. Antes de usarlo tiene que pasar por BiometricPrompt.
    fun cifrador(): Cipher {
        // Cada vez que se activa, una clave nueva
        tiraClave()
        return Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, creaClave()) }
    }

    fun guarda(c: Context, autorizado: Cipher, secreto: ByteArray) {
        val b = autorizado.iv + autorizado.doFinal(secreto)
        prefs(c).edit().putString(GUARDADO, Base64.encodeToString(b, Base64.NO_WRAP)).apply()
    }

    // Para BiometricPrompt, o null si no hay nada guardado o la clave ya no vale porque han
    // cambiado las huellas. En ese caso se borra todo y toca la contraseña.
    fun descifrador(c: Context): Cipher? {
        val b = prefs(c).getString(GUARDADO, null)?.let { Base64.decode(it, Base64.NO_WRAP) } ?: return null
        val k = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.getKey(ALIAS, null) as? SecretKey
        if (k == null || b.size < 12 + 16) { quita(c); return null }
        return try {
            Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, b, 0, 12)) }
        } catch (_: KeyPermanentlyInvalidatedException) {
            quita(c)
            null
        }
    }

    fun recupera(c: Context, autorizado: Cipher): ByteArray {
        val b = Base64.decode(prefs(c).getString(GUARDADO, null) ?: error("sin secreto"), Base64.NO_WRAP)
        return autorizado.doFinal(b, 12, b.size - 12)
    }

    fun quita(c: Context) {
        prefs(c).edit().remove(GUARDADO).apply()
        tiraClave()
    }

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun tiraClave() {
        runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(ALIAS) }
    }

    private fun creaClave(): SecretKey {
        val s = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)
            .apply {
                // Cada uso pide una huella en ese momento, nada de "vale durante X segundos"
                if (Build.VERSION.SDK_INT >= 30) setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
                else @Suppress("DEPRECATION") setUserAuthenticationValidityDurationSeconds(-1)
            }
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply { init(s) }.generateKey()
    }
}
