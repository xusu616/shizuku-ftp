package org.primftpd.filesystem

import java.io.IOException
import java.io.OutputStream

internal class PositionedFileOutputStream(
    initialPosition: Long,
    private val flushRightAway: Boolean,
    private val writeChunk: (ByteArray, Long) -> Unit,
) : OutputStream() {
    private val buffer = ByteArray(64 * 1024)
    private var bufferedBytes = 0
    private var position = initialPosition
    private var closed = false

    init {
        require(initialPosition >= 0)
    }

    override fun write(value: Int) {
        ensureOpen()
        buffer[bufferedBytes++] = value.toByte()
        if (bufferedBytes == buffer.size || flushRightAway) flushBuffer()
    }

    override fun write(bytes: ByteArray, offset: Int, length: Int) {
        ensureOpen()
        if (offset < 0 || length < 0 || offset > bytes.size - length) {
            throw IndexOutOfBoundsException()
        }
        var remaining = length
        var sourcePosition = offset
        while (remaining > 0) {
            val count = minOf(remaining, buffer.size - bufferedBytes)
            bytes.copyInto(buffer, bufferedBytes, sourcePosition, sourcePosition + count)
            bufferedBytes += count
            sourcePosition += count
            remaining -= count
            if (bufferedBytes == buffer.size) flushBuffer()
        }
        if (flushRightAway) flushBuffer()
    }

    override fun flush() {
        ensureOpen()
        flushBuffer()
    }

    override fun close() {
        if (closed) return
        try {
            flushBuffer()
        } finally {
            closed = true
        }
    }

    private fun flushBuffer() {
        if (bufferedBytes == 0) return
        writeChunk(buffer.copyOf(bufferedBytes), position)
        position += bufferedBytes
        bufferedBytes = 0
    }

    private fun ensureOpen() {
        if (closed) throw IOException("Stream is closed")
    }
}
