package com.ovsplay.app

import com.ovsplay.app.data.local.vault.atomicMoveFile
import com.ovsplay.app.data.local.vault.computeQuickSha256
import com.ovsplay.app.data.local.vault.copyAndVerifyFileStrict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.RandomAccessFile
import java.util.UUID

class PrivateVaultMigrationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun computeQuickSha256_hashesHeadAndTailChunksDeterministically() {
        val file = tempFolder.newFile("sample_3mb.bin")
        val size = 3 * 1024 * 1024L
        RandomAccessFile(file, "rw").use { raf ->
            raf.setLength(size)
            raf.seek(0L)
            raf.write(byteArrayOf(0x11, 0x22, 0x33, 0x44))
            raf.seek(size - 4)
            raf.write(byteArrayOf(0x55, 0x66, 0x77, 0x7F))
        }

        val hash1 = computeQuickSha256(file)
        val hash2 = computeQuickSha256(file)
        assertNotNull(hash1)
        assertEquals(64, hash1?.length)
        assertEquals(hash1, hash2)

        // Mutating tail byte within final 1 MB changes the quick hash.
        RandomAccessFile(file, "rw").use { raf ->
            raf.seek(size - 1)
            raf.write(byteArrayOf(0x01))
        }
        val mutatedTailHash = computeQuickSha256(file)
        assertNotEquals(hash1, mutatedTailHash)
    }

    @Test
    fun copyAndVerifyFileStrict_copiesToExtensionlessUuidAndRejectsMismatch() {
        val srcDir = tempFolder.newFolder("legacy_vault")
        val dstDir = tempFolder.newFolder(".vault")
        val srcFile = File(srcDir, "uuid_clip.mp4")
        val payload = ByteArray(128 * 1024) { idx -> (idx * 31).toByte() }
        srcFile.writeBytes(payload)

        val expectedHash = computeQuickSha256(srcFile)
        val uuidName = UUID.randomUUID().toString()
        val dstFile = File(dstDir, uuidName)

        assertTrue(copyAndVerifyFileStrict(srcFile, dstFile, expectedHash))
        assertTrue(dstFile.exists())
        assertEquals(srcFile.length(), dstFile.length())
        assertEquals(expectedHash, computeQuickSha256(dstFile))
        assertFalse(dstFile.name.contains("."))
        assertFalse(File(dstDir, "$uuidName.copy.tmp").exists())

        // Wrong expected hash must fail verification and must not overwrite destination.
        val bogusTarget = File(dstDir, UUID.randomUUID().toString())
        assertFalse(copyAndVerifyFileStrict(srcFile, bogusTarget, "0000deadbeef"))
        assertFalse(bogusTarget.exists())
    }

    @Test
    fun atomicMoveFile_movesSameVolumeFileAtomicallyAndCleansSource() {
        val srcDir = tempFolder.newFolder("movies")
        val dstDir = tempFolder.newFolder(".OVSPlayVault")
        val srcFile = File(srcDir, "4k_hdr_sample.mkv")
        val bytes = ByteArray(256 * 1024) { (it % 251).toByte() }
        srcFile.writeBytes(bytes)
        val srcHash = computeQuickSha256(srcFile)

        val destFile = File(dstDir, UUID.randomUUID().toString())
        assertTrue(atomicMoveFile(srcFile, destFile))
        assertFalse(srcFile.exists())
        assertTrue(destFile.exists())
        assertEquals(bytes.size.toLong(), destFile.length())
        assertEquals(srcHash, computeQuickSha256(destFile))
    }
}
