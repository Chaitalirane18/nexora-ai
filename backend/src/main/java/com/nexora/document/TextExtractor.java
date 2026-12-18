package com.nexora.document;

import com.nexora.common.ApiException;
import com.nexora.common.AppProps;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import lombok.RequiredArgsConstructor;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;

/** Validates uploads by content (not just extension) and extracts their text, using Tesseract for scans. */
@Component
@RequiredArgsConstructor
public class TextExtractor {
    public record FileType(String extension, String contentType) {}
    public record Extracted(String text, String note) {}

    private static final int MAX_OCR_PAGES = 10;
    private final AppProps props;

    public static FileType detect(String filename, byte[] data) {
        String name = filename.toLowerCase(Locale.ROOT);
        if (data.length == 0) throw ApiException.bad("The file is empty");
        if (name.endsWith(".pdf") && starts(data, '%', 'P', 'D', 'F')) return new FileType("pdf", "application/pdf");
        if (name.endsWith(".png") && starts(data, 0x89, 'P', 'N', 'G')) return new FileType("png", "image/png");
        if ((name.endsWith(".jpg") || name.endsWith(".jpeg")) && starts(data, 0xFF, 0xD8, 0xFF)) return new FileType("jpg", "image/jpeg");
        if ((name.endsWith(".csv") || name.endsWith(".txt")) && looksLikeText(data))
            return name.endsWith(".csv") ? new FileType("csv", "text/csv") : new FileType("txt", "text/plain");
        throw ApiException.bad("Unsupported file. Upload a PDF, PNG, JPG, CSV or TXT file whose content matches its extension.");
    }

    private static boolean starts(byte[] data, int... magic) {
        if (data.length < magic.length) return false;
        for (int i = 0; i < magic.length; i++) if ((data[i] & 0xFF) != magic[i]) return false;
        return true;
    }

    private static boolean looksLikeText(byte[] data) {
        for (int i = 0; i < Math.min(data.length, 8192); i++) if (data[i] == 0) return false;
        return true;
    }

    public Extracted extract(FileType type, byte[] data) throws IOException {
        return switch (type.extension()) {
            case "csv", "txt" -> new Extracted(new String(data, StandardCharsets.UTF_8), null);
            case "pdf" -> pdf(data);
            default -> {
                Path tmp = Files.createTempFile("nexora-ocr-", "." + type.extension());
                try {
                    Files.write(tmp, data);
                    yield new Extracted(ocr(tmp.toFile()), "Text was read with OCR; check values carefully.");
                } finally {
                    Files.deleteIfExists(tmp);
                }
            }
        };
    }

    private Extracted pdf(byte[] data) throws IOException {
        try (PDDocument doc = Loader.loadPDF(data)) {
            String text = new PDFTextStripper().getText(doc);
            if (text.replaceAll("\\s", "").length() >= 40) return new Extracted(text, null);
            PDFRenderer renderer = new PDFRenderer(doc);
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < Math.min(doc.getNumberOfPages(), MAX_OCR_PAGES); i++) {
                BufferedImage page = renderer.renderImageWithDPI(i, 200);
                Path tmp = Files.createTempFile("nexora-ocr-", ".png");
                try {
                    ImageIO.write(page, "png", tmp.toFile());
                    out.append(ocr(tmp.toFile())).append('\n');
                } finally {
                    Files.deleteIfExists(tmp);
                }
            }
            return new Extracted(out.toString(), "Scanned PDF: text was read with OCR; check values carefully.");
        }
    }

    private String ocr(File image) throws IOException {
        Path outBase = Files.createTempFile("nexora-ocr-out-", "");
        Path result = Path.of(outBase + ".txt");
        try {
            Process p;
            try {
                p = new ProcessBuilder(props.tesseract(), image.getAbsolutePath(), outBase.toString())
                        .redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start();
            } catch (IOException e) {
                throw new IOException("OCR is not available on this server (Tesseract is not installed)");
            }
            if (!p.waitFor(60, TimeUnit.SECONDS)) {
                p.destroyForcibly();
                throw new IOException("OCR timed out");
            }
            if (p.exitValue() != 0) throw new IOException("OCR could not read this file");
            return Files.readString(result);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("OCR was interrupted");
        } finally {
            Files.deleteIfExists(outBase);
            Files.deleteIfExists(result);
        }
    }
}
