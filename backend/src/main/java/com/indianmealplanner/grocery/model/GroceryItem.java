package com.indianmealplanner.grocery.model;

import com.indianmealplanner.ingredient.model.Ingredient;
import com.indianmealplanner.mealplan.model.MealPlan;
import com.indianmealplanner.pricing.model.PriceConfidence;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;

/**
 * Persisted aggregated grocery line item for a meal plan, rounded up to purchasable package sizes.
 */
@Entity
@Table(name = "grocery_items")
public class GroceryItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "plan_id", nullable = false)
    private MealPlan plan;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ingredient_id", nullable = false)
    private Ingredient ingredient;

    @Column(name = "qty_needed_g", nullable = false, precision = 12, scale = 3)
    private BigDecimal qtyNeededG;

    @Column(name = "already_have_g", nullable = false, precision = 12, scale = 3)
    private BigDecimal alreadyHaveG;

    @Column(name = "qty_to_buy_g", nullable = false)
    private int qtyToBuyG;

    @Column(name = "packages", nullable = false)
    private int packages;

    @Column(name = "package_size_g", nullable = false)
    private int packageSizeG;

    @Column(name = "cost_paise", nullable = false)
    private int costPaise;

    @Column(name = "consumption_cost_paise", nullable = false)
    private int consumptionCostPaise;

    @Enumerated(EnumType.STRING)
    @Column(name = "confidence", nullable = false, length = 16)
    private PriceConfidence confidence;

    @Column(name = "is_staple", nullable = false)
    private boolean staple;

    @Column(name = "loose_assumed", nullable = false)
    private boolean looseAssumed;

    @Column(name = "excess_perishable_warning", nullable = false)
    private boolean excessPerishableWarning;

    protected GroceryItem() {
    }

    public GroceryItem(
            MealPlan plan,
            Ingredient ingredient,
            BigDecimal qtyNeededG,
            BigDecimal alreadyHaveG,
            int qtyToBuyG,
            int packages,
            int packageSizeG,
            int costPaise,
            int consumptionCostPaise,
            PriceConfidence confidence,
            boolean staple,
            boolean looseAssumed,
            boolean excessPerishableWarning) {
        this.plan = plan;
        this.ingredient = ingredient;
        this.qtyNeededG = qtyNeededG;
        this.alreadyHaveG = alreadyHaveG;
        this.qtyToBuyG = qtyToBuyG;
        this.packages = packages;
        this.packageSizeG = packageSizeG;
        this.costPaise = costPaise;
        this.consumptionCostPaise = consumptionCostPaise;
        this.confidence = confidence;
        this.staple = staple;
        this.looseAssumed = looseAssumed;
        this.excessPerishableWarning = excessPerishableWarning;
    }

    public Long getId() {
        return id;
    }

    public MealPlan getPlan() {
        return plan;
    }

    public Ingredient getIngredient() {
        return ingredient;
    }

    public BigDecimal getQtyNeededG() {
        return qtyNeededG;
    }

    public BigDecimal getAlreadyHaveG() {
        return alreadyHaveG;
    }

    public int getQtyToBuyG() {
        return qtyToBuyG;
    }

    public int getPackages() {
        return packages;
    }

    public int getPackageSizeG() {
        return packageSizeG;
    }

    public int getCostPaise() {
        return costPaise;
    }

    public int getConsumptionCostPaise() {
        return consumptionCostPaise;
    }

    public PriceConfidence getConfidence() {
        return confidence;
    }

    public boolean isStaple() {
        return staple;
    }

    public boolean isLooseAssumed() {
        return looseAssumed;
    }

    public boolean isExcessPerishableWarning() {
        return excessPerishableWarning;
    }
}

