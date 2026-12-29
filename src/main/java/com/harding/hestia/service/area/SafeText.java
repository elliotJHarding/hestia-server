package com.harding.hestia.service.area;

import java.util.regex.Pattern;
import java.util.stream.Stream;

/** An email can reach what the agent writes for the members, so its words must not work as a phishing message. */
final class SafeText {

    private static final Pattern LINK = Pattern.compile("https?:|www\\.", Pattern.CASE_INSENSITIVE);
    private static final Pattern SECRET = Pattern.compile(
            "\\b(pass(word|code|phrase)|pin|cvv|(one-time|security|sort) code|(account|card) number)s?\\b",
            Pattern.CASE_INSENSITIVE);

    private SafeText() {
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
