package com.harding.hestia.service.chat;

import java.text.BreakIterator;
import java.util.Locale;
import java.util.stream.Collectors;

/** The start of an agent's Markdown reply as plain text, for a notification. */
final class ReplyPreview {

    /** A first sentence that is shorter, like "Yes.", says too little alone, so the next one joins it. */
    private static final int MIN_LENGTH = 25;

    private static final String OPEN_THE_CHAT = "Open the chat to read it.";

    private ReplyPreview() {
    }

    /** The first sentence, without formatting or links. */
    static String of(String markdown, int maxLength) {
        String text = markdown.lines()
                .map(String::strip)
                .filter(line -> !isLayout(line))
                .map(ReplyPreview::plain)
                .filter(line -> !line.isEmpty())
                .collect(Collectors.joining(" "));
        return text.isEmpty() ? OPEN_THE_CHAT : cut(firstSentence(text), maxLength);
    }

    /** One line, at most maxLength characters. */
    static String cut(String text, int maxLength) {
        String line = text.strip().replaceAll("\\s+", " ");
        return line.length() <= maxLength ? line : line.substring(0, maxLength - 1).strip() + "…";
    }

    /** Headings, tables, rules and code fences do not read as a sentence. */
    private static boolean isLayout(String line) {
        return line.matches("#{1,6}\\s.*|\\|.*|```.*|[-*_]{3,}");
    }

    private static String plain(String line) {
        boolean listItem = line.matches("([-*+]|\\d+[.)])\\s+.*");
        String plain = line
                .replaceFirst("^>\\s*", "")
                .replaceFirst("^([-*+]|\\d+[.)])\\s+", "")
                .replaceAll("!?\\[([^\\]]*)]\\([^)]*\\)", "$1")
                .replaceAll("<?https?://[^\\s>]+>?", "")
                .replaceAll("[*`]|~~|(?<!\\w)_+|_+(?!\\w)", "")
                .strip();
        return listItem && plain.matches(".*[\\p{L}\\p{N}]") ? plain + "." : plain;
    }

    private static String firstSentence(String text) {
        BreakIterator sentences = BreakIterator.getSentenceInstance(Locale.UK);
        sentences.setText(text);
        int end = sentences.next();
        while (end < MIN_LENGTH && end < text.length()) {
            end = sentences.next();
        }
        return text.substring(0, end).strip();
    }
}
