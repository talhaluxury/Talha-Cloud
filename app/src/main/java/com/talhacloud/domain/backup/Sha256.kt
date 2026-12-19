package com.talhacloud.domain.backup

import java.io.InputStream
import java.security.MessageDigest

object Sha256 {
    private const val BUFFER = 64 * 1024

    /** Streams [input] through SHA-256 without loading the file into memory. Does not close the stream. */
    fun digest(input: InputStream, onBlock: () -> Unit = {}): HashResult {
        val md = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(BUFFER)
        var total = 0L
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            onBlock()
            md.update(buffer, 0, n)
            total += n
        }
        return HashResult(hex(md.digest()), total)
    }

    fun ofBytes(bytes: ByteArray): String = hex(MessageDigest.getInstance("SHA-256").digest(bytes))

    fun hex(bytes: ByteArray): String {
        val chars = "0123456789abcdef"
        val out = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            out.append(chars[v ushr 4]).append(chars[v and 0x0F])
        }
        return out.toString()
    }
}
