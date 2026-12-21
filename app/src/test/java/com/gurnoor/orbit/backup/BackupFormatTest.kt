package com.gurnoor.orbit.backup

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.security.SecureRandom

class BackupFormatTest {
    // Small chunks and few iterations keep the tests fast; the format is the same.
    private val chunk = 64
    private val iterations = 1_000
    private val salt = ByteArray(16) { it.toByte() }
    private val key = BackupFormat.deriveKey("correct horse".toCharArray(), salt, iterations)

    private fun data(n: Int) = ByteArray(n).also { SecureRandom().nextBytes(it) }

    private fun seal(plain: ByteArray, k: ByteArray = key): ByteArray = ByteArrayOutputStream().also {
        BackupFormat.encrypt(plain.inputStream(), it, k, salt, iterations, chunkSize = chunk)
    }.toByteArray()

    private fun open(sealed: ByteArray, passphrase: String = "correct horse"): ByteArray = ByteArrayOutputStream().also { out ->
        BackupFormat.decrypt(sealed.inputStream(), out) { h -> BackupFormat.deriveKey(passphrase.toCharArray(), h.salt, h.iterations) }
    }.toByteArray()

    private fun assertFails(kind: BackupException.Kind? = null, block: () -> Unit) {
        try { block(); fail("expected BackupException") } catch (e: BackupException) { if (kind != null) assertEquals(kind, e.kind) }
    }

    @Test fun roundTripAtEverySizeAroundAChunk() {
        for (n in listOf(0, 1, chunk - 1, chunk, chunk + 1, chunk * 3, chunk * 3 + 7)) {
            val plain = data(n)
            assertArrayEquals("size $n", plain, open(seal(plain)))
        }
    }

    @Test fun headerCarriesTheKdfParameters() {
        val h = BackupFormat.readHeader(seal(data(10)).inputStream())
        assertEquals(iterations, h.iterations); assertArrayEquals(salt, h.salt); assertEquals(chunk, h.chunkSize)
    }

    @Test fun twoFilesWithTheSameKeyUseDifferentNonces() {
        val p = data(100)
        val a = BackupFormat.readHeader(seal(p).inputStream()).noncePrefix
        val b = BackupFormat.readHeader(seal(p).inputStream()).noncePrefix
        assertTrue(!a.contentEquals(b))
    }

    @Test fun wrongPassphraseFails() {
        assertFails(BackupException.Kind.WRONG_KEY_OR_DAMAGED) { open(seal(data(500)), "wrong horse") }
    }

    @Test fun oneFlippedByteAnywhereFails() {
        val sealed = seal(data(chunk * 2 + 10))
        for (i in sealed.indices step 7) {
            val bad = sealed.copyOf(); bad[i] = (bad[i].toInt() xor 0x01).toByte()
            assertFails { open(bad) }
        }
    }

    @Test fun truncatedFilesFail() {
        val sealed = seal(data(chunk * 3 + 5))
        val full = chunk + 16
        val header = BackupFormat.HEADER_SIZE
        // Cut mid-chunk, at chunk boundaries (dropping the final chunk) and inside the header.
        for (cut in listOf(sealed.size - 1, header + full, header + full * 2, header + full * 3, header + 3, 10)) {
            assertFails { open(sealed.copyOf(cut)) }
        }
        assertFails(BackupException.Kind.TRUNCATED) { open(sealed.copyOf(header + full * 3)) }
    }

    @Test fun swappedChunksFail() {
        val sealed = seal(data(chunk * 3 + 5))
        val h = BackupFormat.HEADER_SIZE; val full = chunk + 16
        val swapped = sealed.copyOf()
        System.arraycopy(sealed, h + full, swapped, h, full)
        System.arraycopy(sealed, h, swapped, h + full, full)
        assertFails(BackupException.Kind.WRONG_KEY_OR_DAMAGED) { open(swapped) }
    }

    @Test fun extraBytesAfterTheFinalChunkFail() {
        assertFails { open(seal(data(10)) + byteArrayOf(1, 2, 3)) }
        assertFails { open(seal(data(chunk * 2)) + ByteArray(chunk + 16)) }
    }

    @Test fun notABackupIsRecognised() {
        assertFails(BackupException.Kind.NOT_A_BACKUP) { open("PK\u0003\u0004 just a zip file, not a backup at all".toByteArray()) }
        assertFails(BackupException.Kind.NOT_A_BACKUP) { open(ByteArray(3)) }
    }

    @Test fun productionIterationsAreAtLeast600k() {
        assertTrue(BackupFormat.MIN_ITERATIONS >= 600_000)
        assertEquals(1 shl 20, BackupFormat.CHUNK_SIZE)
    }
}
