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
        @JsonSubTypes.Type(value = Block.Cards.class, name = "cards"),
        @JsonSubTypes.Type(value = Block.Lead.class, name = "lead"),
        @JsonSubTypes.Type(value = Block.Stages.class, name = "stages"),
        @JsonSubTypes.Type(value = Block.Rows.class, name = "rows"),
        @JsonSubTypes.Type(value = Block.Todos.class, name = "todos")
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

    /**
     * The one thing to see first, large. Here the title shows, unlike in the other blocks.
     *
     * @param pictureId a member's photo: an {@link AreaPicture} of the same area
     * @param time      the time of day on startsOn, in words, like "9:20"
     */
    record Lead(UUID id, String title, UUID pictureId, LocalDate startsOn, LocalDate endsOn, String time, String text,
                List<Figure> figures) implements Block {
    }

    /** Steps that follow each other, like the stages of building work. */
    record Stages(UUID id, String title, List<Stage> items) implements Block {
    }

    /** The app works out from the dates which stage is now and which is next, so that a stage never goes stale. */
    record Stage(String text, LocalDate startsOn, LocalDate endsOn, boolean done) {
    }

    /** One row for each thing, person or service, as the built-in areas show them. */
    record Rows(UUID id, String title, List<RowItem> items) implements Block {
    }

    /**
     * @param provider an organisation: the row shows its logo
     * @param icon     when the row has no picture and no logo
     * @param value    what shows large at the end, like "£320"
     * @param todoId   the todo that the row is about: the row opens it
     */
    record RowItem(String text, String detail, String provider, AreaIcon icon, UUID pictureId, String value,
                   LocalDate startsOn, LocalDate endsOn, String phone, UUID todoId) {
    }

    /** The household's own todos that belong to this area. They come from the one todo list, so a tick counts everywhere. */
    record Todos(UUID id, String title, List<UUID> todoIds) implements Block {
    }
}
