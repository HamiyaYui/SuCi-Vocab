package com.suci.vocab.domain.importer

import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import javax.xml.parsers.DocumentBuilderFactory

object YoudaoXmlParser {

    fun parse(text: String): List<ImportedWordCandidate> {
        val clean = text.trim().removePrefix("\uFEFF")
        if (clean.isEmpty()) return emptyList()

        val factory = DocumentBuilderFactory.newInstance().apply {
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        }
        val doc = factory.newDocumentBuilder().parse(ByteArrayInputStream(clean.toByteArray(Charsets.UTF_8)))
        val items = doc.getElementsByTagName("item")
        val results = mutableListOf<ImportedWordCandidate>()

        for (i in 0 until items.length) {
            val el = items.item(i) as? Element ?: continue
            val word = el.firstTagText("word").trim()
            if (word.isEmpty()) continue
            val trans = el.firstTagText("trans").replace("\n", "；").trim()
            val phonetic = el.firstTagText("phonetic").trim()
            val pos = el.firstTagText("pos").trim()
            val exampleEn = el.firstTagText("example").trim()
            val exampleZh = el.firstTagText("example_zh").trim()

            results.add(
                ImportedWordCandidate(
                    word = word,
                    phonetic = phonetic,
                    partOfSpeech = pos,
                    meaning = trans,
                    exampleEn = exampleEn,
                    exampleZh = exampleZh
                )
            )
        }
        return results
    }

    private fun Element.firstTagText(tag: String): String {
        val nodes = getElementsByTagName(tag)
        return if (nodes.length > 0) nodes.item(0).textContent.orEmpty() else ""
    }
}
