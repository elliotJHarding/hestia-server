package com.harding.hestia.dto.preference;

import com.harding.hestia.entity.preference.Preference;
import com.harding.hestia.service.area.Actor;

import java.time.Instant;
import java.util.UUID;

/** What Hestia knows about how the members like things. */
public final class PreferenceDtos {

    private PreferenceDtos() {
    }

    /** As the agent writes it. member is a member's name, or null for the household. */
    public record PreferenceInput(String member, String topic, String text, String basis) {
    }

    public record TextInput(String text) {
    }

    /** text and basis are null when status is NOT_WANTED. */
    public record PreferenceView(UUID id, String member, String topic, String text, String basis,
                                 Preference.Status status, Instant changedAt) {

        public static PreferenceView of(Preference preference) {
            return new PreferenceView(preference.getId(),
                    preference.getMember() == null ? null : Actor.member(preference.getMember()).name(),
                    preference.getTopic(), preference.getText(), preference.getBasis(), preference.getStatus(),
                    preference.getChangedAt());
        }
    }
}
