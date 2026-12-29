package com.harding.hestia.service.review;

import com.harding.hestia.dto.area.AreaDtos.UpcomingDate;
import com.harding.hestia.entity.area.TodoKind;
import com.harding.hestia.service.review.Agenda.Event;
import com.harding.hestia.service.review.Agenda.Mention;
import com.harding.hestia.service.review.Agenda.OpenTodo;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Which mornings are worth an agent run. */
class AgendaTest {

    private static final LocalDate TODAY = LocalDate.of(2027, 1, 12);
    private static final UpcomingDate MOT = new UpcomingDate(TODAY.plusDays(40), "Fiat MOT", "cars", "Cars");

    @Test
    void aMorningWithNothingNearAndNothingNewIsNotWorthAReview() {
        Agenda yesterday = agenda(false, List.of(eventIn(10)), List.of(MOT), List.of(todo(null)));

        assertThat(agenda(false, List.of(eventIn(10)), List.of(MOT), List.of(todo(null))).isWorthAReview(yesterday)).isFalse();
        assertThat(agenda(false, List.of(), List.of(), List.of()).isWorthAReview(yesterday))
                .as("something that is over is not news").isFalse();
        assertThat(agenda(true, List.of(), List.of(), List.of()).isWorthAReview(null)).isFalse();
    }

    @Test
    void somethingNearOrNewIsWorthAReview() {
        Agenda yesterday = agenda(false, List.of(), List.of(), List.of(todo(null)));

        assertThat(agenda(false, List.of(eventIn(2)), List.of(), List.of()).isWorthAReview(agenda(false, List.of(eventIn(2)), List.of(), List.of()))).isTrue();
        assertThat(agenda(false, List.of(), List.of(MOT), List.of()).isWorthAReview(yesterday)).as("a new date").isTrue();
        assertThat(agenda(false, List.of(), List.of(), List.of(todo(Mention.IN_7_DAYS))).isWorthAReview(yesterday)).isTrue();
    }

    @Test
    void theWeekAheadIsWorthAReviewWhenTheHouseholdHasAnythingAtAll() {
        assertThat(agenda(true, List.of(), List.of(MOT), List.of()).isWorthAReview(agenda(false, List.of(), List.of(MOT), List.of()))).isTrue();
    }

    @Test
    void aTodoIsNamedWhenItIsNewAndOneWeekAndOneDayBeforeItsDate() {
        LocalDate old = TODAY.minusDays(20);
        LocalDate yesterday = TODAY.minusDays(1);

        assertThat(Mention.of(yesterday, TODAY.plusDays(30), TODAY, yesterday)).isEqualTo(Mention.NEW);
        assertThat(Mention.of(old, TODAY.plusDays(7), TODAY, yesterday)).isEqualTo(Mention.IN_7_DAYS);
        assertThat(Mention.of(old, TODAY.plusDays(1), TODAY, yesterday)).isEqualTo(Mention.TOMORROW);
        assertThat(Mention.of(old, TODAY, TODAY, yesterday)).isEqualTo(Mention.TODAY);
        assertThat(Mention.of(old, TODAY.plusDays(3), TODAY, yesterday)).isNull();
        assertThat(Mention.of(old, TODAY.minusDays(3), TODAY, yesterday)).as("not each day after its date").isNull();
        assertThat(Mention.of(old, null, TODAY, yesterday)).isNull();
    }

    private static Agenda agenda(boolean weekAhead, List<Event> events, List<UpcomingDate> dates, List<OpenTodo> todos) {
        return new Agenda(TODAY, weekAhead, events, List.of(), dates, todos, List.of(), List.of(), List.of(), List.of());
    }

    private static Event eventIn(int days) {
        var start = TODAY.plusDays(days).atTime(19, 0).atOffset(ZoneOffset.UTC);
        return new Event("Dinner with Kim", start, start.plusHours(2), false, List.of("Family"), null, List.of("Alex"));
    }

    private static OpenTodo todo(Mention mention) {
        return new OpenTodo(new UUID(0, 1), "Compare renewal prices", null, null, TodoKind.RENEWAL, TODAY.plusDays(20), null, null, null, mention);
    }
}
