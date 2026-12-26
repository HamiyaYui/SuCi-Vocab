package com.suci.vocab.domain.importer

import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

object XlsxVocabParser {

    fun parse(bytes: ByteArray): Pair<TabularPreview, List<String>> {
        val warnings = mutableListOf<String>()
        var sharedStringsXml: ByteArray? = null
        var firstSheetXml: ByteArray? = null
        var firstSheetName: String? = null

        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                val name = entry.name.replace('\\', '/')
                when {
                    name.equals("xl/sharedStrings.xml", ignoreCase = true) -> {
                        sharedStringsXml = zis.readBytes()
                    }
                    name.equals("xl/worksheets/sheet1.xml", ignoreCase = true) -> {
                        firstSheetXml = zis.readBytes()
                        firstSheetName = name
                    }
                    firstSheetXml == null && name.startsWith("xl/worksheets/sheet", ignoreCase = true) && name.endsWith(".xml", ignoreCase = true) -> {
                        firstSheetXml = zis.readBytes()
                        firstSheetName = name
                    }
                }
                zis.closeEntry()
            }
        }

        val sheetBytes = firstSheetXml
            ?: return TabularPreview(emptyList(), emptyList(), ColumnMapping()) to listOf("未在 .xlsx 文件中找到工作表数据")

        val sharedStrings = sharedStringsXml?.let { parseSharedStrings(it) }.orEmpty()
        val rows = parseWorksheet(sheetBytes, sharedStrings)

        if (rows.isEmpty()) {
            warnings.add("工作表 ${firstSheetName.orEmpty()} 中未读取到有效数据行")
        }
        return CsvTsvParser.buildTabularPreview(rows) to warnings
    }

    private fun parseSharedStrings(xmlBytes: ByteArray): List<String> {
        val factory = safeDocumentBuilderFactory()
        val doc = factory.newDocumentBuilder().parse(ByteArrayInputStream(xmlBytes))
        val siNodes = doc.getElementsByTagName("si")
        val list = ArrayList<String>(siNodes.length)
        for (i in 0 until siNodes.length) {
            val si = siNodes.item(i) as? Element ?: continue
            val tNodes = si.getElementsByTagName("t")
            val sb = StringBuilder()
            for (j in 0 until tNodes.length) {
                sb.append(tNodes.item(j).textContent.orEmpty())
            }
            list.add(sb.toString())
        }
        return list
    }

    private fun parseWorksheet(xmlBytes: ByteArray, sharedStrings: List<String>): List<List<String>> {
        val factory = safeDocumentBuilderFactory()
        val doc = factory.newDocumentBuilder().parse(ByteArrayInputStream(xmlBytes))
        val rowNodes = doc.getElementsByTagName("row")
        val parsedRows = mutableListOf<List<String>>()

        for (i in 0 until rowNodes.length) {
            val rowEl = rowNodes.item(i) as? Element ?: continue
            val cellsByIndex = sortedMapOf<Int, String>()
            var fallbackIndex = 0

            val children = rowEl.childNodes
            for (j in 0 until children.length) {
                val node = children.item(j)
                if (node.nodeType != Node.ELEMENT_NODE) continue
                val cellEl = node as Element
                if (cellEl.tagName != "c" && !cellEl.tagName.endsWith(":c")) continue

                val ref = cellEl.getAttribute("r")
                val colIndex = if (ref.isNotBlank()) columnRefToIndex(ref) else fallbackIndex
                fallbackIndex = colIndex + 1

                val type = cellEl.getAttribute("t")
                val cellValue = when (type) {
                    "s" -> {
                        val vText = childText(cellEl, "v")?.trim()
                        val idx = vText?.toIntOrNull()
                        if (idx != null && idx in sharedStrings.indices) sharedStrings[idx] else ""
                    }
                    "inlineStr" -> {
                        val tNodes = cellEl.getElementsByTagName("t")
                        val sb = StringBuilder()
                        for (k in 0 until tNodes.length) {
                            sb.append(tNodes.item(k).textContent.orEmpty())
                        }
                        sb.toString()
                    }
                    else -> childText(cellEl, "v").orEmpty()
                }.trim()

                cellsByIndex[colIndex] = cellValue
            }

            if (cellsByIndex.isNotEmpty()) {
                val maxIdx = cellsByIndex.lastKey()
                val rowList = MutableList(maxIdx + 1) { "" }
                cellsByIndex.forEach { (idx, value) -> rowList[idx] = value }
                if (rowList.any { it.isNotBlank() }) {
                    parsedRows.add(rowList)
                }
            }
        }
        return parsedRows
    }

    private fun childText(parent: Element, localName: String): String? {
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType == Node.ELEMENT_NODE) {
                val tag = (node as Element).tagName
                if (tag == localName || tag.endsWith(":$localName")) {
                    return node.textContent
                }
            }
        }
        return null
    }

    fun columnRefToIndex(cellRef: String): Int {
        var result = 0
        for (ch in cellRef) {
            if (ch in 'A'..'Z') {
                result = result * 26 + (ch - 'A' + 1)
            } else if (ch in 'a'..'z') {
                result = result * 26 + (ch - 'a' + 1)
            } else {
                break
            }
        }
        return (result - 1).coerceAtLeast(0)
    }

    private fun safeDocumentBuilderFactory(): DocumentBuilderFactory =
        DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        }
}
