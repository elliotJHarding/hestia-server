package com.harding.hestia.dto.area;

import com.harding.hestia.entity.area.HouseholdFact;

import java.util.UUID;

/** What Hestia found out for the forms of websites. */
public final class FactDtos {

    private FactDtos() {
    }

    /** From the agent, or from the runner, which leaves out the source. */
    public record FactInput(String about, String name, String value, String source) {
    }

    /** isPrivate: only the member who reads it sees it. */
    public record FactView(UUID id, String about, String name, String value, String source, boolean confirmed, boolean isPrivate) {

        public static FactView of(HouseholdFact fact) {
            return new FactView(fact.getId(), fact.getAbout(), fact.getName(), fact.getValue(), fact.getSource(), fact.isConfirmed(),
                    fact.getMember() != null);
        }
    }
}
