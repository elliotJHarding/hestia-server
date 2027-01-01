package com.harding.hestia.service.area;

import com.harding.hestia.dto.review.ReviewDtos.BriefLineInput;
import com.harding.hestia.dto.review.ReviewDtos.BriefView;
import com.harding.hestia.dto.review.ReviewDtos.LineView;
import com.harding.hestia.entity.agent.UnattendedRun.Status;
import com.harding.hestia.entity.area.Todo;
import com.harding.hestia.entity.review.BriefLine;
import com.harding.hestia.entity.review.DailyReview;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.FamilyGroup;
import com.harding.hestia.repository.CustomAreaRepository;
import com.harding.hestia.repository.DailyReviewRepository;
import com.harding.hestia.repository.TodoRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import static com.harding.hestia.service.area.Fields.atMost;
import static com.harding.hestia.service.area.Fields.optional;
import static com.harding.hestia.service.area.Fields.required;

/** The morning brief: the few lines that the daily review shows on Home. */
@Service
public class BriefService {

    static final int MAX_LINES = 3;
    /** Both fit on a phone at a glance. The server refuses more, because the agent does not always keep to its guide. */
    static final int SUBJECT_LENGTH = 40;
    static final int DETAIL_LENGTH = 60;

    private final DailyReviewRepository reviews;
    private final TodoRepository todos;
    private final CustomAreaRepository areas;
    private final Households households;

    public BriefService(DailyReviewRepository reviews, TodoRepository todos, CustomAreaRepository areas, Households households) {
        this.reviews = reviews;
        this.todos = todos;
        this.areas = areas;
        this.households = households;
    }

    /** The agent writes the brief of the review that runs now. A second call replaces the lines. */
    @Transactional
    public List<BriefLine> save(UUID householdId, List<BriefLineInput> lines) {
        DailyReview review = reviews.findFirstByHousehold_UuidAndStatus(householdId, Status.RUNNING)
                .orElseThrow(() -> new IllegalArgumentException("Only a daily review writes the brief, and none runs now."));
        FamilyGroup household = households.get(householdId);
        review.write(atMost("lines", lines, MAX_LINES).stream().map(line -> lineOf(household, line)).toList());
        return review.getBrief();
    }

    @Transactional(readOnly = true)
    public BriefView briefFor(AppUser member, LocalDate today) {
        return reviews.findByHousehold_UuidAndDay(member.getFamilyGroup().getUuid(), today)
                .filter(review -> review.getStatus() == Status.DONE && !review.isClosedBy(member))
                .map(review -> new BriefView(today, review.briefFor(member).stream().map(LineView::of).toList()))
                .orElseGet(() -> new BriefView(today, List.of()));
    }

    /** The member read today's brief. The other members still see it. */
    @Transactional
    public void close(AppUser member, LocalDate today) {
        reviews.findByHousehold_UuidAndDay(member.getFamilyGroup().getUuid(), today).ifPresent(review -> review.close(member));
    }

    private BriefLine lineOf(FamilyGroup household, BriefLineInput input) {
        String subject = required("subject", optional("subject", input.subject(), SUBJECT_LENGTH));
        String detail = optional("detail", input.detail(), DETAIL_LENGTH);
        SafeText.requireNoLink("The brief", Stream.of(subject, detail));
        AppUser member = households.memberNamed(household, input.member());
        Todo todo = input.todoId() == null ? null : todoOf(household, input.todoId());
        LocalDate date = input.date() == null && todo != null ? todo.getDueOn() : input.date();
        return new BriefLine(subject, detail, date, member == null ? null : member.getId(), member == null ? null : Households.nameOf(member),
                input.todoId(), areaOf(household, input));
    }

    private Todo todoOf(FamilyGroup household, UUID id) {
        return todos.findByIdAndHousehold(id, household)
                .orElseThrow(() -> new ItemNotFoundException("The household has no todo " + id + "."));
    }

    private String areaOf(FamilyGroup household, BriefLineInput input) {
        String key = optional("area", input.area());
        if (key != null && !CustomAreaService.FIRST_CLASS_KEYS.contains(key) && !areas.existsByHouseholdAndKey(household, key)) {
            throw new ItemNotFoundException("The household has no area " + key + ".");
        }
        return key;
    }
}
