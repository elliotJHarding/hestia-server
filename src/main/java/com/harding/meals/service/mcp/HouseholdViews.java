package com.harding.meals.service.mcp;

import com.harding.meals.entity.meal.Effort;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * What the read tools return to the agent. These stay here until the tools settle,
 * then move to meals_model.
 */
public final class HouseholdViews {

    private HouseholdViews() {
    }

    public record Week(LocalDate start, List<Day> days) {
    }

    public record Day(LocalDate date, List<DayNote> notes, List<PlannedMeal> meals) {
    }

    public record DayNote(String member, String text) {
    }

    /** mealId is null when a member typed free text that is not linked to a library meal. */
    public record PlannedMeal(Long mealId, String name, Integer servings, boolean leftovers, String note, String plannedBy) {
    }

    /** lastPlanned is the last day on or before today that had this meal in the plan. */
    public record LibraryMeal(Long id, String name, Effort effort, Integer serves, Integer prepTimeMinutes,
                              String description, List<String> tags, List<String> ingredients, LocalDate lastPlanned) {
    }

    public record PurchaseHistory(LocalDate since, List<Order> orders) {
    }

    public record Order(LocalDate orderDate, String orderReference, Double total, List<OrderItem> items) {
    }

    /** nonFood marks cleaning products, toiletries and other items that are not food. */
    public record OrderItem(String name, Integer quantity, Double totalPrice, boolean nonFood, String substitutedFrom) {
    }

    /**
     * Events from the calendars that each member chose. membersNotIncluded names members
     * whose calendars could not be read, for example because they did not link Google.
     */
    public record Calendar(LocalDate from, LocalDate to, List<CalendarEvent> events, List<String> membersNotIncluded) {
    }

    /** members names every member whose calendars hold this event. */
    public record CalendarEvent(String title, OffsetDateTime start, boolean allDay, List<String> members) {
    }
}
