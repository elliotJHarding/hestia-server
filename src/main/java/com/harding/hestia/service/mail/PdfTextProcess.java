package com.harding.hestia.service.mail;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.MemoryUsageSetting;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.text.PDFTextStripper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** The process that {@link PdfText} starts: a PDF comes in on standard input, and its text goes out on standard output. */
final class PdfTextProcess {

    static final int READ = 0;
    static final int HAS_PASSWORD = 10;
    static final int DAMAGED = 11;
    static final int TOO_LARGE = 12;

    static final int MAX_PAGES = 40;
    static final int MAX_CHARACTERS = 30_000;
    private static final long MAX_MEMORY_BYTES = 32L * 1024 * 1024;
    private static final long MAX_STORAGE_BYTES = 256L * 1024 * 1024;

    private PdfTextProcess() {
    }

    public static void main(String[] args) {
        System.exit(read());
    }

    private static int read() {
        try (PDDocument document = Loader.loadPDF(System.in.readAllBytes(), "", null, null,
                MemoryUsageSetting.setupMixed(MAX_MEMORY_BYTES, MAX_STORAGE_BYTES).streamCache)) {
            System.out.write(textOf(document).getBytes(StandardCharsets.UTF_8));
            System.out.flush();
            return READ;
        } catch (InvalidPasswordException e) {
            return HAS_PASSWORD;
        } catch (IOException | RuntimeException e) {
            // PDFBox also throws unchecked exceptions for a malformed file.
            return DAMAGED;
        }
    }

    private static String textOf(PDDocument document) throws IOException {
        PDFTextStripper stripper = new PDFTextStripper();
        stripper.setSortByPosition(true);
        stripper.setEndPage(MAX_PAGES);
        String text = stripper.getText(document).strip();
        if (text.length() > MAX_CHARACTERS) {
            return text.substring(0, MAX_CHARACTERS) + "\n[The rest of the document is cut.]";
        }
        int pages = document.getNumberOfPages();
        return pages > MAX_PAGES && !text.isEmpty()
                ? text + "\n[Only the first %d of %d pages.]".formatted(MAX_PAGES, pages)
                : text;
    }
}
