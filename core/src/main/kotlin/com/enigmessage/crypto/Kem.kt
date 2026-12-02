/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.crypto

import org.bouncycastle.crypto.generators.MLKEMKeyPairGenerator
import org.bouncycastle.crypto.kems.MLKEMExtractor
import org.bouncycastle.crypto.kems.MLKEMGenerator
import org.bouncycastle.crypto.params.MLKEMKeyGenerationParameters
import org.bouncycastle.crypto.params.MLKEMParameters
import org.bouncycastle.crypto.params.MLKEMPrivateKeyParameters
import org.bouncycastle.crypto.params.MLKEMPublicKeyParameters
import java.io.IOException
import java.security.SecureRandom

// ML-KEM-768, la parte post-cuántica. Va junto a X25519: mientras aguante uno de los dos, vale.
object Kem {
    private val TIPO = MLKEMParameters.ml_kem_768
    const val PUBLICA = 1184
    const val CIFRADO = 1088

    class Pareja internal constructor(val publica: ByteArray, internal val secreta: MLKEMPrivateKeyParameters) {
        fun tira() = secreta.destroy()
    }

    fun pareja(): Pareja {
        val g = MLKEMKeyPairGenerator()
        g.init(MLKEMKeyGenerationParameters(SecureRandom(), TIPO))
        val p = g.generateKeyPair()
        return Pareja((p.public as MLKEMPublicKeyParameters).encoded, p.private as MLKEMPrivateKeyParameters)
    }

    // Devuelve lo que hay que mandarle al otro y el secreto que queda entre los dos
    fun encierra(suya: ByteArray): Pair<ByteArray, ByteArray> {
        if (suya.size != PUBLICA) throw IOException("clave ML-KEM con tamaño incorrecto")
        val pk = try {
            MLKEMPublicKeyParameters(TIPO, suya)
        } catch (e: IllegalArgumentException) {
            throw IOException("clave ML-KEM inválida", e)
        }
        val e = MLKEMGenerator(SecureRandom()).generateEncapsulated(pk)
        try {
            return e.encapsulation to e.secret
        } finally {
            e.destroy()
        }
    }

    fun saca(p: Pareja, cifrado: ByteArray): ByteArray {
        if (cifrado.size != CIFRADO) throw IOException("texto cifrado ML-KEM con tamaño incorrecto")
        return MLKEMExtractor(p.secreta).extractSecret(cifrado)
    }
}
