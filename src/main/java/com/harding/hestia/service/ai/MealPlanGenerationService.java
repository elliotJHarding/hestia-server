package com.harding.hestia.service.ai;

import com.harding.meals.dto.CalendarEventDto;
import com.harding.meals.dto.MealDto;
import com.harding.meals.dto.PlanDto;
import com.harding.hestia.entity.plan.Plan;
import com.harding.hestia.entity.user.AppUser;

import com.harding.hestia.mapping.MealMapper;
import com.harding.hestia.mapping.PlanMapper;
import com.harding.hestia.repository.MealRepository;
import com.harding.hestia.repository.PlanRepository;
import com.harding.hestia.service.ingredient.IngredientService;
import com.harding.hestia.service.calendar.CalendarService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

@Service
public class MealPlanGenerationService {

    private final AiService aiServiceClient;
    private final MealRepository mealRepository;
    private final PlanRepository planRepository;
    private final CalendarService calendarService;
    private final IngredientService ingredientService;
    private final MealMapper mealMapper;
    private final PlanMapper planMapper;


    public MealPlanGenerationService(
            AiService aiServiceClient,
            MealRepository mealRepository,
            PlanRepository planRepository,
            CalendarService calendarService,
            IngredientService ingredientService,
            MealMapper mealMapper,
            PlanMapper planMapper) {
        this.aiServiceClient = aiServiceClient;
        this.mealRepository = mealRepository;
        this.planRepository = planRepository;
        this.calendarService = calendarService;
        this.ingredientService = ingredientService;
        this.mealMapper = mealMapper;
        this.planMapper = planMapper;
    }

    private List<MealDto> gatherAvailableMeals(AppUser user) {
        return mealRepository.findByFamilyGroup(user)
                .stream()
                .map(mealMapper::toDto)
                .toList();
    }

    private List<PlanDto> gatherRecentMealPlans(AppUser user, LocalDate weekStart) {
        LocalDate monthAgo = weekStart.minusMonths(1);
        LocalDate dayBeforeWeek = weekStart.minusDays(1);
        
        return planRepository.findByFamilyGroupAndDateBetween(monthAgo, dayBeforeWeek, user)
                .stream()
                .map(planMapper::toDto)
                .toList();
    }

    private List<PlanDto> gatherExistingPlansForWeek(AppUser user, LocalDate weekStart, LocalDate weekEnd) {
        return planRepository.findByFamilyGroupAndDateBetween(weekStart, weekEnd, user)
                .stream()
                .map(planMapper::toDto)
                .toList();
    }

    private List<CalendarEventDto> gatherCalendarEvents(AppUser user, LocalDate startDate, LocalDate endDate) 
            throws IOException, GeneralSecurityException {
        return calendarService.findAllEvents(user, startDate, endDate)
                .stream()
                
                .toList();
    }

    private List<PlanDto> saveGeneratedPlans(List<PlanDto> generatedPlans, AppUser user, List<PlanDto> existingPlansForWeek) {
        // Get dates that already have plans to avoid overwriting
        List<LocalDate> existingPlanDates = existingPlansForWeek.stream()
                .map(PlanDto::getDate)
                .toList();
        
        // Filter generated plans to only include dates without existing plans
        List<PlanDto> newPlansToSave = generatedPlans.stream()
                .filter(planDto -> !existingPlanDates.contains(planDto.getDate()))
                .toList();
        
        List<PlanDto> savedPlans = newPlansToSave.stream()
                .map(planDto -> {
                    Plan plan = planMapper.toEntity(planDto);
                    plan.setUser(user);
                    
                    // Set plan reference for all plan meals and populate meal IDs
                    if (plan.getPlanMeals() != null) {
                        plan.getPlanMeals().forEach(planMeal -> {
                            planMeal.setPlan(plan);
                            
                            // Look up meal ID by name
                            if (planMeal.getMeal() != null && planMeal.getMeal().getName() != null) {
                                String mealName = planMeal.getMeal().getName();
                                mealRepository.findByNameAndFamilyGroup(mealName, user)
                                    .ifPresent(foundMeal -> planMeal.getMeal().setId(foundMeal.getId()));
                            }
                        });
                    }
                    
                    // Populate shopping list
                    ingredientService.populatePlanShoppingList(plan);
                    
                    // Save and return as DTO
                    Plan savedPlan = planRepository.save(plan);
                    return planMapper.toDto(savedPlan);
                })
                .toList();
        
        // Combine saved new plans with existing plans for the full week response
        List<PlanDto> allPlans = new ArrayList<>(savedPlans);
        allPlans.addAll(existingPlansForWeek);
        return allPlans;
    }
}