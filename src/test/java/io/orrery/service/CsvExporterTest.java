package io.orrery.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CsvExporterTest {
    @TempDir Path directory;
    @Test void quotesAndNeutralisesSpreadsheetFormulae() throws Exception {
        Path output=directory.resolve("report.csv");
        CsvExporter.write(output,List.of(new String[]{"Title","Author"},new String[]{"=HYPERLINK(\"https://example.invalid\")","Ada, Lovelace"}));
        String csv=Files.readString(output);
        assertTrue(csv.contains("\"'=HYPERLINK(\"\"https://example.invalid\"\")\""));
        assertTrue(csv.contains("\"Ada, Lovelace\""));
    }
    @Test void neutralisesFormulaAfterLeadingWhitespaceAndControls() throws Exception {
        Path output=directory.resolve("safe.csv");
        CsvExporter.write(output,List.of(new String[]{"Title"},new String[]{" \t=1+1"},new String[]{"\n@SUM(1,2)"}));
        String csv=Files.readString(output);
        assertTrue(csv.contains("\"' \t=1+1\""));
        assertTrue(csv.contains("\"'\n@SUM(1,2)\""));
    }
}
