/*
 * Enigmessage - mensajería por Tor
 * Copyright (C) 2026 zil00g <zil00g@protonmail.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.enigmessage.crypto

import com.goterl.lazysodium.interfaces.KeyExchange
import com.goterl.lazysodium.interfaces.SecretStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.Socket
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit

// Saludo, versión 4, al estilo SIGMA-R:
//   A>B  "ENIG" 4 | eA | kemA
//   B>A  eB | ct
//   A>B  largo | caja(idA | firmaA | pase)
//   B>A  caja(idB | firmaB)
// Las cajas se cierran con claves que salen de X25519 y ML-KEM a la vez, así que quien mire
// no ve quién habla con quién. Se identifica primero el que llama: Tor ya garantiza que al otro
// lado del onion está su dueño. El que atiende solo dice quién es si el que llama trae un pase
// que vale (es un contacto, trae la ficha de mi invitación, la prueba de vinculación o la lista
// firmada de su cuenta). Si no, corta sin haber dicho nada.
// Cada uno firma lo hablado hasta ahí y su propia identidad.
// Después cada sentido va por su propio secretstream.
class Canal private constructor(
    private val sock: Socket,
    private val entra: DataInputStream,
    private val sale: DataOutputStream,
    val otro: ByteArray,
    // Lo que trajo el que llama para que le atendiéramos. Vacío en el que llama.
    val pase: ByteArray,
    private val tx: SecretStream.State,
    private val rx: SecretStream.State,
) {
    private val cerrojo = Any()
    private val ls get() = Sodio.ls

    fun manda(claro: ByteArray) {
        require(claro.size <= MAX_TRAMA) { "trama demasiado grande" }
        val c = ByteArray(claro.size + SecretStream.ABYTES)
        synchronized(cerrojo) {
            check(ls.cryptoSecretStreamPush(tx, c, claro, claro.size.toLong(), SecretStream.TAG_MESSAGE))
            sale.writeInt(c.size)
            sale.write(c)
            sale.flush()
        }
    }

    fun recibe(): ByteArray {
        val n = entra.readInt()
        if (n < SecretStream.ABYTES || n > MAX_TRAMA + SecretStream.ABYTES) throw IOException("longitud de trama inválida")
        val c = ByteArray(n)
        entra.readFully(c)
        val claro = ByteArray(n - SecretStream.ABYTES)
        val tag = ByteArray(1)
        if (!ls.cryptoSecretStreamPull(rx, claro, tag, c, n.toLong())) throw IOException("trama no auténtica")
        if (tag[0] == SecretStream.TAG_FINAL) throw IOException("canal cerrado por el otro extremo")
        return claro
    }

    // Como recibe(), pero si no llega nada en [plazo] ms se cierra el canal y salta un error.
    // Una lectura bloqueada no se puede cancelar de otra forma.
    fun recibe(plazo: Long): ByteArray = conPlazo(sock, plazo) { recibe() }

    fun cierra() {
        runCatching { sock.close() }
    }

    val cerrado get() = sock.isClosed

    companion object {
        const val MAX_TRAMA = 64 * 1024
        const val MAX_PASE = 16 * 1024
        private val MAGIA = byteArrayOf('E'.code.toByte(), 'N'.code.toByte(), 'I'.code.toByte(), 'G'.code.toByte(), 4)
        // Lo más que puede durar el saludo entero. Quien vaya más lento ocupa un hueco a propósito.
        private const val SALUDO_ENTRA = 60_000L
        private const val PRIMER_BLOQUE = 10_000L
        private const val SALUDO_SALE = 90_000L
        private const val ESPERA_QUIETO = 300_000
        private const val CAJA = 24 + 16 + 32 + 64
        private val A2B = "c2s".toByteArray()
        private val B2A = "s2c".toByteArray()

        private val vigia = ScheduledThreadPoolExecutor(1) { r -> Thread(r, "plazos").apply { isDaemon = true } }
            .apply { removeOnCancelPolicy = true }

        // Si [haz] no acaba en [plazo] ms se cierra el socket, que es lo único que despierta una lectura
        private fun <T> conPlazo(sock: Socket, plazo: Long, haz: () -> T): T {
            val t = vigia.schedule({ runCatching { sock.close() } }, plazo, TimeUnit.MILLISECONDS)
            try {
                return haz()
            } finally {
                t.cancel(false)
            }
        }

        fun llama(sock: Socket, yo: Identidad, espero: ByteArray, pase: ByteArray = ByteArray(0)): Canal {
            require(pase.size <= MAX_PASE) { "pase demasiado grande" }
            return conPlazo(sock, SALUDO_SALE) { llama0(sock, yo, espero, pase) }
        }

        private fun llama0(sock: Socket, yo: Identidad, espero: ByteArray, pase: ByteArray): Canal {
            sock.soTimeout = SALUDO_SALE.toInt()
            val entra = DataInputStream(sock.getInputStream().buffered())
            val sale = DataOutputStream(sock.getOutputStream().buffered())
            val (eA, eAs) = efimera()
            val kem = Kem.pareja()
            var secreto: ByteArray? = null
            val rx = ByteArray(KeyExchange.SESSIONKEYBYTES)
            val tx = ByteArray(KeyExchange.SESSIONKEYBYTES)
            try {
                val hola = MAGIA + eA + kem.publica
                sale.write(hola); sale.flush()

                val eB = lee(entra, 32)
                val ct = lee(entra, Kem.CIFRADO)
                secreto = Kem.saca(kem, ct)
                check(Sodio.ls.cryptoKxClientSessionKeys(rx, tx, eA, eAs, eB))
                val h1 = Sodio.resumen("ENIG4-h1", hola, eB, ct)

                val firmaA = Sodio.firma(yo.secreta, Sodio.resumen("ENIG4-C", h1, yo.publica, pase))
                val cajaA = Sodio.cierra(paso(A2B, tx, secreto, h1), yo.publica + firmaA + pase)
                sale.writeShort(cajaA.size); sale.write(cajaA); sale.flush()
                val h2 = Sodio.resumen("ENIG4-h2", h1, cajaA)

                // Si no le valgo, el otro cierra aquí sin haber dicho quién es
                val cajaB = lee(entra, CAJA)
                val dentro = Sodio.abre(paso(B2A, rx, secreto, h2), cajaB) ?: throw IOException("caja del contacto rota")
                val otro = dentro.copyOfRange(0, 32)
                val firmaB = dentro.copyOfRange(32, 96)
                if (!otro.contentEquals(espero)) throw IOException("la identidad del contacto no coincide")
                if (!Sodio.vale(otro, Sodio.resumen("ENIG4-S", h2, otro), firmaB)) throw IOException("firma del contacto inválida")

                val hf = Sodio.resumen("ENIG4-hf", h2, cajaB)
                return arranca(sock, entra, sale, otro, ByteArray(0), mezcla(A2B, tx, secreto, hf), mezcla(B2A, rx, secreto, hf))
            } finally {
                Sodio.borra(eAs); Sodio.borra(secreto); Sodio.borra(rx); Sodio.borra(tx); kem.tira()
            }
        }

        // [admite] decide, con la identidad ya comprobada y su pase, si se le contesta
        fun atiende(sock: Socket, yo: Identidad, admite: (otro: ByteArray, pase: ByteArray) -> Boolean): Canal =
            conPlazo(sock, SALUDO_ENTRA) { atiende0(sock, yo, admite) }

        private fun atiende0(sock: Socket, yo: Identidad, admite: (ByteArray, ByteArray) -> Boolean): Canal {
            sock.soTimeout = SALUDO_ENTRA.toInt()
            val entra = DataInputStream(sock.getInputStream().buffered())
            val sale = DataOutputStream(sock.getOutputStream().buffered())
            // El primer bloque llega de un solo envío. Quien no lo manda entero en 10 s no viene a
            // hablar sino a ocupar uno de los pocos huecos de saludo, así que se le corta.
            val corte = vigia.schedule({ runCatching { sock.close() } }, PRIMER_BLOQUE, TimeUnit.MILLISECONDS)
            val magia = lee(entra, MAGIA.size)
            if (!magia.contentEquals(MAGIA)) throw IOException("protocolo desconocido")
            val eA = lee(entra, 32)
            val kemA = lee(entra, Kem.PUBLICA)
            corte.cancel(false)
            val hola = magia + eA + kemA

            val (eB, eBs) = efimera()
            val (ct, secreto) = Kem.encierra(kemA)
            val rx = ByteArray(KeyExchange.SESSIONKEYBYTES)
            val tx = ByteArray(KeyExchange.SESSIONKEYBYTES)
            try {
                check(Sodio.ls.cryptoKxServerSessionKeys(rx, tx, eB, eBs, eA))
                val h1 = Sodio.resumen("ENIG4-h1", hola, eB, ct)
                sale.write(eB); sale.write(ct); sale.flush()

                val largo = entra.readUnsignedShort()
                if (largo < CAJA || largo > CAJA + MAX_PASE) throw IOException("caja de quien llama con tamaño inválido")
                val cajaA = lee(entra, largo)
                val dentro = Sodio.abre(paso(A2B, rx, secreto, h1), cajaA) ?: throw IOException("caja de quien llama rota")
                val otro = dentro.copyOfRange(0, 32)
                val firmaA = dentro.copyOfRange(32, 96)
                val pase = dentro.copyOfRange(96, dentro.size)
                if (!Sodio.vale(otro, Sodio.resumen("ENIG4-C", h1, otro, pase), firmaA)) throw IOException("firma de quien llama inválida")
                if (!admite(otro, pase)) throw IOException("quien llama no trae un pase que valga")

                val h2 = Sodio.resumen("ENIG4-h2", h1, cajaA)
                val firmaB = Sodio.firma(yo.secreta, Sodio.resumen("ENIG4-S", h2, yo.publica))
                val cajaB = Sodio.cierra(paso(B2A, tx, secreto, h2), yo.publica + firmaB)
                sale.write(cajaB); sale.flush()

                val hf = Sodio.resumen("ENIG4-hf", h2, cajaB)
                return arranca(sock, entra, sale, otro, pase, mezcla(B2A, tx, secreto, hf), mezcla(A2B, rx, secreto, hf))
            } finally {
                Sodio.borra(eBs); Sodio.borra(secreto); Sodio.borra(rx); Sodio.borra(tx)
            }
        }

        private fun paso(sentido: ByteArray, kx: ByteArray, secreto: ByteArray, h: ByteArray) =
            Sodio.resumen("ENIG4-hs", sentido, kx, secreto, h)

        private fun mezcla(sentido: ByteArray, kx: ByteArray, secreto: ByteArray, h: ByteArray) =
            Sodio.resumen("ENIG4-key", sentido, kx, secreto, h)

        private fun arranca(sock: Socket, entra: DataInputStream, sale: DataOutputStream, otro: ByteArray, pase: ByteArray,
                            claveTx: ByteArray, claveRx: ByteArray): Canal {
            try {
                val tx = SecretStream.State()
                val cab = ByteArray(SecretStream.HEADERBYTES)
                check(Sodio.ls.cryptoSecretStreamInitPush(tx, cab, claveTx))
                sale.write(cab); sale.flush()

                val rx = SecretStream.State()
                check(Sodio.ls.cryptoSecretStreamInitPull(rx, lee(entra, SecretStream.HEADERBYTES), claveRx))

                // Los dos mandan un ping cada 2 minutos. Si en 5 no llega nada, la conexión está muerta.
                sock.soTimeout = ESPERA_QUIETO
                return Canal(sock, entra, sale, otro, pase, tx, rx)
            } finally {
                Sodio.borra(claveTx); Sodio.borra(claveRx)
            }
        }

        private fun efimera(): Pair<ByteArray, ByteArray> {
            val p = ByteArray(KeyExchange.PUBLICKEYBYTES)
            val s = ByteArray(KeyExchange.SECRETKEYBYTES)
            check(Sodio.ls.cryptoKxKeypair(p, s))
            return p to s
        }

        private fun lee(entra: DataInputStream, n: Int) = ByteArray(n).also { entra.readFully(it) }
    }
}
