package com.harding.hestia.entity.review;

import com.harding.hestia.entity.user.AppUser;

import java.util.UUID;

/**
 * One line of the morning brief.
 *
 * @param memberId   the one member that it is for, or null for the household
 * @param memberName the same member's name, for the agent
 * @param todoId     the todo that it is about, or null
 * @param area       the key of the area that it is about, or null
 */
public record BriefLine(String text, Long memberId, String memberName, UUID todoId, String area) {

    public boolean isFor(AppUser reader) {
        return memberId == null || memberId.equals(reader.getId());
    }
}
