package com.harding.hestia.dto.review;

import com.harding.hestia.entity.review.BriefLine;
import com.harding.hestia.entity.review.FollowUp;
import com.harding.hestia.service.area.Actor;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** The morning brief, and what Hestia is checking. */
public final class ReviewDtos {

    private ReviewDtos() {
    }

    /** A line as the agent writes it. member is a member's name, or null for the household. */
    public record BriefLineInput(String subject, String detail, LocalDate date, String member, UUID todoId, String area) {
    }

    /** Today's brief for one member. No lines: nothing to show, or the member closed it. */
    public record BriefView(LocalDate day, List<LineView> lines) {
    }

    /** text: the whole line, for an app from before January 2027, which shows nothing else. */
    public record LineView(String subject, String detail, LocalDate date, String text, boolean onlyYou, UUID todoId, String area) {

        public static LineView of(BriefLine line) {
            return new LineView(line.subject(), line.detail(), line.date(),
                    line.detail() == null ? line.subject() : line.subject() + ": " + line.detail(), line.onlyForOneMember(), line.todoId(), line.area());
        }
    }

    /**
     * With an id: a look that gave no result, so member, topic and question stay as they are. member is a member's name,
     * or null for the household.
     */
    public record FollowUpInput(UUID id, String member, String topic, String question, String basis, LocalDate lookOn) {
    }

    public record FollowUpView(UUID id, String member, String topic, String question, String basis, LocalDate lookOn, int looks,
                               FollowUp.Status status, String result, Instant createdAt, Instant closedAt, String closedBy) {

        public static FollowUpView of(FollowUp followUp) {
            return new FollowUpView(followUp.getId(),
                    followUp.getMember() == null ? null : Actor.member(followUp.getMember()).name(),
                    followUp.getTopic(), followUp.getQuestion(), followUp.getBasis(),
                    followUp.getLookOn(), followUp.getLooks(), followUp.getStatus(), followUp.getResult(),
                    followUp.getCreatedAt(), followUp.getClosedAt(), followUp.getClosedBy());
        }
    }
}
