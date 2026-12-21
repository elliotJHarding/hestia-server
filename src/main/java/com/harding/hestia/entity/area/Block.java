package com.harding.hestia.entity.area;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * One block of an agent-made area's dashboard. The agent composes a dashboard from these
 * block types, in its own order. The app draws each type in a fixed style.
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
@JsonSubTypes({
        @JsonSubTypes.Type(value = Block.Figures.class, name = "figures"),
        @JsonSubTypes.Type(value = Block.Notes.class, name = "notes"),
        @JsonSubTypes.Type(value = Block.ItemList.class, name = "list"),
        @JsonSubTypes.Type(value = Block.Checklist.class, name = "checklist"),
        @JsonSubTypes.Type(value = Block.Cards.class, name = "cards")
})
public sealed interface Block {

    /** Assigned by the server when the agent leaves it out, and kept when the agent sends it back. */
    UUID id();

    String title();

    /** Key figures, for example "Monthly cost: £38". */
    record Figures(UUID id, String title, List<Figure> items) implements Block {
    }

    record Figure(String label, String value) {
    }

    record Notes(UUID id, String title, String text) implements Block {
    }

    record ItemList(UUID id, String title, List<ListItem> items) implements Block {
    }

    record ListItem(String text, String detail, LocalDate date) {
    }

    record Checklist(UUID id, String title, List<ChecklistItem> items) implements Block {
    }

    record ChecklistItem(UUID id, String text, boolean done, LocalDate due) {
    }

    record Cards(UUID id, String title, List<Card> cards) implements Block {
    }

    record Card(String title, String subtitle, List<CardField> fields) {
    }

    record CardField(String label, String value, LocalDate date) {
    }
}
