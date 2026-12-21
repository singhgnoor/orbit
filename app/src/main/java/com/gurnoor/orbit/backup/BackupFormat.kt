package com.gurnoor.orbit.backup

import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * The `.orbitbak` container (docs/notes/q-encrypted-backup.md). Pure JVM: no Android types,
 * so the round trip, tamper and truncation cases are unit tested, and `tools/open_backup.py`
 * reads the same bytes.
 */
object BackupFormat {
    val MAGIC = "ORBITBK1".toByteArray(Charsets.US_ASCII)
    const val VERSION = 1
    const val KDF_PBKDF2_SHA256 = 1
    const val MIN_ITERATIONS = 600_000
    const val CHUNK_SIZE = 1 shl 20
    const val HEADER_SIZE = 8 + 2 + 1 + 4 + 16 + 4 + 8
    private const val TAG_BYTES = 16

    class Header(val iterations: Int, val salt: ByteArray, val chunkSize: Int, val noncePrefix: ByteArray) {
        fun bytes(): ByteArray = ByteBuffer.allocate(HEADER_SIZE).apply {
            put(MAGIC); putShort(VERSION.toShort()); put(KDF_PBKDF2_SHA256.toByte()); putInt(iterations)
            put(salt); putInt(chunkSize); put(noncePrefix)
        }.array()

        companion object {
            fun parse(b: ByteArray): Header {
                if (b.size != HEADER_SIZE) throw BackupException(BackupException.Kind.NOT_A_BACKUP)
                val buf = ByteBuffer.wrap(b)
                val magic = ByteArray(8).also { buf.get(it) }
                if (!magic.contentEquals(MAGIC)) throw BackupException(BackupException.Kind.NOT_A_BACKUP)
                val version = buf.short.toInt()
                if (version != VERSION) throw BackupException(BackupException.Kind.NEWER_FORMAT)
                if (buf.get().toInt() != KDF_PBKDF2_SHA256) throw BackupException(BackupException.Kind.NEWER_FORMAT)
                val iterations = buf.int
                val salt = ByteArray(16).also { buf.get(it) }
                val chunk = buf.int
                val prefix = ByteArray(8).also { buf.get(it) }
                if (iterations < 1 || chunk !in 1..(64 shl 20)) throw BackupException(BackupException.Kind.DAMAGED)
                return Header(iterations, salt, chunk, prefix)
            }
        }
    }

    fun newSalt(random: SecureRandom = SecureRandom()): ByteArray = ByteArray(16).also(random::nextBytes)

    /** PBKDF2-HMAC-SHA256 → 32 bytes. Slow on purpose (≥ 600k iterations). */
    fun deriveKey(passphrase: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(passphrase, salt, iterations, 256)
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    /** Encrypts all of [input] into [output]. [key] is the 32-byte derived key for [salt]/[iterations]. */
    fun encrypt(
        input: InputStream, output: OutputStream, key: ByteArray, salt: ByteArray, iterations: Int,
        chunkSize: Int = CHUNK_SIZE, random: SecureRandom = SecureRandom(),
    ) {
        require(key.size == 32 && salt.size == 16)
        val header = Header(iterations, salt, chunkSize, ByteArray(8).also(random::nextBytes))
        val hb = header.bytes()
        output.write(hb)
        val sk = SecretKeySpec(key, "AES")
        var index = 0
        var current = readUpTo(input, chunkSize)
        while (true) {
            // A full chunk is never final: the final chunk is always shorter (possibly empty).
            val final = current.size < chunkSize
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, sk, GCMParameterSpec(TAG_BYTES * 8, nonce(header.noncePrefix, index)))
            cipher.updateAAD(aad(hb, index, final))
            output.write(cipher.doFinal(current))
            if (final) break
            index++
            current = readUpTo(input, chunkSize)
        }
        output.flush()
    }

    /** Reads only the header, e.g. to check whether a stored key's salt matches. */
    fun readHeader(input: InputStream): Header = Header.parse(readExactly(input, HEADER_SIZE))

    /**
     * Decrypts [input] into [output]. [keyFor] gets the parsed header and returns the 32-byte key.
     * Throws [BackupException] for a wrong key, damage, reordering or truncation.
     */
    fun decrypt(input: InputStream, output: OutputStream, keyFor: (Header) -> ByteArray) {
        val hb = try { readExactly(input, HEADER_SIZE) } catch (_: EOFException) { throw BackupException(BackupException.Kind.NOT_A_BACKUP) }
        val header = Header.parse(hb)
        val sk = SecretKeySpec(keyFor(header), "AES")
        val stored = header.chunkSize + TAG_BYTES
        var index = 0
        while (true) {
            val block = readUpTo(input, stored)
            val final = block.size < stored
            if (block.size < TAG_BYTES) throw BackupException(BackupException.Kind.TRUNCATED)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, sk, GCMParameterSpec(TAG_BYTES * 8, nonce(header.noncePrefix, index)))
            cipher.updateAAD(aad(hb, index, final))
            val plain = try {
                cipher.doFinal(block)
            } catch (_: AEADBadTagException) {
                // The first chunk can't tell a wrong passphrase from damage; later ones are damage.
                throw BackupException(if (index == 0) BackupException.Kind.WRONG_KEY_OR_DAMAGED else BackupException.Kind.DAMAGED)
            }
            output.write(plain)
            if (final) {
                if (input.read() != -1) throw BackupException(BackupException.Kind.DAMAGED)
                break
            }
            // A file cut at a chunk boundary ends after a full, non-final chunk: the next read
            // finds fewer than 16 bytes and reports TRUNCATED above.
            index++
        }
        output.flush()
    }

    fun decryptToBytes(data: ByteArray, key: ByteArray): ByteArray =
        ByteArrayOutputStream().also { decrypt(data.inputStream(), it) { key } }.toByteArray()

    private fun nonce(prefix: ByteArray, index: Int): ByteArray = ByteBuffer.allocate(12).put(prefix).putInt(index).array()

    private fun aad(header: ByteArray, index: Int, final: Boolean): ByteArray =
        ByteBuffer.allocate(header.size + 5).put(header).putInt(index).put(if (final) 1 else 0).array()

    private fun readUpTo(input: InputStream, n: Int): ByteArray {
        val buf = ByteArray(n)
        var off = 0
        while (off < n) {
            val r = input.read(buf, off, n - off)
            if (r < 0) break
            off += r
        }
        return if (off == n) buf else buf.copyOf(off)
    }

    private fun readExactly(input: InputStream, n: Int): ByteArray {
        val b = readUpTo(input, n)
        if (b.size != n) throw EOFException()
        return b
    }
}

class BackupException(val kind: Kind) : Exception(kind.name) {
    enum class Kind { NOT_A_BACKUP, NEWER_FORMAT, WRONG_KEY_OR_DAMAGED, DAMAGED, TRUNCATED, NOT_VERIFIED }
}
