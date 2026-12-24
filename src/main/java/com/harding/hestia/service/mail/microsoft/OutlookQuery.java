package com.harding.hestia.service.mail.microsoft;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Turns a Gmail search query into Outlook's query language (KQL), so that the agent writes one query for every inbox.
 * A filter that only leaves out Gmail's own folders and tabs is dropped, because it has no equal in Outlook. Any other
 * filter that Outlook does not have is refused: without it, the agent would read a wrong result as a right one.
 */
final class OutlookQuery {

    /** Brackets, a quoted phrase, an operator before a bracket, or one word. The minus sign makes a term negative. */
    private static final Pattern TOKEN = Pattern.compile(
            "[(){}]|-?(?:[A-Za-z_]+:)?\"[^\"]*\"|-?[A-Za-z_]+:(?=[({])|-(?=[({])|[^\\s(){}]+");
    private static final Pattern OPERATOR = Pattern.compile("([A-Za-z_]+):(.*)", Pattern.DOTALL);
    private static final Pattern AGE = Pattern.compile("(\\d{1,4})([dmy])");
    private static final Pattern PLAIN_VALUE = Pattern.compile("[\\p{L}\\p{N}@._]+\\*?");
    private static final DateTimeFormatter GMAIL_DATE = DateTimeFormatter.ofPattern("yyyy/M/d");

    private static final Map<String, String> SAME_IN_OUTLOOK = Map.of(
            "from", "from", "to", "to", "cc", "cc", "bcc", "bcc", "subject", "subject", "filename", "attachment");
    private static final Set<String> ONLY_IN_GMAIL = Set.of("in", "is", "label", "category", "list", "deliveredto",
            "rfc822msgid", "size", "larger", "smaller", "has");
    private static final Set<String> EVERYWHERE = Set.of("inbox", "anywhere", "all");

    private final Deque<String> tokens;
    private final LocalDate today;

    private OutlookQuery(Deque<String> tokens, LocalDate today) {
        this.tokens = tokens;
        this.today = today;
    }

    /**
     * The KQL for a Gmail query. Empty when nothing narrows the search.
     *
     * @throws IllegalArgumentException if Outlook has no equal for a filter
     */
    static String fromGmail(String query, LocalDate today) {
        Deque<String> tokens = TOKEN.matcher(query).results().map(MatchResult::group)
                .collect(Collectors.toCollection(ArrayDeque::new));
        return Objects.requireNonNullElse(new OutlookQuery(tokens, today).terms(null, null), "");
    }

    /**
     * The terms up to the closing bracket. In Gmail, OR joins only the terms beside it, and curly brackets join all.
     * Null means that the terms do not narrow the search.
     */
    private String terms(String operator, String closing) {
        List<List<String>> all = new ArrayList<>();
        boolean joinNext = false;
        while (!tokens.isEmpty()) {
            String token = tokens.removeFirst();
            if (token.equals(")") || token.equals("}")) {
                if (closing == null) {
                    continue;
                }
                break;
            }
            if (token.equals("AND")) {
                continue;
            }
            if (token.equals("OR") || token.equals("|")) {
                joinNext = true;
                continue;
            }
            String term = term(token, operator);
            if (!all.isEmpty() && (joinNext || "}".equals(closing))) {
                all.getLast().add(term);
            } else {
                all.add(new ArrayList<>(Collections.singletonList(term)));
            }
            joinNext = false;
        }
        List<String> narrowing = all.stream().filter(either -> !either.contains(null)).map(OutlookQuery::anyOf).toList();
        if (narrowing.isEmpty()) {
            return null;
        }
        return narrowing.size() == 1 ? narrowing.getFirst() : "(" + String.join(" AND ", narrowing) + ")";
    }

    private static String anyOf(List<String> either) {
        return either.size() == 1 ? either.getFirst() : "(" + String.join(" OR ", either) + ")";
    }

