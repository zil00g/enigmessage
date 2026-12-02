/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.ui

import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.enigmessage.i18n.Tr
import javax.crypto.Cipher

// Pide la huella y autoriza [ci], una clave del Keystore que solo se puede usar así.
// [mal] recibe null si la persona solo ha cancelado.
fun pideHuella(a: FragmentActivity, titulo: String, ci: Cipher, bien: (Cipher) -> Unit, mal: (String?) -> Unit) {
    val p = BiometricPrompt(a, ContextCompat.getMainExecutor(a), object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
            val ok = result.cryptoObject?.cipher
            if (ok != null) bien(ok) else mal(null)
        }

        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
            val cancelado = errorCode == BiometricPrompt.ERROR_USER_CANCELED || errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                errorCode == BiometricPrompt.ERROR_CANCELED
            mal(if (cancelado) null else errString.toString())
        }
    })
    p.authenticate(
        BiometricPrompt.PromptInfo.Builder()
            .setTitle(titulo)
            .setNegativeButtonText(Tr("bio.use_password"))
            .setAllowedAuthenticators(BIOMETRIC_STRONG)
            .build(),
        BiometricPrompt.CryptoObject(ci),
    )
}
