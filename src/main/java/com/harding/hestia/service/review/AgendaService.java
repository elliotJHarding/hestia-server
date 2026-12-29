package com.harding.hestia.service.review;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.harding.hestia.service.review.Agenda.TurnedDown.What;
import com.harding.hestia.service.review.Agenda.TurnedDown;
import com.harding.hestia.service.calendar.EventTime;
import com.harding.hestia.entity.review.FollowUp;
import com.harding.hestia.entity.area.TodoOrigin;
import com.harding.hestia.entity.area.Todo;
import com.harding.hestia.entity.area.Question;
import com.harding.hestia.dto.area.AreaDtos.QuestionView;
import com.harding.hestia.dto.area.AreaDtos.TodoView;
import com.harding.hestia.dto.review.ReviewDtos.FollowUpView;
import com.harding.hestia.entity.review.BriefLine;
import com.harding.hestia.entity.review.DailyReview;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.FamilyGroup;
import com.harding.hestia.repository.AppUserRepository;
import com.harding.hestia.service.area.Actor;
import com.harding.hestia.service.area.FollowUpService;
import com.harding.hestia.service.area.QuestionService;
import com.harding.hestia.service.area.TodoService;
import com.harding.hestia.service.area.UpcomingDatesService;
import com.harding.hestia.service.calendar.ComingUp;
import com.harding.hestia.service.calendar.ComingUpService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

/** Collects the {@link Agenda} of a household. Not transactional: it reads the members' calendars at Google. */
@Service
class AgendaService {

    private static final int DATE_DAYS = 90;
    private static final int TURNED_DOWN_DAYS = 30;

    private final ComingUpService comingUp;
    private final UpcomingDatesService dates;
    private final TodoService todos;
    private final FollowUpService followUps;
    private final QuestionService questions;
    private final AppUserRepository members;
    private final ObjectMapper objectMapper;
    private final DayOfWeek weekAheadDay;

    AgendaService(ComingUpService comingUp, UpcomingDatesService dates, TodoService todos, FollowUpService followUps,
                  QuestionService questions, AppUserRepository members, ObjectMapper objectMapper,
                  @Value("${hestia.daily-review.week-ahead-day:SUNDAY}") DayOfWeek weekAheadDay) {
        this.comingUp = comingUp;
        this.dates = dates;
        this.todos = todos;
        this.followUps = followUps;
        this.questions = questions;
        this.members = members;
        // A new version of Hestia can read the agenda of an old one.
        this.objectMapper = objectMapper.copy().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
        this.weekAheadDay = weekAheadDay;
    }

    /** Only what every member can see, because a suggestion from it goes to the household. */
    private List<TurnedDown> turnedDown(FamilyGroup household, LocalDate today) {
        LocalDate from = today.minusDays(TURNED_DOWN_DAYS);
        List<TurnedDown> all = Stream.of(
                        todos.list(household.getUuid(), today).stream()
                                .filter(todo -> todo.origin() == TodoOrigin.AGENT && todo.closedBecause() == Todo.Closed.NOT_NEEDED)
                                .filter(todo -> !Actor.AGENT.name().equals(todo.closedBy()))
                                .map(todo -> new TurnedDown(What.TODO, todo.title(), todo.basis(), todo.closedOn(), todo.closedBy())),
                        questions.list(household.getUuid()).stream()
                                .filter(question -> question.member() == null && question.status() == Question.Status.ENDED)
                                .map(question -> new TurnedDown(What.QUESTION, question.text(), question.evidence(), dayOf(question.decidedAt()), question.decidedBy())),
                        followUps.list(household.getUuid()).stream()
                                .filter(followUp -> followUp.member() == null && followUp.status() == FollowUp.Status.ENDED)
                                .map(followUp -> new TurnedDown(What.FOLLOW_UP, followUp.question(), followUp.basis(), dayOf(followUp.closedAt()), followUp.closedBy())))
                .flatMap(found -> found)
                .filter(found -> !found.on().isBefore(from))
                .toList();
        return all.size() < TurnedDown.PATTERN ? List.of() : all;
    }

