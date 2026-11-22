package org.primftpd.shizuku

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeFalse
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.primftpd.filesystem.PositionedFileOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermission

class ShizukuFileIoTest {
    @Test
    fun largeFileReadLengthIsBoundedBeforeIntegerConversion() {
        val chunk = 64 * 1024
        for (size in listOf(Int.MAX_VALUE.toLong(), 1L shl 31, 3L shl 30, 5L shl 30)) {
            assertEquals(chunk, ShizukuFileIo.readChunkLength(size, 0, chunk))
            assertEquals(7, ShizukuFileIo.readChunkLength(size, size - 7, chunk))
            assertEquals(0, ShizukuFileIo.readChunkLength(size, size, chunk))
        }
    }

    @Test
    fun readsRequestedOffsetAndRecognizesRealEndOfFile() = withFile { file ->
        file.writeBytes(byteArrayOf(1, 2, 3, 4))
        assertArrayEquals(byteArrayOf(3, 4), ShizukuFileIo.read(file.path, 2, 64 * 1024))
        assertArrayEquals(byteArrayOf(), ShizukuFileIo.read(file.path, 4, 64 * 1024))
    }

    @Test(expected = IOException::class)
    fun missingFileReadFailsInsteadOfReportingEndOfFile() = withFile { file ->
        ShizukuFileIo.read(file.path, 0, 64 * 1024)
        Unit
    }

    @Test
    fun multiChunkOverwriteKeepsOffsetsAndUntouchedTail() = withFile { file ->
        val original = ByteArray(200 * 1024) { (it % 251).toByte() }
        val replacement = ByteArray(128 * 1024) { (it % 127).toByte() }
        file.writeBytes(original)
        output(file, 1).use { it.write(replacement) }
        val expected = original.copyOf()
        replacement.copyInto(expected, 1)
        assertArrayEquals(expected, file.readBytes())
    }

    @Test
    fun positionalWriteAtZeroDoesNotImplicitlyTruncate() = withFile { file ->
        file.writeBytes(byteArrayOf(1, 2, 3, 4))
        output(file, 0).use { it.write(byteArrayOf(9, 8)) }
        assertArrayEquals(byteArrayOf(9, 8, 3, 4), file.readBytes())
    }

    @Test
    fun immediateFlushAndExplicitFlushKeepPosition() = withFile { file ->
        file.writeBytes(ByteArray(12))
        output(file, 2, true).use { stream ->
            stream.write(7)
            stream.write(byteArrayOf(8, 9))
        }
        output(file, 5).use { stream ->
            stream.write(10)
            stream.flush()
            stream.write(11)
        }
        assertArrayEquals(byteArrayOf(0, 0, 7, 8, 9, 10, 11, 0, 0, 0, 0, 0), file.readBytes())
    }

    @Test
    fun explicitTruncateCreatesEmptyFileAndClearsExistingFile() = withFile { file ->
        ShizukuFileIo.truncate(file.path)
        assertEquals(0L, file.length())
        file.writeBytes(byteArrayOf(1, 2, 3))
        ShizukuFileIo.truncate(file.path)
        assertEquals(0L, file.length())
    }

    @Test
    fun createPreservesExistingContentAndCreatesZeroByteFile() = withFile { file ->
        ShizukuFileIo.create(file.path)
        assertEquals(0L, file.length())
        file.writeBytes(byteArrayOf(1, 2, 3))
        ShizukuFileIo.create(file.path)
        assertArrayEquals(byteArrayOf(1, 2, 3), file.readBytes())
    }

    @Test
    fun appendWritesAtEndInsteadOfTheRequestedOffset() = withFile { file ->
        file.writeBytes(byteArrayOf(1, 2, 3))
        ShizukuFileIo.write(file.path, byteArrayOf(4, 5), 99, true)
        assertArrayEquals(byteArrayOf(1, 2, 3, 4, 5), file.readBytes())
    }

    @Test
    fun writeOperationsDoNotRequireReadPermission() = withFile { file ->
        file.writeBytes(byteArrayOf(1, 2, 3))
        val path = file.toPath()
        assumeTrue("Requires POSIX file permissions", Files.getFileStore(path).supportsFileAttributeView("posix"))
        val originalPermissions = Files.getPosixFilePermissions(path)
        try {
            Files.setPosixFilePermissions(path, setOf(PosixFilePermission.OWNER_WRITE))
            assumeFalse("Requires a user without read permission", Files.isReadable(path))
            ShizukuFileIo.create(file.path)
            ShizukuFileIo.write(file.path, byteArrayOf(9), 1, false)
            ShizukuFileIo.write(file.path, byteArrayOf(8), 0, true)
            ShizukuFileIo.truncate(file.path)
            ShizukuFileIo.write(file.path, byteArrayOf(7), 0, false)
        } finally {
            Files.setPosixFilePermissions(path, originalPermissions)
        }
        assertArrayEquals(byteArrayOf(7), file.readBytes())
    }

    @Test(expected = IOException::class)
    fun writeFailureReachesStreamCaller() {
        PositionedFileOutputStream(0, false) { _, _ -> throw IOException("Disconnected") }
            .use { it.write(byteArrayOf(1, 2, 3)) }
    }

    private fun output(file: File, offset: Long, immediate: Boolean = false) =
        PositionedFileOutputStream(offset, immediate) { bytes, position ->
            ShizukuFileIo.write(file.path, bytes, position, false)
        }

    private fun withFile(block: (File) -> Unit) {
        val directory = Files.createTempDirectory("shizuku-file-io").toFile()
        try {
            block(File(directory, "transfer.bin"))
        } finally {
            directory.deleteRecursively()
        }
    }
}
