package com.nexora.common;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts.FontName;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

public final class Exporter {
    private Exporter() {}

    public static ResponseEntity<byte[]> file(byte[] bytes, String filename, MediaType type) {
        return ResponseEntity.ok().contentType(type)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(filename).build().toString())
                .body(bytes);
    }

    public static ResponseEntity<byte[]> csv(String name, List<String> headers, List<? extends List<?>> rows) {
        StringWriter out = new StringWriter();
        try (CSVPrinter p = new CSVPrinter(out, CSVFormat.DEFAULT)) {
            p.printRecord(headers);
            for (List<?> row : rows) p.printRecord(row.stream().map(Exporter::safeCell).toList());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return file(out.toString().getBytes(StandardCharsets.UTF_8), name + ".csv", new MediaType("text", "csv", StandardCharsets.UTF_8));
    }

    /** Neutralises spreadsheet formula injection in user-controlled text. */
    static Object safeCell(Object v) {
        if (v instanceof String s && !s.isEmpty() && "=+-@\t\r".indexOf(s.charAt(0)) >= 0) return "'" + s;
        return v;
    }

    public static ResponseEntity<byte[]> pdf(String name, String title, List<String> headers, List<? extends List<?>> rows) {
        return file(pdfBytes(title, List.of(), headers, rows, List.of()), name + ".pdf", MediaType.APPLICATION_PDF);
    }

    public static byte[] pdfBytes(String title, List<String> intro, List<String> headers, List<? extends List<?>> rows, List<String> footer) {
        PDFont regular = new PDType1Font(FontName.HELVETICA), bold = new PDType1Font(FontName.HELVETICA_BOLD);
        PDRectangle size = new PDRectangle(PDRectangle.A4.getHeight(), PDRectangle.A4.getWidth());
        float margin = 40, colW = (size.getWidth() - 2 * margin) / Math.max(1, headers.size());
        int maxChars = Math.max(4, (int) (colW / 4.4));
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Page pg = new Page(doc, size);
            pg.text(bold, 15, margin, title);
            pg.y -= 24;
            for (String line : intro) { pg.text(regular, 9, margin, line); pg.y -= 13; }
            pg.y -= 6;
            for (int i = 0; i < headers.size(); i++) pg.text(bold, 8, margin + i * colW, clip(headers.get(i), maxChars));
            pg.y -= 15;
            for (List<?> row : rows) {
                if (pg.y < margin + 20) { pg.close(); pg = new Page(doc, size); }
                for (int i = 0; i < row.size(); i++) pg.text(regular, 8, margin + i * colW, clip(row.get(i) == null ? "" : row.get(i).toString(), maxChars));
                pg.y -= 13;
            }
            pg.y -= 10;
            for (String line : footer) {
                if (pg.y < margin) { pg.close(); pg = new Page(doc, size); }
                pg.text(bold, 10, margin, line);
                pg.y -= 15;
            }
            pg.close();
            doc.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String clip(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max - 2) + "..";
    }

    private static final class Page {
        final PDPageContentStream cs;
        float y;

        Page(PDDocument doc, PDRectangle size) throws IOException {
            PDPage p = new PDPage(size);
            doc.addPage(p);
            cs = new PDPageContentStream(doc, p);
            y = size.getHeight() - 50;
        }

        void text(PDFont font, float fontSize, float x, String s) throws IOException {
            cs.beginText();
            cs.setFont(font, fontSize);
            cs.newLineAtOffset(x, y);
            // Standard 14 fonts only encode Latin-1.
            cs.showText(s.replaceAll("[^\\x20-\\x7E\\u00A0-\\u00FF]", "?"));
            cs.endText();
        }

        void close() throws IOException { cs.close(); }
    }
}
