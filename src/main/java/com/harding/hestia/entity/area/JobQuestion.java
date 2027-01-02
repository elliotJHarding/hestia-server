package com.harding.hestia.entity.area;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.function.Consumer;

import static java.util.Objects.requireNonNullElse;

/**
 * What only the member can say about a web job, and how the app lets them say it.
 *
 * @param options   what the member can tap, for ONE_OF and SEVERAL_OF. The app always adds a way to type another answer
 * @param suggested the agent's best guess, which the app selects at the start: options, "Yes" or "No", an ISO date,
 *                  a time like 09:30, or an amount in pounds
 * @param because   what the guess is based on, like "last time". Null when there is no guess
 */
public record JobQuestion(Kind kind, String text, List<String> options, List<String> suggested, String because) {

    public enum Kind { ONE_OF, SEVERAL_OF, YES_NO, DATE, TIME, AMOUNT, TEXT }

    private static final int LONGEST_TEXT = 120;
    private static final int LONGEST_OPTION = 60;
    private static final int LONGEST_BECAUSE = 60;
    private static final int MOST_OPTIONS = 10;

    public JobQuestion {
        kind = requireNonNullElse(kind, Kind.TEXT);
        text = oneLine(text);
        options = lines(options);
        suggested = lines(suggested);
        because = suggested.isEmpty() ? null : oneLine(because);
    }

    /** The same question with another guess. */
    public JobQuestion guessing(List<String> guess, String why) {
        return new JobQuestion(kind, text, options, guess, why);
    }

    /** Throws words that tell the agent what to correct. */
    public void check() {
        require(!text.isEmpty() && text.length() <= LONGEST_TEXT, "needs a text of at most " + LONGEST_TEXT + " characters");
        if (hasOptions()) {
            require(options.size() >= 2 && options.size() <= MOST_OPTIONS, "needs 2 to " + MOST_OPTIONS + " options");
            require(options.stream().allMatch(option -> option.length() <= LONGEST_OPTION),
                    "has an option longer than " + LONGEST_OPTION + " characters");
            require(options.stream().distinct().count() == options.size(), "has the same option twice");
        } else {
            require(options.isEmpty(), "takes no options. Use ONE_OF or SEVERAL_OF for those");
        }
        require(kind == Kind.SEVERAL_OF || suggested.size() <= 1, "takes one suggested answer");
        require(suggested.isEmpty() || (!because.isEmpty() && because.length() <= LONGEST_BECAUSE),
                "has a suggested answer, so say what it is based on in because, in at most " + LONGEST_BECAUSE + " characters");
        suggested.forEach(this::checkSuggested);
    }

    private void checkSuggested(String answer) {
        switch (kind) {
            case ONE_OF, SEVERAL_OF -> require(options.contains(answer), "suggests an answer that is not one of its options");
            case YES_NO -> require(List.of("Yes", "No").contains(answer), "suggests something other than Yes or No");
            case DATE -> requireReadable(LocalDate::parse, answer, "a date like 2027-01-12");
            case TIME -> requireReadable(LocalTime::parse, answer, "a time like 09:30");
            case AMOUNT -> requireReadable(BigDecimal::new, answer, "an amount in pounds, like 120, with no sign");
            case TEXT -> require(answer.length() <= LONGEST_TEXT, "suggests more than " + LONGEST_TEXT + " characters");
        }
    }

    private boolean hasOptions() {
        return kind == Kind.ONE_OF || kind == Kind.SEVERAL_OF;
    }

    private void requireReadable(Consumer<String> parse, String answer, String form) {
        try {
            parse.accept(answer);
        } catch (RuntimeException e) {
            require(false, "must suggest " + form);
        }
    }

    private void require(boolean isRight, String fault) {
        if (!isRight) {
            throw new IllegalArgumentException("The question '%s' %s.".formatted(text, fault));
        }
    }

    private static List<String> lines(List<String> given) {
        return requireNonNullElse(given, List.<String>of()).stream().map(JobQuestion::oneLine).filter(line -> !line.isEmpty()).toList();
    }

    private static String oneLine(String given) {
        return requireNonNullElse(given, "").strip().replaceAll("\\s+", " ");
    }
}
