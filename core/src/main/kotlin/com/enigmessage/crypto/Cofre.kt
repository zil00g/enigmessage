/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.crypto

import com.goterl.lazysodium.interfaces.AEAD
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer

// Los ficheros que se mandan y se reciben, cifrados en disco. Van en bloques de 64 KB con
// XChaCha20-Poly1305: cada bloque lleva su número dentro de lo autenticado, así que no se pueden
// cambiar de sitio, y el último va marcado como final, así que no se puede recortar el fichero
// sin que se note. Por eso se puede seguir una descarga cortada y mandar desde la mitad.
// Si va cifrado lo dice el nombre, que acaba en [EXT], nunca lo que lleva dentro: así un fichero
// en claro que empiece igual que uno cifrado no se puede confundir.
object Cofre {
    const val EXT = ".cifrado"
    private val MAGIA = "ENIGF2".toByteArray()
    private const val BASE = 16
    const val CABECERA = 6 + BASE
    const val BLOQUE = 64 * 1024
    private const val MAC = AEAD.XCHACHA20POLY1305_IETF_ABYTES
    private const val CIFRADO = BLOQUE + MAC

    fun cifrado(f: File) = f.name.endsWith(EXT)

    // Lo que ocupa el fichero sin cifrar. En uno a medias solo hay bloques enteros.
    fun tamano(f: File): Long {
        if (!cifrado(f)) return f.length()
        val n = (f.length() - CABECERA).coerceAtLeast(0)
        val resto = n % CIFRADO
        return n / CIFRADO * BLOQUE + if (resto > MAC) resto - MAC else 0
    }

    // Abre para escribir. Si va cifrado o no lo dice el nombre de [f]. Con [sigue] continúa uno
    // a medias: lo que hubiera de un bloque sin acabar se tira y se vuelve a pedir desde ahí.
    fun escribe(f: File, clave: ByteArray, sigue: Boolean = false): Escritor {
        if (!cifrado(f)) return Escritor(FileOutputStream(f, sigue), null, null, 0)
        if (sigue && f.length() >= CABECERA) {
            val base = ByteArray(BASE)
            RandomAccessFile(f, "r").use { r ->
                val m = ByteArray(MAGIA.size).also { r.readFully(it) }
                if (!m.contentEquals(MAGIA)) throw IOException("fichero cifrado sin cabecera")
                r.readFully(base)
            }
            val bloques = (f.length() - CABECERA) / CIFRADO
            RandomAccessFile(f, "rw").use { it.setLength(CABECERA + bloques * CIFRADO) }
            return Escritor(FileOutputStream(f, true), clave, base, bloques)
        }
        val sale = FileOutputStream(f)
        val base = Sodio.azar(BASE)
        sale.write(MAGIA); sale.write(base)
        return Escritor(sale, clave, base, 0)
    }

    // Abre para leer en claro desde [desde]
    fun lee(f: File, clave: ByteArray, desde: Long = 0): InputStream {
        if (!cifrado(f)) return FileInputStream(f).also { it.skipNBytes(desde) }
        return Lector(f, clave, desde)
    }

    private fun nonce(base: ByteArray, n: Long) = base + ByteBuffer.allocate(8).putLong(n).array()

    private fun ad(n: Long, final: Boolean) = ByteBuffer.allocate(9).putLong(n).put(if (final) 1 else 0).array()

