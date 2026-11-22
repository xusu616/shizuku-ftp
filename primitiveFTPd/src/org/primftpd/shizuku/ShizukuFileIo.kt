package org.primftpd.shizuku

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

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
        RandomAccessFile(path, "rw").use { file ->
            file.seek(if (append) file.length() else offset)
            file.write(data)
        }
    }

    @JvmStatic
    @Throws(IOException::class)
    fun create(path: String) {
        prepareParent(path)
        RandomAccessFile(path, "rw").use { }
    }

    @JvmStatic
    @Throws(IOException::class)
    fun truncate(path: String) {
        prepareParent(path)
        RandomAccessFile(path, "rw").use { it.setLength(0) }
    }

    private fun prepareParent(path: String) {
        val parent = File(path).parentFile ?: return
        if (!parent.isDirectory && !parent.mkdirs() && !parent.isDirectory) {
            throw IOException("Cannot create parent directory: $parent")
        }
    }
}
