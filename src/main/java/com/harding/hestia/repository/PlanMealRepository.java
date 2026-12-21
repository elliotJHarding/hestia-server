package com.harding.hestia.repository;

import com.harding.hestia.entity.meal.Meal;
import com.harding.hestia.entity.plan.PlanMeal;
import com.harding.hestia.entity.user.FamilyGroup;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.CrudRepository;

import java.time.LocalDate;
import java.util.List;

public interface PlanMealRepository extends CrudRepository<PlanMeal, Long> {

    void deleteByMeal(Meal meal);

    record LastPlanned(Long mealId, LocalDate date) {
    }

    @Query("""
            select new com.harding.hestia.repository.PlanMealRepository$LastPlanned(planMeal.meal.id, max(planMeal.plan.date))
            from PlanMeal planMeal
            where planMeal.meal.user.familyGroup = :household and planMeal.plan.date <= :onOrBefore
            group by planMeal.meal.id
            """)
    List<LastPlanned> findLastPlannedByHousehold(FamilyGroup household, LocalDate onOrBefore);
}
