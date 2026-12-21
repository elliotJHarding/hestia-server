package com.harding.hestia.service.area;

import com.harding.hestia.entity.area.LastChange;
import com.harding.hestia.entity.area.LastChange.Author;
import com.harding.hestia.entity.user.AppUser;

import java.time.Instant;

/** Who makes a change to an area item: a member in the app, or the agent through MCP. */
public record Actor(Author by, String name) {

    public static final Actor AGENT = new Actor(Author.AGENT, "Hestia");

    public static Actor member(AppUser member) {
        String name = member.getPublicDetails() == null ? member.getEmail() : member.getPublicDetails().getName();
        return new Actor(Author.MEMBER, name);
    }

    public boolean isAgent() {
        return by == Author.AGENT;
    }

    LastChange changeNow() {
        return new LastChange(by, name, Instant.now());
    }
}
