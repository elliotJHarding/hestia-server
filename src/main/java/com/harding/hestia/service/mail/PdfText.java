package com.harding.hestia.service.mail;

import org.apache.commons.logging.LogFactory;
import org.apache.fontbox.FontBoxFont;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.RandomAccessRead;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The text of a PDF that came by email. The file is untrusted: a small one can expand until the memory is full, and
 * that stops the server. {@link PdfTextProcess} therefore reads it in its own Java process, with a memory limit, a
 * time limit and none of the server's secrets.
 */
final class PdfText {

    private static final String MAX_HEAP = "-Xmx192m";
    private static final Duration MAX_TIME = Duration.ofSeconds(20);
    /** The classes of the reader process, and one class of each library that it uses. */
    private static final String CLASS_PATH = Stream.of(PdfTextProcess.class, Loader.class, RandomAccessRead.class,
                    FontBoxFont.class, LogFactory.class)
            .map(PdfText::locationOf)
            .distinct()
            .collect(Collectors.joining(File.pathSeparator));

    private PdfText() {
    }

    /**
     * One PDF at a time, because each process uses memory of the server's container.
     *
     * @throws IllegalArgumentException if the PDF has a password, has no text, is damaged, or needs too much memory or time
     */
    static synchronized String of(byte[] pdf) {
        try {
            Path input = Files.createTempFile("attachment", ".pdf");
            Path output = Files.createTempFile("attachment", ".txt");
            try {
                Files.write(input, pdf);
                requireRead(exitCodeOf(input, output));
                String text = Files.readString(output);
                if (text.isEmpty()) {
                    throw new IllegalArgumentException("The PDF holds no text. It is probably a scan or a picture.");
                }
                return text;
            } finally {
                Files.deleteIfExists(input);
                Files.deleteIfExists(output);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Could not start the PDF reader", e);
        }
    }

    private static int exitCodeOf(Path input, Path output) throws IOException {
        ProcessBuilder builder = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                MAX_HEAP, "-XX:+UseSerialGC", "-XX:+ExitOnOutOfMemoryError", "-Djava.awt.headless=true",
                "-cp", CLASS_PATH, PdfTextProcess.class.getName())
                .redirectInput(input.toFile())
                .redirectOutput(output.toFile())
                .redirectError(ProcessBuilder.Redirect.DISCARD);
        builder.environment().clear();
        Process process = builder.start();
        try {
            return process.waitFor(MAX_TIME.toSeconds(), TimeUnit.SECONDS) ? process.exitValue() : PdfTextProcess.TOO_LARGE;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted during a PDF", e);
        } finally {
            process.destroyForcibly();
        }
    }

    private static void requireRead(int exitCode) {
        switch (exitCode) {
            case PdfTextProcess.READ -> { }
            case PdfTextProcess.HAS_PASSWORD -> throw new IllegalArgumentException("The PDF has a password, so Hestia cannot open it.");
            case PdfTextProcess.DAMAGED -> throw new IllegalArgumentException("The PDF is damaged, so Hestia cannot read it.");
            default -> throw new IllegalArgumentException("The PDF needs too much memory or time, so Hestia did not read it.");
        }
    }

    private static String locationOf(Class<?> type) {
        try {
            return Path.of(type.getProtectionDomain().getCodeSource().getLocation().toURI()).toString();
        } catch (URISyntaxException e) {
            throw new IllegalStateException("No location for " + type, e);
        }
    }
}
