package com.harding.hestia.entity.shopping;

import com.harding.hestia.entity.meal.Meal;
import com.harding.hestia.entity.meal.ingredient.Ingredient;
import com.harding.hestia.entity.plan.Plan;
import jakarta.persistence.*;

@Entity
@Table(indexes = {
        @Index(name = "idx_shopping_list_item_plan_meal", columnList = "plan_id, meal_id"),
        @Index(name = "idx_shopping_list_item_plan", columnList = "plan_id")
})
public class ShoppingListItem {

    @Id
    @GeneratedValue
    private Long id;
    @ManyToOne
    private Ingredient ingredient;
    @ManyToOne
    private Meal meal;
    boolean checked;
    @ManyToOne
    private Plan plan;
    private Double amount;

    public ShoppingListItem(Ingredient ingredient, Meal meal, boolean checked, Double amount) {
        this.ingredient = ingredient;
        this.meal = meal;
        this.checked = checked;
        this.amount = amount;
    }

    public ShoppingListItem() {

    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Ingredient getIngredient() {
        return ingredient;
    }

    public void setIngredient(Ingredient ingredient) {
        this.ingredient = ingredient;
    }

    public Meal getMeal() {
        return meal;
    }

    public void setMeal(Meal meal) {
        this.meal = meal;
    }

    public boolean isChecked() {
        return checked;
    }

    public void setChecked(boolean checked) {
        this.checked = checked;
    }

    public Plan getPlan() {
        return plan;
    }

    public void setPlan(Plan plan) {
        this.plan = plan;
    }

    public Double getAmount() {
        return amount;
    }

    public void setAmount(Double amount) {
        this.amount = amount;
    }
}
