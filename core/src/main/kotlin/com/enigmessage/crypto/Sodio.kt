/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.crypto

import com.goterl.lazysodium.LazySodium
import com.goterl.lazysodium.interfaces.SecretBox
import com.goterl.lazysodium.interfaces.Sign
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

// Todo lo de cifrar pasa por libsodium. Cada plataforma pone su versión al arrancar.
object Sodio {
    @Volatile private var ls0: LazySodium? = null

    val ls: LazySodium get() = ls0 ?: error("libsodium no está inicializado")

    fun pon(s: LazySodium) {
        ls0 = s
    }

    fun azar(n: Int): ByteArray = ls.randomBytesBuf(n)

    fun borra(b: ByteArray?) {
        if (b != null) ls.sodiumMemZero(b, b.size)
    }

    fun firma(secreta: ByteArray, m: ByteArray): ByteArray {
        val f = ByteArray(Sign.BYTES)
        check(ls.cryptoSignDetached(f, m, m.size.toLong(), secreta)) { "firma fallida" }
        return f
    }

    fun vale(publica: ByteArray, m: ByteArray, f: ByteArray): Boolean =
        f.size == Sign.BYTES && publica.size == Sign.PUBLICKEYBYTES &&
            ls.cryptoSignVerifyDetached(f, m, m.size, publica)

    // Pega las partes tal cual. Solo para lo que ya está guardado en disco y no puede cambiar.
    fun pegado(vararg partes: ByteArray): ByteArray {
        val todo = partes.fold(ByteArray(0)) { a, p -> a + p }
        val r = ByteArray(32)
        check(ls.cryptoGenericHash(r, r.size, todo, todo.size.toLong()))
        return r
    }

    // Cada parte lleva delante su longitud: así "AB"+"C" y "A"+"BC" no dan lo mismo
    fun resumen(etiqueta: String, vararg partes: ByteArray): ByteArray {
        val todo = ByteArrayOutputStream()
        for (p in listOf(etiqueta.toByteArray()) + partes) {
            todo.write(ByteBuffer.allocate(4).putInt(p.size).array())
            todo.write(p)
        }
        val b = todo.toByteArray()
        val r = ByteArray(32)
        check(ls.cryptoGenericHash(r, r.size, b, b.size.toLong()))
        borra(b)
        return r
    }

    fun cierra(clave: ByteArray, claro: ByteArray): ByteArray {
        val nonce = azar(SecretBox.NONCEBYTES)
        val c = ByteArray(claro.size + SecretBox.MACBYTES)
        check(ls.cryptoSecretBoxEasy(c, claro, claro.size.toLong(), nonce, clave))
        return nonce + c
    }

    fun abre(clave: ByteArray, caja: ByteArray): ByteArray? {
        if (caja.size < SecretBox.NONCEBYTES + SecretBox.MACBYTES) return null
        val nonce = caja.copyOfRange(0, SecretBox.NONCEBYTES)
        val c = caja.copyOfRange(SecretBox.NONCEBYTES, caja.size)
        val claro = ByteArray(c.size - SecretBox.MACBYTES)
        return if (ls.cryptoSecretBoxOpenEasy(claro, c, c.size.toLong(), nonce, clave)) claro else null
    }
}

class Identidad(val publica: ByteArray, val secreta: ByteArray) {
    companion object {
        fun nueva(): Identidad {
            val p = ByteArray(Sign.PUBLICKEYBYTES)
            val s = ByteArray(Sign.SECRETKEYBYTES)
            check(Sodio.ls.cryptoSignKeypair(p, s)) { "no se pudo generar la identidad" }
            return Identidad(p, s)
        }
    }
}

// Los dos teléfonos ven el mismo número. Sirve para comprobar en persona que nadie se metió en medio.
fun numeroSeguridad(a: ByteArray, b: ByteArray): String {
    val (x, y) = if (comparaClaves(a, b) <= 0) a to b else b to a
    val h = Sodio.pegado("ENIG-safety".toByteArray(), x, y)
    val cifras = StringBuilder()
    for (i in 0 until 12) {
        val v = ((h[i * 2].toInt() and 0xff) shl 8) or (h[i * 2 + 1].toInt() and 0xff)
        cifras.append("%05d".format(v % 100000))
    }
    return cifras.chunked(5).joinToString(" ")
}

fun comparaClaves(a: ByteArray, b: ByteArray): Int {
    for (i in a.indices) {
        val d = (a[i].toInt() and 0xff) - (b[i].toInt() and 0xff)
        if (d != 0) return d
    }
    return 0
}
