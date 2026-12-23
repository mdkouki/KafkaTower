package com.lynra.kafkatower.ownership.service;

import java.util.List;
import java.util.stream.Collectors;

/** Minimal RFC 4180 writer. Cells that a spreadsheet would run as a formula are prefixed with an apostrophe. */
final class CsvWriter {

    private static final String FORMULA_STARTS = "=+-@\t\r";
    private static final String LINE_END = "\r\n";

    private final StringBuilder out = new StringBuilder();

    void row(List<?> cells) {
        out.append(cells.stream().map(CsvWriter::cell).collect(Collectors.joining(","))).append(LINE_END);
    }

    String text() {
        return out.toString();
    }

    private static String cell(Object value) {
        String text = value == null ? "" : value.toString();
        if (!text.isEmpty() && FORMULA_STARTS.indexOf(text.charAt(0)) >= 0) {
            text = "'" + text;
        }
        boolean needsQuotes = text.contains(",") || text.contains("\"") || text.contains("\n") || text.contains("\r");
        return needsQuotes ? "\"" + text.replace("\"", "\"\"") + "\"" : text;
    }
}
