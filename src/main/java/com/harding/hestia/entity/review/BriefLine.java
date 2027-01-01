package com.harding.hestia.entity.review;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.harding.hestia.entity.user.AppUser;

import java.time.LocalDate;
import java.util.UUID;

/**
 * One line of the morning brief.
 *
 * @param subject    what it is about, in a few words. A brief from before January 2027 has its whole sentence here
 * @param detail     what the member needs to know about it, or null
 * @param date       the day when the member must act or be somewhere, or null
 * @param memberId   the one member that it is for, or null for the household
 * @param memberName the same member's name, for the agent
 * @param todoId     the todo that it is about, or null
 * @param area       the key of the area that it is about, or null
 */
public record BriefLine(@JsonAlias("text") String subject, String detail, LocalDate date, Long memberId, String memberName,
                        UUID todoId, String area) {

    public boolean isFor(AppUser reader) {
        return memberId == null || memberId.equals(reader.getId());
    }

    /** The other members never see it. Not named as a getter, or the stored JSON would hold it. */
    public boolean onlyForOneMember() {
        return memberId != null;
    }

    /** Only such a line is worth a notification. A line about another day waits on Home. */
    public boolean isAbout(LocalDate day) {
        return day.equals(date);
    }
}