    private String term(String token, String operator) {
        if (token.length() > 1 && token.startsWith("-") || token.equals("-") && startsGroup()) {
            String excluded = excluded(token.substring(1), operator);
            return excluded == null ? null : "NOT " + excluded;
        }
        if (token.equals("(") || token.equals("{")) {
            return terms(operator, token.equals("(") ? ")" : "}");
        }
        Matcher named = OPERATOR.matcher(token);
        if (!named.matches() || !isOperator(named.group(1))) {
            return restriction(operator, token);
        }
        String name = named.group(1).toLowerCase(Locale.ROOT);
        if (named.group(2).isEmpty() && startsGroup()) {
            return term(tokens.removeFirst(), name);
        }
        return restriction(name, named.group(2));
    }

    private String excluded(String token, String operator) {
        if (token.isEmpty()) {
            return term(tokens.removeFirst(), operator);
        }
        Matcher named = OPERATOR.matcher(token);
        boolean gmailOnly = named.matches() && ONLY_IN_GMAIL.contains(named.group(1).toLowerCase(Locale.ROOT))
                && !named.group(1).equalsIgnoreCase("has");
        if (!gmailOnly) {
            return term(token, operator);
        }
        if (named.group(2).isEmpty() && startsGroup()) {
            // Take the group away too: its words belong to the operator.
            terms(null, tokens.removeFirst().equals("(") ? ")" : "}");
        }
        return null;
    }

    private boolean startsGroup() {
        return !tokens.isEmpty() && (tokens.peekFirst().equals("(") || tokens.peekFirst().equals("{"));
    }

    private static boolean isOperator(String name) {
        String operator = name.toLowerCase(Locale.ROOT);
        return SAME_IN_OUTLOOK.containsKey(operator) || ONLY_IN_GMAIL.contains(operator)
                || Set.of("after", "newer", "before", "older", "newer_than", "older_than").contains(operator);
    }

    private String restriction(String operator, String gmailValue) {
        String value = gmailValue.replace("\"", "").strip();
        if (value.isEmpty()) {
            return null;
        }
        if (operator == null) {
            return quotedIfNeeded(value);
        }
        return switch (operator) {
            case "after", "newer" -> "received>=" + date(value);
            case "before", "older" -> "received<" + date(value);
            case "newer_than" -> "received>=" + today.minus(age(value));
            case "older_than" -> "received<" + today.minus(age(value));
            case "has" -> hasAttachment(value);
            case "in" -> {
                if (!EVERYWHERE.contains(value.toLowerCase(Locale.ROOT))) {
                    throw notInOutlook(operator, value);
                }
                yield null;
            }
            default -> {
                String property = SAME_IN_OUTLOOK.get(operator);
                if (property == null) {
                    throw notInOutlook(operator, value);
                }
                // Gmail takes "@tesco.com" and "*@tesco.com" for a whole domain. Outlook takes the domain itself.
                yield property + ":" + quotedIfNeeded(value.replaceFirst("^\\*?@", ""));
            }
        };
    }

    private static String hasAttachment(String value) {
        if (!value.equalsIgnoreCase("attachment")) {
            throw notInOutlook("has", value);
        }
        return "hasAttachments:true";
    }

    private static String quotedIfNeeded(String value) {
        boolean plain = PLAIN_VALUE.matcher(value).matches() && !Set.of("AND", "OR", "NOT", "NEAR").contains(value);
        return plain ? value : "\"" + value + "\"";
    }

    private static LocalDate date(String value) {
        try {
            return value.matches("\\d{9,10}")
                    ? Instant.ofEpochSecond(Long.parseLong(value)).atZone(ZoneOffset.UTC).toLocalDate()
                    : LocalDate.parse(value.replace('-', '/'), GMAIL_DATE);
        } catch (DateTimeException e) {
            throw new IllegalArgumentException("'%s' is not a date like 2026/11/30.".formatted(value));
        }
    }

    private static Period age(String value) {
        Matcher age = AGE.matcher(value.toLowerCase(Locale.ROOT));
        if (!age.matches()) {
            throw new IllegalArgumentException("'%s' is not an age like 7d, 3m or 1y.".formatted(value));
        }
        int count = Integer.parseInt(age.group(1));
        return switch (age.group(2)) {
            case "d" -> Period.ofDays(count);
            case "m" -> Period.ofMonths(count);
            default -> Period.ofYears(count);
        };
    }

    private static IllegalArgumentException notInOutlook(String operator, String value) {
        return new IllegalArgumentException("Outlook has no filter '%s:%s'. Search this inbox without it.".formatted(operator, value));
    }
}
