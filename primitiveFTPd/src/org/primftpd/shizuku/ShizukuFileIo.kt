package org.primftpd.shizuku

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Paths
import java.nio.file.StandardOpenOption

object ShizukuFileIo {
    @JvmStatic
    fun readChunkLength(fileSize: Long, offset: Long, requestedLength: Int): Int {
        require(fileSize >= 0 && offset >= 0 && requestedLength > 0)
        if (offset >= fileSize) return 0
        return minOf(requestedLength.toLong(), fileSize - offset).toInt()
    }

    @JvmStatic
    @Throws(IOException::class)
    fun read(path: String, offset: Long, requestedLength: Int): ByteArray {
        RandomAccessFile(path, "r").use { file ->
            val size = readChunkLength(file.length(), offset, requestedLength)
            if (size == 0) return ByteArray(0)
            file.seek(offset)
            val buffer = ByteArray(size)
            val count = file.read(buffer)
            return when {
                count < 0 -> ByteArray(0)
                count == size -> buffer
                else -> buffer.copyOf(count)
            }
        }
    }

    @JvmStatic
    @Throws(IOException::class)
    fun write(path: String, data: ByteArray, offset: Long, append: Boolean) {
        require(offset >= 0)
        prepareParent(path)
        val options = if (append) {
            arrayOf(StandardOpenOption.WRITE, StandardOpenOption.CREATE, StandardOpenOption.APPEND)
        } else {
            arrayOf(StandardOpenOption.WRITE, StandardOpenOption.CREATE)
        }
        FileChannel.open(Paths.get(path), *options).use { channel ->
            if (!append) channel.position(offset)
            val buffer = ByteBuffer.wrap(data)
            while (buffer.hasRemaining()) channel.write(buffer)
        }
    }

    @JvmStatic
    @Throws(IOException::class)
    fun create(path: String) {
        prepareParent(path)
        FileChannel.open(Paths.get(path), StandardOpenOption.WRITE, StandardOpenOption.CREATE).use { }
    }

    @JvmStatic
    @Throws(IOException::class)
    fun truncate(path: String) {
        prepareParent(path)
        FileChannel.open(
            Paths.get(path),
            StandardOpenOption.WRITE,
            StandardOpenOption.CREATE,
            StandardOpenOption.TRUNCATE_EXISTING,
        ).use { }
    }

    private fun prepareParent(path: String) {
        val parent = File(path).parentFile ?: return
        if (!parent.isDirectory && !parent.mkdirs() && !parent.isDirectory) {
            throw IOException("Cannot create parent directory: $parent")
        }
    }
}
