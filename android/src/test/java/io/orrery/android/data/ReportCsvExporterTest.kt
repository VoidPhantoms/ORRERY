package io.orrery.android.data

import org.junit.Assert.assertTrue
import org.junit.Test

class ReportCsvExporterTest {
    @Test fun quotesCommasAndEmbeddedQuotes() {
        val csv = ReportCsvExporter.encode(listOf(listOf("Title","Author"), listOf("A title, with comma","A \"quoted\" author")))
        assertTrue(csv.contains("\"A title, with comma\""))
        assertTrue(csv.contains("\"A \"\"quoted\"\" author\""))
    }
    @Test fun neutralisesFormulasAfterWhitespaceAndControls() {
        val csv = ReportCsvExporter.encode(listOf(listOf("Title"), listOf("=HYPERLINK(\"https://example.invalid\")"), listOf("  +SUM(1,2)"), listOf("\t@SUM(1,2)"), listOf("\n-1+1")))
        assertTrue(csv.contains("\"'=HYPERLINK(\"\"https://example.invalid\"\")\""))
        assertTrue(csv.contains("\"'  +SUM(1,2)\""))
        assertTrue(csv.contains("\"'\t@SUM(1,2)\""))
        assertTrue(csv.contains("\"'\n-1+1\""))
    }
}
