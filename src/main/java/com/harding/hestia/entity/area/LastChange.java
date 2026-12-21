package com.harding.hestia.entity.area;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

import java.time.Instant;

/** Who last changed an area item, and when: a member in the app, or the agent through MCP. */
@Embeddable
public class LastChange {

    public enum Author {
        @JsonProperty("member") MEMBER,
        @JsonProperty("agent") AGENT
    }

    @Enumerated(EnumType.STRING)
    @Column(name = "changed_by", nullable = false)
    private Author by;

    @Column(name = "changed_by_name", nullable = false)
    private String name;

    @Column(name = "changed_at", nullable = false)
    private Instant at;

    protected LastChange() {
    }

    public LastChange(Author by, String name, Instant at) {
        this.by = by;
        this.name = name;
        this.at = at;
    }

    public Author getBy() { return by; }
    public String getName() { return name; }
    public Instant getAt() { return at; }
}
