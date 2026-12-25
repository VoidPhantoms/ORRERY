package io.orrery.service;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public final class CsvExporter {
    private CsvExporter() {}

    public static void write(Path destination, List<String[]> rows) throws IOException {
        try (BufferedWriter writer = Files.newBufferedWriter(destination, StandardCharsets.UTF_8)) {
            writer.write('\ufeff');
            for (String[] row : rows) {
                for (int i = 0; i < row.length; i++) {
                    if (i > 0) {
                        writer.write(',');
                    }
                    String field = row[i] == null ? "" : row[i];
                    if (isFormulaLike(field)) {
                        field = "'" + field;
                    }
                    writer.write('"');
                    writer.write(field.replace("\"", "\"\""));
                    writer.write('"');
                }
                writer.newLine();
            }
        }
    }
    private static boolean isFormulaLike(String value) {
        int index = 0;
        while (index < value.length()) {
            char current = value.charAt(index);
            if (!Character.isWhitespace(current) && !Character.isISOControl(current)) break;
            index++;
        }
        return index < value.length() && "=+-@".indexOf(value.charAt(index)) >= 0;
    }
}