    private static LocalDate dayOf(Instant instant) {
        return LocalDate.ofInstant(instant, EventTime.ZONE);
    }

    Agenda agendaOf(FamilyGroup household, LocalDate today, Optional<DailyReview> last) {
        LocalDate lastDay = last.map(DailyReview::getDay).orElse(today.minusDays(1));
        Instant since = last.map(DailyReview::getStartedAt).orElse(Instant.EPOCH);
        Set<String> notRead = new LinkedHashSet<>();
        List<Agenda.Event> events = events(household, today, notRead);
        boolean weekAhead = today.getDayOfWeek() == weekAheadDay;
        return new Agenda(today, weekAhead, events, List.copyOf(notRead),
                dates.upcoming(household.getUuid(), DATE_DAYS, today),
                todos.list(household.getUuid(), today).stream()
                        .filter(todo -> todo.closedOn() == null)
                        .map(todo -> openTodo(todo, today, lastDay)).toList(),
                followUps.list(household.getUuid()).stream().filter(followUp -> isOpenOrDecidedSince(followUp, since)).toList(),
                questions.list(household.getUuid()).stream().filter(question -> isDecidedSince(question, since)).toList(),
                weekAhead ? turnedDown(household, today) : List.of(),
                last.map(DailyReview::getBrief).orElse(List.<BriefLine>of()));
    }

    String write(Agenda agenda) {
        try {
            return objectMapper.writeValueAsString(agenda);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not write an agenda as JSON", e);
        }
    }

    Agenda read(DailyReview review) {
        try {
            return objectMapper.readValue(review.getAgenda(), Agenda.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not read the agenda of review " + review.getId(), e);
        }
    }

    /** Each member sees other calendars, so one event can come from several members. */
    private List<Agenda.Event> events(FamilyGroup household, LocalDate today, Set<String> notRead) {
        Map<String, ComingUp.Event> byId = new LinkedHashMap<>();
        Map<String, List<String>> seenBy = new LinkedHashMap<>();
        for (AppUser member : members.findAllByFamilyGroup(household)) {
            ComingUp seen = comingUp.comingUp(member, household.getUuid(), today.atStartOfDay());
            notRead.addAll(seen.membersNotIncluded());
            seen.events().stream()
                    .filter(event -> event.notable() || !event.hidden() && event.clashesWith() != null)
                    .forEach(event -> {
                        byId.putIfAbsent(event.id(), event);
                        seenBy.computeIfAbsent(event.id(), id -> new ArrayList<>()).add(Actor.member(member).name());
                    });
        }
        return byId.values().stream()
                .sorted(Comparator.comparing(ComingUp.Event::start))
                .map(event -> new Agenda.Event(event.title(), event.start(), event.end(), event.allDay(),
                        event.calendars().stream().map(ComingUp.Source::name).toList(), event.clashesWith(), seenBy.get(event.id())))
                .toList();
    }

    private static Agenda.OpenTodo openTodo(TodoView todo, LocalDate today, LocalDate lastDay) {
        return new Agenda.OpenTodo(todo.id(), todo.title(), todo.notes(), todo.prepared(), todo.kind(), todo.dueOn(), todo.amount(),
                todo.assignee() == null ? null : todo.assignee().name(), todo.basis(),
                Agenda.Mention.of(todo.createdOn(), todo.dueOn(), today, lastDay));
    }

    /** The agent closed the others itself, so it needs nothing from them. */
    private static boolean isOpenOrDecidedSince(FollowUpView followUp, Instant since) {
        return switch (followUp.status()) {
            case OPEN -> true;
            case ANSWERED, ENDED -> followUp.closedAt().isAfter(since);
            case CLOSED -> false;
        };
    }

    private static boolean isDecidedSince(QuestionView question, Instant since) {
        return question.decidedAt() != null && question.decidedAt().isAfter(since);
    }
}
