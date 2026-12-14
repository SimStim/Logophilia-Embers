package eu.logophilia.embers.data.xlsx

import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler

/**
 * Minimal, dependency-free XLSX reader.
 *
 * KDP workbooks are Apache POI output with inline strings and plain-text dates,
 * so a full Excel library would be enormous overkill. We read the ZIP, map
 * sheet names through workbook.xml + rels, then stream each worksheet with SAX.
 */
class XlsxArchive private constructor(
    private val entries: Map<String, ByteArray>,
    private val sheetPaths: Map<String, String>,
) {
    private val rowCache = HashMap<String, List<List<String>>>()

    fun sheetNames(): List<String> = sheetPaths.keys.toList()

    fun hasSheet(name: String): Boolean = sheetPaths.containsKey(name)

    fun rows(sheetName: String): List<List<String>> {
        rowCache[sheetName]?.let { return it }
        val path = sheetPaths[sheetName] ?: return emptyList()
        val bytes = entries[path] ?: return emptyList()
        val shared = sharedStrings()
        val handler = SheetHandler(shared)
        parse(bytes, handler)
        return handler.rows.also { rowCache[sheetName] = it }
    }

    private fun sharedStrings(): List<String> {
        val bytes = entries["xl/sharedStrings.xml"] ?: return emptyList()
        val handler = SharedStringsHandler()
        parse(bytes, handler)
        return handler.items
    }

    companion object {
        private const val MAX_BYTES = 64L * 1024 * 1024

        fun open(input: InputStream): XlsxArchive {
            val entries = LinkedHashMap<String, ByteArray>()
            var total = 0L
            ZipInputStream(input.buffered()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (!entry.isDirectory) {
                        val bytes = zip.readBytes()
                        total += bytes.size
                        require(total <= MAX_BYTES) { "Workbook is larger than 64 MB" }
                        entries[entry.name.removePrefix("/")] = bytes
                    }
                    zip.closeEntry()
                }
            }
            val workbook = entries["xl/workbook.xml"]
                ?: error("Not an XLSX file: missing xl/workbook.xml")
            val rels = entries["xl/_rels/workbook.xml.rels"] ?: ByteArray(0)

            val sheetRefs = parseWorkbook(workbook)
            val relTargets = parseRels(rels)

            val sheetPaths = LinkedHashMap<String, String>()
            for ((name, relId) in sheetRefs) {
                val target = relTargets[relId] ?: continue
                sheetPaths[name] = normalizeTarget(target)
            }
            return XlsxArchive(entries, sheetPaths)
        }

        private fun normalizeTarget(target: String): String {
            val cleaned = target.removePrefix("/")
            return if (cleaned.startsWith("xl/")) cleaned else "xl/$cleaned"
        }

        private fun parseWorkbook(bytes: ByteArray): List<Pair<String, String>> {
            val handler = WorkbookHandler()
            parse(bytes, handler)
            return handler.sheets
        }

        private fun parseRels(bytes: ByteArray): Map<String, String> {
            if (bytes.isEmpty()) return emptyMap()
            val handler = RelsHandler()
            parse(bytes, handler)
            return handler.targets
        }

        private fun parse(bytes: ByteArray, handler: DefaultHandler) {
            val factory = SAXParserFactory.newInstance()
            runCatching {
                factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            }
            factory.newSAXParser().parse(ByteArrayInputStream(bytes), handler)
        }
    }

    private class WorkbookHandler : DefaultHandler() {
        val sheets = mutableListOf<Pair<String, String>>()

        override fun startElement(uri: String?, localName: String?, qName: String?, attrs: Attributes) {
            val element = localName?.ifEmpty { qName } ?: qName ?: return
            if (element != "sheet") return
            val name = attrs.getValue("name") ?: return
            val relId = attrs.getValue("r:id") ?: attrs.getValue("id") ?: return
            sheets += name to relId
        }
    }

    private class RelsHandler : DefaultHandler() {
        val targets = HashMap<String, String>()

        override fun startElement(uri: String?, localName: String?, qName: String?, attrs: Attributes) {
            val element = localName?.ifEmpty { qName } ?: qName ?: return
            if (element != "Relationship") return
            val id = attrs.getValue("Id") ?: return
            val target = attrs.getValue("Target") ?: return
            targets[id] = target
        }
    }

    private class SharedStringsHandler : DefaultHandler() {
        val items = mutableListOf<String>()
        private val text = StringBuilder()
        private var inItem = false
        private var inText = false
        private var inPhonetic = false

        override fun startElement(uri: String?, localName: String?, qName: String?, attrs: Attributes) {
            when (element(localName, qName)) {
                "si" -> {
                    inItem = true
                    text.clear()
                }
                "rPh" -> inPhonetic = true
                "t" -> inText = true
            }
        }

        override fun characters(ch: CharArray, start: Int, length: Int) {
            if (inItem && inText && !inPhonetic) text.append(ch, start, length)
        }

        override fun endElement(uri: String?, localName: String?, qName: String?) {
            when (element(localName, qName)) {
                "t" -> inText = false
                "rPh" -> inPhonetic = false
                "si" -> {
                    items += text.toString()
                    inItem = false
                }
            }
        }
    }

    private class SheetHandler(private val sharedStrings: List<String>) : DefaultHandler() {
        val rows = mutableListOf<List<String>>()

        private var row: MutableMap<Int, String>? = null
        private var nextColumn = 0
        private var cellType: String? = null
        private var cellRef: String? = null
        private var inValue = false
        private var inInlineText = false
        private val text = StringBuilder()

        override fun startElement(uri: String?, localName: String?, qName: String?, attrs: Attributes) {
            when (element(localName, qName)) {
                "row" -> {
                    row = LinkedHashMap()
                    nextColumn = 0
                }
                "c" -> {
                    cellType = attrs.getValue("t")
                    cellRef = attrs.getValue("r")
                    text.clear()
                }
                "v" -> inValue = true
                "t" -> inInlineText = true
            }
        }

        override fun characters(ch: CharArray, start: Int, length: Int) {
            if (inValue || inInlineText) text.append(ch, start, length)
        }

        override fun endElement(uri: String?, localName: String?, qName: String?) {
            when (element(localName, qName)) {
                "v" -> inValue = false
                "t" -> inInlineText = false
                "c" -> {
                    val raw = text.toString()
                    val value = when (cellType) {
                        "s" -> raw.trim().toIntOrNull()?.let { sharedStrings.getOrNull(it) } ?: ""
                        "b" -> if (raw.trim() == "1") "TRUE" else "FALSE"
                        else -> raw
                    }
                    val column = cellRef?.let { columnIndex(it) } ?: nextColumn
                    row?.set(column, value)
                    nextColumn = column + 1
                }
                "row" -> {
                    val cells = row
                    if (cells != null) {
                        val max = cells.keys.maxOrNull()
                        if (max != null && max >= 0) {
                            rows += (0..max).map { cells[it].orEmpty() }
                        }
                    }
                    row = null
                }
            }
        }

        private fun columnIndex(ref: String): Int {
            var index = 0
            for (char in ref) {
                if (char in 'A'..'Z') {
                    index = index * 26 + (char - 'A' + 1)
                } else {
                    break
                }
            }
            return index - 1
        }
    }
}

private fun element(localName: String?, qName: String?): String =
    (localName?.takeIf { it.isNotEmpty() } ?: qName ?: "").substringAfter(':')
