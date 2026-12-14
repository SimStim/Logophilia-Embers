package eu.logophilia.embers.data.xlsx

/**
 * A worksheet viewed as a header row plus data rows. Columns are always looked
 * up by header text, never by position, because KDP adds/removes columns.
 */
class SheetTable private constructor(
    val headers: Map<String, Int>,
    val dataRows: List<List<String>>,
) {
    fun text(row: List<String>, header: String): String? {
        val index = headers[header] ?: return null
        val value = row.getOrNull(index)?.trim().orEmpty()
        return value.takeUnless { it.isEmpty() || it.equals("N/A", ignoreCase = true) }
    }

    fun number(row: List<String>, header: String): Double? {
        val value = text(row, header) ?: return null
        return value.replace(",", "").toDoubleOrNull()
    }

    fun requiredText(row: List<String>, header: String): String? =
        text(row, header)?.takeIf { it.isNotEmpty() }

    companion object {
        fun from(rawRows: List<List<String>>): SheetTable {
            val headerIndex = rawRows.indexOfFirst { row -> row.any { it.isNotBlank() } }
            if (headerIndex < 0) return SheetTable(emptyMap(), emptyList())

            val headers = LinkedHashMap<String, Int>()
            rawRows[headerIndex].forEachIndexed { index, header ->
                val name = header.trim()
                if (name.isNotEmpty()) headers.putIfAbsent(name, index)
            }

            val data = rawRows.drop(headerIndex + 1)
                .filter { row -> row.any { it.isNotBlank() } }
            return SheetTable(headers, data)
        }
    }
}
