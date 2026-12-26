package com.suci.vocab.domain.importer

import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

object CharsetDetector {
    data class DecodedText(val text: String, val charsetName: String)

    fun decode(bytes: ByteArray): DecodedText {
        if (bytes.isEmpty()) return DecodedText("", "UTF-8")

        // UTF-8 BOM
        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) {
            return DecodedText(String(bytes, 3, bytes.size - 3, Charsets.UTF_8), "UTF-8")
        }

        // UTF-16 LE BOM
        if (bytes.size >= 2 &&
            bytes[0] == 0xFF.toByte() &&
            bytes[1] == 0xFE.toByte()
        ) {
            return DecodedText(String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE), "UTF-16LE")
        }

        // UTF-16 BE BOM
        if (bytes.size >= 2 &&
            bytes[0] == 0xFE.toByte() &&
            bytes[1] == 0xFF.toByte()
        ) {
            return DecodedText(String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE), "UTF-16BE")
        }

        // Strict UTF-8 check
        val utf8Decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        try {
            val decoded = utf8Decoder.decode(ByteBuffer.wrap(bytes)).toString()
            return DecodedText(decoded, "UTF-8")
        } catch (_: Exception) {
            // Fall through to GB18030
        }

        // GB18030 covers GBK and GB2312 cleanly for Windows/Excel exported Chinese CSV/TXT files
        val gb18030 = runCatching { Charset.forName("GB18030") }.getOrElse { Charsets.ISO_8859_1 }
        return DecodedText(String(bytes, gb18030), gb18030.name())
    }
}
