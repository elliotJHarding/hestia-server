package com.harding.hestia.service.area;

import java.util.regex.Pattern;
import java.util.stream.Stream;

/** An email can reach what the agent writes for the members, so its words must not work as a phishing message. */
public final class SafeText {

    private static final Pattern LINK = Pattern.compile("(https?:|www\\.)\\S*", Pattern.CASE_INSENSITIVE);
    private static final Pattern SECRET = Pattern.compile(
            "\\b(pass(word|code|phrase)|pin|cvv|(one-time|security|sort) code|(account|card) number)s?\\b",
            Pattern.CASE_INSENSITIVE);

    private SafeText() {
    }

    /** For text that leaves the app, where a link could work on a tap. */
    public static String withoutLinks(String text) {
        return LINK.matcher(text).replaceAll("").strip().replaceAll("\\s+", " ");
    }

    /** what names the text in the message, like "A question". */
    static void requireNoLink(String what, Stream<String> texts) {
        if (texts.anyMatch(text -> text != null && LINK.matcher(text).find())) {
            throw new IllegalArgumentException(what + " cannot hold a link.");
        }
    }

    static void requireNoSecret(String what, Stream<String> texts) {
        if (texts.anyMatch(text -> text != null && SECRET.matcher(text).find())) {
            throw new IllegalArgumentException(what + " cannot ask for a password, a code or bank details.");
        }
    }
}
