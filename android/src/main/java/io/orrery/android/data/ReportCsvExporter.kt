package io.orrery.android.data

/** Spreadsheet-safe CSV: quote cells, double quotes, neutralise formula prefixes. */
object ReportCsvExporter {
    fun encode(rows: List<List<String>>): String = buildString {
        append('\uFEFF')
        rows.forEachIndexed { rowIndex, row ->
            if (rowIndex > 0) append("\r\n")
            row.forEachIndexed { columnIndex, value ->
                if (columnIndex > 0) append(',')
                append('"')
                val safe = if (isFormulaLike(value)) "'$value" else value
                append(safe.replace("\"", "\"\""))
                append('"')
            }
        }
        if (rows.isNotEmpty()) append("\r\n")
    }
    private fun isFormulaLike(value: String): Boolean {
        var index = 0
        while (index < value.length && (value[index].isWhitespace() || value[index].isISOControl())) index++
        return index < value.length && value[index] in setOf('=', '+', '-', '@')
    }
}
