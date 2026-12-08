package com.indianmealplanner.pricing.controller;

import com.indianmealplanner.common.config.OpenApiConfig;
import com.indianmealplanner.pricing.dto.PlanningPriceResponse;
import com.indianmealplanner.pricing.model.Location;
import com.indianmealplanner.pricing.service.LocationService;
import com.indianmealplanner.pricing.service.PriceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.NotNull;
import java.time.Clock;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Authenticated planning price lookup endpoint honoring source reliability, freshness, and location policy.
 */
@RestController
@RequestMapping("/api/v1/prices")
@Validated
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
@Tag(name = "Prices", description = "Deterministic ingredient planning price selection")
public class PriceController {

    private final PriceService priceService;
    private final LocationService locationService;
    private final Clock clock;

    public PriceController(PriceService priceService, LocationService locationService, Clock clock) {
        this.priceService = priceService;
        this.locationService = locationService;
        this.clock = clock;
    }

    @GetMapping
    @Operation(summary = "Get planning price for an ingredient with source, range, age, and confidence")
    public PlanningPriceResponse getPlanningPrice(
            @RequestParam("ingredientId") @NotNull Long ingredientId,
            @RequestParam(value = "location", required = false) String location,
            @RequestParam(value = "asOfDate", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOfDate) {
        Long resolvedLocationId = locationService.resolveQueryLocation(location)
                .map(Location::getId)
                .orElse(null);
        LocalDate effectiveDate = asOfDate != null ? asOfDate : LocalDate.now(clock);
        return priceService.getPlanningPrice(ingredientId, resolvedLocationId, effectiveDate);
    }
}

