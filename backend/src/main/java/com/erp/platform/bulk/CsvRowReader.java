package com.erp.platform.bulk;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads an uploaded CSV into the same {@link XlsxRowReader.ParsedSheet} shape as an XLSX (G-52), so
 * every import accepts a CSV exported from another accounting package. RFC 4180 quoting (double
 * quotes, doubled to escape, commas and line breaks inside quotes); a comma or semicolon delimiter is
 * picked from the header line; a UTF-8 BOM is ignored; a leading "* " required-marker is stripped
 * from headers exactly as for XLSX. Capped at {@link XlsxRowReader#MAX_ROWS} data rows.
 */
final class CsvRowReader {

    private CsvRowReader() {
    }

    static XlsxRowReader.ParsedSheet readSheet(InputStream in) {
        String text;
        try {
            text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalArgumentException("The file could not be read.");
        }
        if (text.startsWith("\uFEFF")) {
            text = text.substring(1);
        }
        char delimiter = pickDelimiter(text);
        List<List<String>> records = parse(text, delimiter);
        if (records.isEmpty()) {
            throw new IllegalArgumentException("The uploaded file has no header row.");
        }
        List<String> headers = new ArrayList<>();
        for (String h : records.get(0)) {
            String t = h.trim();
            if (t.startsWith("*")) {
                t = t.substring(1).trim();
            }
            headers.add(t);
        }
        List<ImportRow> rows = new ArrayList<>();
        for (int r = 1; r < records.size(); r++) {
            List<String> rec = records.get(r);
            Map<String, String> cells = new LinkedHashMap<>();
            boolean anyValue = false;
            for (int c = 0; c < headers.size(); c++) {
                if (headers.get(c).isBlank()) {
                    continue;
                }
                String v = c < rec.size() ? rec.get(c).trim() : "";
                if (!v.isEmpty()) {
                    anyValue = true;
                }
                cells.put(headers.get(c), v);
            }
            if (!anyValue) {
                continue;
            }
            rows.add(new ImportRow(r + 1, cells));
            if (rows.size() > XlsxRowReader.MAX_ROWS) {
                throw new IllegalArgumentException("The file has more than " + XlsxRowReader.MAX_ROWS
                        + " rows. Split it into smaller files.");
            }
        }
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("The file has no data rows to import.");
        }
        return new XlsxRowReader.ParsedSheet(headers, rows);
    }

    private static char pickDelimiter(String text) {
        int end = text.indexOf('\n');
        String first = end < 0 ? text : text.substring(0, end);
        long commas = first.chars().filter(ch -> ch == ',').count();
        long semis = first.chars().filter(ch -> ch == ';').count();
        return semis > commas ? ';' : ',';
    }

    /** Split into records of fields, honouring quotes. Line numbers = record index + 1. */
    static List<List<String>> parse(String text, char delimiter) {
        List<List<String>> records = new ArrayList<>();
        List<String> current = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false;
        int i = 0;
        int n = text.length();
        while (i < n) {
            char ch = text.charAt(i);
            if (quoted) {
                if (ch == '"') {
                    if (i + 1 < n && text.charAt(i + 1) == '"') {
                        field.append('"');
                        i += 2;
                        continue;
                    }
                    quoted = false;
                } else {
                    field.append(ch);
                }
                i++;
                continue;
            }
            if (ch == '"' && field.length() == 0) {
                quoted = true;
            } else if (ch == delimiter) {
                current.add(field.toString());
                field.setLength(0);
            } else if (ch == '\r') {
                // swallowed; the \n ends the record
            } else if (ch == '\n') {
                current.add(field.toString());
                field.setLength(0);
                records.add(current);
                current = new ArrayList<>();
            } else {
                field.append(ch);
            }
            i++;
        }
        if (field.length() > 0 || !current.isEmpty()) {
            current.add(field.toString());
            records.add(current);
        }
        return records;
    }
}
