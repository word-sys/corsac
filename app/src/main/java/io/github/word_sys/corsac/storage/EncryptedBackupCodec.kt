// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.storage

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.security.SecureRandom
import java.util.Arrays
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

object EncryptedBackupCodec {
    class InvalidBackupFormatException(message: String) : IllegalArgumentException(message)

    private val MAGIC = "CORSACBK".toByteArray(Charsets.US_ASCII)
    private const val VERSION: Byte = 0x01
    const val DEFAULT_ITERATIONS = 120_000
    const val MIN_ITERATIONS = 10_000
    const val MAX_ITERATIONS = 2_000_000
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val KEY_BYTES = 32
    private const val GCM_TAG_BITS = 128
    private const val HEADER_BYTES = 8 + 1 + 4 + SALT_BYTES + IV_BYTES
    private const val MAX_DECOMPRESSED_BYTES = 16 * 1024 * 1024

    fun encrypt(
        plaintextUtf8: String,
        passphrase: CharArray,
        iterations: Int = DEFAULT_ITERATIONS,
    ): ByteArray {
        require(passphrase.isNotEmpty()) { "Passphrase must not be empty" }
        require(iterations in MIN_ITERATIONS..MAX_ITERATIONS) {
            "Iterations out of safe range: $iterations"
        }

        val random = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also { random.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { random.nextBytes(it) }

        val header = ByteBuffer.allocate(HEADER_BYTES).apply {
            put(MAGIC)
            put(VERSION)
            putInt(iterations)
            put(salt)
            put(iv)
        }.array()

        val compressed = gzip(plaintextUtf8.toByteArray(Charsets.UTF_8))
        val keyBytes = deriveKeyPbkdf2HmacSha256(passphrase, salt, iterations, KEY_BYTES)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.ENCRYPT_MODE,
                SecretKeySpec(keyBytes, "AES"),
                GCMParameterSpec(GCM_TAG_BITS, iv),
            )
            cipher.updateAAD(header)
            val ciphertext = cipher.doFinal(compressed)
            ByteArray(header.size + ciphertext.size).also { out ->
                System.arraycopy(header, 0, out, 0, header.size)
                System.arraycopy(ciphertext, 0, out, header.size, ciphertext.size)
            }
        } finally {
            Arrays.fill(keyBytes, 0)
        }
    }

    fun decrypt(
        envelope: ByteArray,
        passphrase: CharArray,
    ): String {
        if (envelope.size <= HEADER_BYTES + (GCM_TAG_BITS / 8)) {
            throw InvalidBackupFormatException("Backup file is too short")
        }
        for (i in MAGIC.indices) {
            if (envelope[i] != MAGIC[i]) {
                throw InvalidBackupFormatException("Unrecognized backup file header")
            }
        }
        val header = envelope.copyOfRange(0, HEADER_BYTES)
        val buf = ByteBuffer.wrap(header)
        buf.position(MAGIC.size)
        val version = buf.get()
        if (version != VERSION) {
            throw InvalidBackupFormatException("Unsupported backup format version: $version")
        }
        val iterations = buf.int
        if (iterations !in MIN_ITERATIONS..MAX_ITERATIONS) {
            throw InvalidBackupFormatException("Invalid backup KDF iteration count: $iterations")
        }
        val salt = ByteArray(SALT_BYTES).also { buf.get(it) }
        val iv = ByteArray(IV_BYTES).also { buf.get(it) }
        val ciphertext = envelope.copyOfRange(HEADER_BYTES, envelope.size)

        val keyBytes = deriveKeyPbkdf2HmacSha256(passphrase, salt, iterations, KEY_BYTES)
        val compressed = try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(keyBytes, "AES"),
                GCMParameterSpec(GCM_TAG_BITS, iv),
            )
            cipher.updateAAD(header)
            cipher.doFinal(ciphertext)
        } finally {
            Arrays.fill(keyBytes, 0)
        }

        val plaintextBytes = gunzipBounded(compressed, MAX_DECOMPRESSED_BYTES)
        return String(plaintextBytes, Charsets.UTF_8)
    }

    // Pure RFC 2898 PBKDF2-HMAC-SHA256 over Mac("HmacSHA256") for Android API 23 compatibility
    // (SecretKeyFactory lacks PBKDF2WithHmacSHA256 prior to API 26).
    internal fun deriveKeyPbkdf2HmacSha256(
        passphrase: CharArray,
        salt: ByteArray,
        iterations: Int,
        keyLengthBytes: Int = KEY_BYTES,
    ): ByteArray {
        val charBuf = CharBuffer.wrap(passphrase)
        val byteBuf = Charsets.UTF_8.encode(charBuf)
        val passwordBytes = ByteArray(byteBuf.remaining()).also { byteBuf.get(it) }
        if (byteBuf.hasArray()) Arrays.fill(byteBuf.array(), 0)

        try {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(passwordBytes, "HmacSHA256"))
            val hLen = mac.macLength
            val blocks = (keyLengthBytes + hLen - 1) / hLen
            val output = ByteArray(blocks * hLen)
            val blockIndex = ByteArray(4)

            for (block in 1..blocks) {
                blockIndex[0] = (block ushr 24).toByte()
                blockIndex[1] = (block ushr 16).toByte()
                blockIndex[2] = (block ushr 8).toByte()
                blockIndex[3] = block.toByte()

                mac.reset()
                mac.update(salt)
                mac.update(blockIndex)
                var u = mac.doFinal()
                val t = u.copyOf()

                for (iter in 1 until iterations) {
                    mac.reset()
                    u = mac.doFinal(u)
                    for (j in t.indices) {
                        t[j] = (t[j].toInt() xor u[j].toInt()).toByte()
                    }
                }
                System.arraycopy(t, 0, output, (block - 1) * hLen, hLen)
                Arrays.fill(u, 0)
                Arrays.fill(t, 0)
            }
            return if (output.size == keyLengthBytes) {
                output
            } else {
                output.copyOf(keyLengthBytes).also { Arrays.fill(output, 0) }
            }
        } finally {
            Arrays.fill(passwordBytes, 0)
        }
    }

    private fun gzip(raw: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(raw.size.coerceAtMost(4096))
        GZIPOutputStream(out).use { gz -> gz.write(raw) }
        return out.toByteArray()
    }

    private fun gunzipBounded(compressed: ByteArray, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        var total = 0
        GZIPInputStream(ByteArrayInputStream(compressed)).use { gz ->
            while (true) {
                val read = gz.read(buffer)
                if (read <= 0) break
                total += read
                if (total > maxBytes) {
                    throw InvalidBackupFormatException("Decompressed backup exceeds safe size limit")
                }
                out.write(buffer, 0, read)
            }
        }
        return out.toByteArray()
    }
}
