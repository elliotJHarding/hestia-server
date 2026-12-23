package com.harding.hestia.base;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

import java.io.ByteArrayOutputStream;
import java.io.IOException;

/** Small PDF files for tests. */
public final class TestPdfs {

    private TestPdfs() {
    }

    /** A PDF with one page for each text. */
    public static byte[] withText(String... pages) throws IOException {
        try (PDDocument document = documentOf(pages)) {
            return bytesOf(document);
        }
    }

    public static byte[] withPassword(String password, String text) throws IOException {
        try (PDDocument document = documentOf(text)) {
            document.protect(new StandardProtectionPolicy("owner-" + password, password, new AccessPermission()));
            return bytesOf(document);
        }
    }

    /** One page that shows the same text many times. The file stays small, because the content is compressed. */
    public static byte[] withRepeatedText(String text, int times) throws IOException {
        try (PDDocument document = new PDDocument()) {
            PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.beginText();
                content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                for (int i = 0; i < times; i++) {
                    content.showText(text);
                }
                content.endText();
            }
            return bytesOf(document);
        }
    }

    private static PDDocument documentOf(String... pages) throws IOException {
        PDDocument document = new PDDocument();
        for (String text : pages) {
            PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.beginText();
                content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                content.newLineAtOffset(50, 700);
                content.showText(text);
                content.endText();
            }
        }
        return document;
    }

    private static byte[] bytesOf(PDDocument document) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        document.save(out);
        return out.toByteArray();
    }
}
