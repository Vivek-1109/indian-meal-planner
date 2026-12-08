package com.indianmealplanner.mealplan.dto;

import com.indianmealplanner.pricing.model.PlanningPriceSource;
import com.indianmealplanner.pricing.model.PriceConfidence;
import java.math.BigDecimal;
import java.util.List;

/**
 * Structured grocery list split into fresh and staple items, with both consumption and purchase costs and price ranges.
 */
public record GroceryListResponse(
        Long planId,
        long freshConsumptionCostPaise,
        long staplesConsumptionCostPaise,
        long totalConsumptionCostPaise,
        long freshPurchaseCostPaise,
        long staplesPurchaseCostPaise,
        long totalPurchaseCostPaise,
        Long totalConsumptionRangeLowPaise,
        Long totalConsumptionRangeHighPaise,
        Long totalPurchaseRangeLowPaise,
        Long totalPurchaseRangeHighPaise,
        boolean anyMissingPrice,
        List<GroceryItemDto> freshItems,
        List<GroceryItemDto> stapleItems) {

    public record GroceryItemDto(
            Long ingredientId,
            String ingredientName,
            BigDecimal qtyNeededG,
            BigDecimal alreadyHaveG,
            int qtyToBuyG,
            int packages,
            int packageSizeG,
            int purchaseCostPaise,
            int consumptionCostPaise,
            Integer priceRangeLowPurchasePaise,
            Integer priceRangeHighPurchasePaise,
            Integer priceRangeLowConsumptionPaise,
            Integer priceRangeHighConsumptionPaise,
            PlanningPriceSource priceSource,
            boolean priceMissing,
            PriceConfidence confidence,
            boolean staple,
            boolean looseAssumed,
            boolean excessPerishableWarning) {
    }
}