    class Escritor internal constructor(
        private val sale: OutputStream,
        private val clave: ByteArray?,
        private val base: ByteArray?,
        private var n: Long,
    ) : AutoCloseable {
        private val buf = if (clave != null) ByteArray(BLOQUE) else null
        private var lleno = 0
        private var cerrado = false

        fun escribe(b: ByteArray, desde: Int = 0, largo: Int = b.size) {
            check(!cerrado) { "escritor cerrado" }
            if (buf == null) { sale.write(b, desde, largo); return }
            var i = desde
            var queda = largo
            while (queda > 0) {
                // Un bloque lleno se escribe cuando llega más: el último tiene que ir marcado como final
                if (lleno == BLOQUE) vacia(final = false)
                val c = minOf(queda, BLOQUE - lleno)
                System.arraycopy(b, i, buf, lleno, c)
                lleno += c; i += c; queda -= c
            }
        }

        private fun vacia(final: Boolean) {
            val b = buf ?: return
            val c = ByteArray(lleno + MAC)
            val ad = ad(n, final)
            check(Sodio.ls.cryptoAeadXChaCha20Poly1305IetfEncrypt(c, null, b, lleno.toLong(), ad, ad.size.toLong(), null, nonce(base!!, n), clave!!))
            sale.write(c)
            b.fill(0, 0, lleno)
            lleno = 0
            n++
        }

        // Con [entero] escribe lo que queda como bloque final. Si no, lo que no está en disco se
        // pierde y la descarga seguirá desde el último bloque entero. Cerrar otra vez no hace nada.
        fun cierra(entero: Boolean) {
            if (cerrado) return
            cerrado = true
            try {
                if (entero && buf != null) vacia(final = true)
                sale.close()
            } finally {
                buf?.fill(0)
                lleno = 0
            }
        }

        override fun close() = cierra(true)
    }

    private class Lector(f: File, private val clave: ByteArray, desde: Long) : InputStream() {
        private val raf = RandomAccessFile(f, "r")
        private val base = ByteArray(BASE)
        private var n = desde / BLOQUE
        private var claro = ByteArray(0)
        private var pos = 0
        private var leidos = 0
        private var final = false

        init {
            // Si algo falla al abrirlo, el fichero no se queda abierto
            try {
                val m = ByteArray(MAGIA.size).also { raf.readFully(it) }
                if (!m.contentEquals(MAGIA)) throw IOException("fichero cifrado sin cabecera")
                raf.readFully(base)
                raf.seek(CABECERA + n * CIFRADO)
                if (siguiente()) pos = (desde % BLOQUE).toInt().coerceAtMost(claro.size)
            } catch (e: Throwable) {
                raf.close()
                throw e
            }
        }

        private fun siguiente(): Boolean {
            if (final) return false
            val c = ByteArray(CIFRADO)
            var leido = 0
            while (leido < c.size) {
                val r = raf.read(c, leido, c.size - leido)
                if (r < 0) break
                leido += r
            }
            if (leido == 0) {
                // Se acabó sin ver el bloque final: lo han recortado
                if (leidos > 0) throw IOException("fichero cifrado cortado")
                return false
            }
            if (leido < MAC) throw IOException("fichero cifrado cortado")
            val m = ByteArray(leido - MAC)
            // Solo el bloque final puede no estar lleno. Uno lleno puede ser final o no: lo dice su marca.
            val esFinal = when {
                leido < CIFRADO -> if (descifra(m, c, leido, true)) true else throw IOException("fichero cifrado dañado")
                descifra(m, c, leido, false) -> false
                descifra(m, c, leido, true) -> true
                else -> throw IOException("fichero cifrado dañado")
            }
            claro.fill(0)
            claro = m
            pos = 0
            n++
            leidos++
            final = esFinal
            return true
        }

        private fun descifra(m: ByteArray, c: ByteArray, largo: Int, final: Boolean): Boolean {
            val ad = ad(n, final)
            return Sodio.ls.cryptoAeadXChaCha20Poly1305IetfDecrypt(m, null, null, c, largo.toLong(), ad, ad.size.toLong(), nonce(base, n), clave)
        }

        override fun read(): Int {
            val b = ByteArray(1)
            return if (read(b, 0, 1) < 0) -1 else b[0].toInt() and 0xff
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            while (pos >= claro.size) if (!siguiente()) return -1
            val c = minOf(len, claro.size - pos)
            System.arraycopy(claro, pos, b, off, c)
            pos += c
            return c
        }

        override fun close() {
            claro.fill(0)
            raf.close()
        }
    }
}
