package com.rubikscan2.updater

import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

object Sha256Verifier {
    private val HEX_64 = Regex("\\b([a-fA-F0-9]{64})\\b")

    fun computeSha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(8192)
        FileInputStream(file).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun parseSha256File(content: String): String? =
        HEX_64.find(content)?.groupValues?.get(1)?.lowercase()

    fun verify(file: File, expectedHex: String): Boolean {
        val normalized = expectedHex.trim().lowercase()
        if (normalized.length != 64) return false
        return computeSha256Hex(file) == normalized
    }
}
