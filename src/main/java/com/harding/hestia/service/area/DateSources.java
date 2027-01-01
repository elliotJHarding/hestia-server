package com.harding.hestia.service.area;

import com.harding.hestia.entity.area.DateSource;

import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Decides the source and the basis of an area fact after a save: a date, or a help phone number.
 * A member's change makes the fact a member's fact, with no basis. The agent gives EMAIL or ESTIMATED,
 * and cannot change a fact that a member, the DVLA or the DVSA set.
 */
final class DateSources {

    // EnumSet, because a fact saved before sources existed has none, and Set.of refuses contains(null).
    private static final Set<DateSource> AGENT_SOURCES = EnumSet.of(DateSource.EMAIL, DateSource.ESTIMATED);
    private static final Set<DateSource> KEPT_FROM_AGENT = EnumSet.of(DateSource.MEMBER, DateSource.DVLA, DateSource.DVSA);

    private DateSources() {
    }

    /**
     * @param field  the fact's field name, for the error that the agent reads
     * @param stored the fact before the save, and its source
     * @param saved  the fact that the save gives, and the source that the caller gives (null: none given)
     */
    static <T> DateSource after(String field, T stored, DateSource storedSource, T saved, DateSource given,
                                Actor actor) {
        return after(field, stored, storedSource, saved, given, AGENT_SOURCES, actor);
    }

    /** As above, for a fact that the agent can find in other places too, such as a calendar. */
    static <T> DateSource after(String field, T stored, DateSource storedSource, T saved, DateSource given,
                                Set<DateSource> agentSources, Actor actor) {
        if (saved == null) {
            if (actor.isAgent() && stored != null && KEPT_FROM_AGENT.contains(storedSource)) {
                throw keptFromAgent(field, storedSource);
            }
            return null;
        }
        boolean unchanged = saved.equals(stored);
        if (unchanged && (given == null || given == storedSource)) {
            return storedSource;
        }
        if (!actor.isAgent()) {
            return unchanged ? storedSource : DateSource.MEMBER;
        }
        if (stored != null && KEPT_FROM_AGENT.contains(storedSource)) {
            throw keptFromAgent(field, storedSource);
        }
        if (given != null && !agentSources.contains(given)) {
            throw new IllegalArgumentException(field + "Source must be "
                    + agentSources.stream().map(Enum::name).collect(Collectors.joining(" or ")) + ".");
        }
        return given == null ? DateSource.EMAIL : given;
    }

    /**
     * The basis after a save. A fact that a member changes has no basis. A fact that does not change keeps its
     * basis unless the agent gives a new one.
     */
    static <T> String basisAfter(String field, T stored, String storedBasis, T saved, String given, Actor actor) {
        if (saved == null) {
            return null;
        }
        boolean unchanged = saved.equals(stored);
        if (!actor.isAgent()) {
            return unchanged ? storedBasis : null;
        }
        String basis = Fields.optional(field + "Basis", given);
        return basis != null ? basis : unchanged ? storedBasis : null;
    }

    private static IllegalArgumentException keptFromAgent(String field, DateSource source) {
        String who = source == DateSource.MEMBER ? "a member" : "the " + source;
        return new IllegalArgumentException(
                "%s was set by %s, so you cannot change it. Leave it out, and tell the member what you found."
                        .formatted(field, who));
    }
}
