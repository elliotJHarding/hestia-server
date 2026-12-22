package com.harding.hestia.entity.area;

import java.util.List;

/**
 * The parts of a question that only the app shows.
 *
 * @param finding what the facts show, like "9 of your last 10 shops were on a Monday". Null when there are none
 * @param facts   what the question is based on, one short line for each fact
 * @param answers the quick answers, in the order that the app shows them
 */
public record QuestionContent(String finding, List<String> facts, List<QuickAnswer> answers) {

    /** An answer that a member can tap, and what Hestia does after it. A food rule has no then: Hestia follows it. */
    public record QuickAnswer(String answer, String then) {
    }
}
