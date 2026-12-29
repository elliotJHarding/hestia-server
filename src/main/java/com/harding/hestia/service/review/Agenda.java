package com.harding.hestia.service.review;

import com.harding.hestia.dto.area.AreaDtos.QuestionView;
import com.harding.hestia.dto.area.AreaDtos.UpcomingDate;
import com.harding.hestia.dto.review.ReviewDtos.FollowUpView;
import com.harding.hestia.entity.area.TodoKind;
import com.harding.hestia.entity.review.BriefLine;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * What the agent looks at in a daily review. The server finds it with fixed rules, which costs nothing of the
 * household's allowance at the model provider.
 *
 * @param weekAhead        true on the one day of the week when the brief covers the next 7 days
 * @param calendarsNotRead the members whose calendars Hestia could not read now
 * @param newAnswers       the questions that a member answered or ended since the last review
 * @param turnedDown       what the members did not want from Hestia in the last 30 days. Only with weekAhead, and only when
 *                         there is enough of it to show a pattern
 * @param lastBrief        what the household read last
 */
record Agenda(LocalDate today, boolean weekAhead, List<Event> events, List<String> calendarsNotRead,
              List<UpcomingDate> dates, List<OpenTodo> todos, List<FollowUpView> followUps,
              List<QuestionView> newAnswers, List<TurnedDown> turnedDown, List<BriefLine> lastBrief) {

    /** An event is near from this many days before it. */
    private static final int EVENT_NEAR_DAYS = 2;

    /** An event worth knowing about, or one that clashes. seenBy: the members whose calendars show it. */
    record Event(String title, OffsetDateTime start, OffsetDateTime end, boolean allDay, List<String> calendars,
                 String clashesWith, List<String> seenBy) {
    }

    /** mention: why the brief names this todo today, or null when today is not a day for it. */
    record OpenTodo(UUID id, String title, String notes, String prepared, TodoKind kind, LocalDate dueOn, BigDecimal amount,
                    String assignee, String basis, Mention mention) {
    }

    /** A todo that a member closed as not needed, or a question or a follow-up that a member ended. */
    record TurnedDown(What what, String title, String basis, LocalDate on, String by) {

        enum What { TODO, QUESTION, FOLLOW_UP }

        /** Fewer than this is no pattern. */
        static final int PATTERN = 3;
    }

    enum Mention {
        NEW, IN_7_DAYS, TOMORROW, TODAY;

        static Mention of(LocalDate createdOn, LocalDate dueOn, LocalDate today, LocalDate lastReview) {
            if (today.equals(dueOn)) {
                return TODAY;
            }
            if (today.plusDays(1).equals(dueOn)) {
                return TOMORROW;
            }
            if (!createdOn.isBefore(lastReview)) {
                return NEW;
            }
            return today.plusDays(7).equals(dueOn) ? IN_7_DAYS : null;
        }
    }

    /** False when nothing is near, and nothing is new since the last review. last is null before the first review. */
    boolean isWorthAReview(Agenda last) {
        return isSomethingNear() || weekAhead && !items().isEmpty()
                || !newAnswers.isEmpty() || last == null && !items().isEmpty()
                || last != null && !last.items().containsAll(items());
    }

    private boolean isSomethingNear() {
        return todos.stream().anyMatch(todo -> todo.mention() != null)
                || followUps.stream().anyMatch(followUp -> followUp.closedAt() != null || !followUp.lookOn().isAfter(today))
                || events.stream().anyMatch(event -> !event.start().toLocalDate().isAfter(today.plusDays(EVENT_NEAR_DAYS)));
    }

    /** One text for each thing with a date, so that two agendas can be compared. */
    private Set<String> items() {
        return Stream.of(
                        events.stream().map(event -> "event %s %s".formatted(event.title(), event.start().toInstant())),
                        dates.stream().map(date -> "date %s %s".formatted(date.title(), date.date())),
                        todos.stream().map(todo -> "todo %s %s".formatted(todo.id(), todo.dueOn())))
                .flatMap(items -> items)
                .collect(Collectors.toSet());
    }
}
