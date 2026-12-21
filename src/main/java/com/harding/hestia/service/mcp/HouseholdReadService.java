package com.harding.hestia.service.mcp;

import com.harding.hestia.entity.meal.Meal;
import com.harding.hestia.entity.meal.MealTag;
import com.harding.hestia.entity.meal.ingredient.Ingredient;
import com.harding.hestia.entity.plan.Plan;
import com.harding.hestia.entity.plan.PlanMeal;
import com.harding.hestia.entity.receipt.GroceryItem;
import com.harding.hestia.entity.receipt.Receipt;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.FamilyGroup;
import com.harding.hestia.repository.*;
import com.harding.hestia.repository.PlanMealRepository.LastPlanned;
import com.harding.hestia.service.mcp.HouseholdViews.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import java.util.stream.Collectors;

import static java.util.stream.Collectors.toMap;

/** Reads one household's data for the agent. Every read is scoped to the household of the agent token. */
@Service
public class HouseholdReadService {

    private final FamilyGroupRepository householdRepository;
    private final PlanRepository planRepository;
    private final PlanMealRepository planMealRepository;
    private final MealRepository mealRepository;
    private final ReceiptRepository receiptRepository;

    public HouseholdReadService(FamilyGroupRepository householdRepository, PlanRepository planRepository,
                                PlanMealRepository planMealRepository, MealRepository mealRepository,
                                ReceiptRepository receiptRepository) {
        this.householdRepository = householdRepository;
        this.planRepository = planRepository;
        this.planMealRepository = planMealRepository;
        this.mealRepository = mealRepository;
        this.receiptRepository = receiptRepository;
    }

    /** The Monday-to-Sunday week that holds the given date. */
    @Transactional(readOnly = true)
    public Week week(UUID householdId, LocalDate anyDayInWeek) {
        LocalDate start = anyDayInWeek.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate end = start.plusDays(6);
        Map<LocalDate, List<Plan>> plansByDate = planRepository
                .findAllByHouseholdAndDateBetween(household(householdId), start, end).stream()
                .collect(Collectors.groupingBy(Plan::getDate));

        List<Day> days = start.datesUntil(end.plusDays(1))
                .map(date -> day(date, plansByDate.getOrDefault(date, List.of())))
                .toList();
        return new Week(start, days);
    }

    private static Day day(LocalDate date, List<Plan> plans) {
        List<DayNote> notes = plans.stream()
                .filter(plan -> plan.getNote() != null && !plan.getNote().isBlank())
                .map(plan -> new DayNote(nameOf(plan.getUser()), plan.getNote()))
                .toList();
        List<PlannedMeal> meals = plans.stream()
                .flatMap(plan -> plan.getPlanMeals().stream())
                .map(HouseholdReadService::plannedMeal)
                .toList();
        return new Day(date, notes, meals);
    }

    private static PlannedMeal plannedMeal(PlanMeal planMeal) {
        Meal meal = planMeal.getMeal();
        return new PlannedMeal(
                meal == null ? null : meal.getId(),
                meal == null ? planMeal.getFreeText() : meal.getName(),
                planMeal.getRequiredServings(),
                planMeal.isLeftovers(),
                planMeal.getNote(),
                nameOf(planMeal.getPlan().getUser()));
    }

    @Transactional(readOnly = true)
    public List<LibraryMeal> meals(UUID householdId, LocalDate today) {
        FamilyGroup household = household(householdId);
        Map<Long, LocalDate> lastPlanned = planMealRepository.findLastPlannedByHousehold(household, today).stream()
                .collect(toMap(LastPlanned::mealId, LastPlanned::date));

        return mealRepository.findAllByHousehold(household).stream()
                .map(meal -> new LibraryMeal(
                        meal.getId(), meal.getName(), meal.getEffort(), meal.getServes(), meal.getPrepTimeMinutes(),
                        meal.getDescription(),
                        sortedNames(meal.getTags(), MealTag::getName),
                        sortedNames(meal.getIngredients(), Ingredient::getName),
                        lastPlanned.get(meal.getId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public PurchaseHistory purchases(UUID householdId, LocalDate since) {
        List<Order> orders = receiptRepository.findAllByHouseholdSince(household(householdId), since).stream()
                .map(HouseholdReadService::order)
                .toList();
        return new PurchaseHistory(since, orders);
    }

    private static Order order(Receipt receipt) {
        List<OrderItem> items = receipt.getGroceryItems().stream()
                .map(item -> new OrderItem(item.getRawName(), item.getQuantity(), item.getTotalPrice(),
                        item.isHousehold(), item.getSubstitutedFrom()))
                .toList();
        return new Order(receipt.getOrderDate(), receipt.getOrderReference(), receipt.getTotal(), items);
    }

    private FamilyGroup household(UUID householdId) {
        return householdRepository.findById(householdId)
                .orElseThrow(() -> new IllegalStateException("Household %s does not exist".formatted(householdId)));
    }

    private static String nameOf(AppUser member) {
        return member.getPublicDetails() == null ? member.getEmail() : member.getPublicDetails().getName();
    }

    private static <T> List<String> sortedNames(Collection<T> items, java.util.function.Function<T, String> name) {
        return items == null ? List.of() : items.stream().map(name).filter(Objects::nonNull).sorted().toList();
    }
}
