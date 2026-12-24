package com.harding.hestia.service.mail;

import java.util.regex.Pattern;

/** The text of a message body, for the reader agent: HTML made plain, and long bodies cut. */
public final class MailText {

    static final int MAX_CHARACTERS = 30_000;

    private static final Pattern HIDDEN = Pattern.compile("(?is)<(style|script|head)[^>]*>.*?</\\1>");
    private static final Pattern LINE_BREAK = Pattern.compile("(?i)<br\\s*/?>|</(p|div|tr|li|h[1-6])>");
    private static final Pattern TAG = Pattern.compile("<[^>]+>");
    private static final Pattern SPACES = Pattern.compile("[ \\t\\x0B\\f\\u00A0]+");
    private static final Pattern LINE_ENDS = Pattern.compile("\\s*\\n\\s*");

    private MailText() {
    }

    public static String of(String text) {
        return text.length() <= MAX_CHARACTERS ? text : text.substring(0, MAX_CHARACTERS) + "\n[The rest of the message is cut.]";
    }

    public static String fromHtml(String html) {
        String text = HIDDEN.matcher(html).replaceAll("");
        text = LINE_BREAK.matcher(text).replaceAll("\n");
        text = TAG.matcher(text).replaceAll("");
        text = text.replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">")
                .replace("&quot;", "\"").replace("&#39;", "'").replace("&pound;", "£").replace("&amp;", "&");
        text = SPACES.matcher(text).replaceAll(" ");
        return LINE_ENDS.matcher(text).replaceAll("\n").strip();
    }
}
