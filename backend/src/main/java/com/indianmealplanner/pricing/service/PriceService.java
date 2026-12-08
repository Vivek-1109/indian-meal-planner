package com.indianmealplanner.pricing.service;

import com.indianmealplanner.ingredient.model.Ingredient;
import com.indianmealplanner.ingredient.service.IngredientQueryService;
import com.indianmealplanner.pricing.dto.PlanningPriceResponse;
import com.indianmealplanner.pricing.model.Location;
import com.indianmealplanner.pricing.model.LocationMatchScope;
import com.indianmealplanner.pricing.model.PlanningPriceSource;
import com.indianmealplanner.pricing.model.PriceConfidence;
import com.indianmealplanner.pricing.model.PriceMarkupConfig;
import com.indianmealplanner.pricing.model.PriceObservation;
import com.indianmealplanner.pricing.model.PriceSourceType;
import com.indianmealplanner.pricing.repository.LocationRepository;
import com.indianmealplanner.pricing.repository.PriceMarkupConfigRepository;
import com.indianmealplanner.pricing.repository.PriceObservationRepository;
import com.indianmealplanner.common.error.ResourceNotFoundException;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Selects deterministic planning prices according to reliability, freshness, and location policy.
 */
@Service
@Transactional(readOnly = true)
public class PriceService {

    private static final int STALE_AFTER_DAYS = 30;
    private static final int VERY_STALE_AFTER_DAYS = 90;

    private static final Map<PlanningPriceSource, Integer> SOURCE_PRIORITY = Map.of(
            PlanningPriceSource.GOVT_RETAIL, 0,
            PlanningPriceSource.VENDOR_VERIFIED, 1,
            PlanningPriceSource.MANUAL, 2,
            PlanningPriceSource.MANDI_ADJUSTED, 3,
            PlanningPriceSource.USER_ENTERED, 4,
            PlanningPriceSource.CATEGORY_MEDIAN_FALLBACK, 5);

    private final IngredientQueryService ingredientQueryService;
    private final LocationRepository locationRepository;
    private final PriceObservationRepository observationRepository;
    private final PriceMarkupConfigRepository markupConfigRepository;

    public PriceService(
            IngredientQueryService ingredientQueryService,
            LocationRepository locationRepository,
            PriceObservationRepository observationRepository,
            PriceMarkupConfigRepository markupConfigRepository) {
        this.ingredientQueryService = ingredientQueryService;
        this.locationRepository = locationRepository;
        this.observationRepository = observationRepository;
        this.markupConfigRepository = markupConfigRepository;
    }

    public PlanningPriceResponse getPlanningPrice(Long ingredientId, Long locationId, LocalDate asOfDate) {
        if (asOfDate == null) {
            throw new IllegalArgumentException("asOfDate must not be null");
        }
        Ingredient ingredient = ingredientQueryService.getRequiredIngredient(ingredientId);
        Location requestedLocation = locationId != null
                ? locationRepository.findById(locationId)
                        .orElseThrow(() -> new ResourceNotFoundException("Location not found: " + locationId))
                : null;

        Map<com.indianmealplanner.ingredient.model.IngredientCategory, PriceMarkupConfig> markups =
                loadMarkupsByCategory();

        List<PriceObservation> rawObservations = observationRepository.findAllForIngredientUpTo(ingredientId, asOfDate);
        List<EffectiveCandidate> candidates = new ArrayList<>();
        for (PriceObservation obs : rawObservations) {
            toEffectiveCandidate(obs, ingredient, requestedLocation, asOfDate, markups)
                    .ifPresent(candidates::add);
        }

        if (candidates.isEmpty()) {
            return buildCategoryFallback(ingredient, locationId, asOfDate, markups);
        }

        boolean hasNonVeryStale = candidates.stream().anyMatch(c -> c.ageDays() <= VERY_STALE_AFTER_DAYS);
        List<EffectiveCandidate> eligiblePool = hasNonVeryStale
                ? candidates.stream().filter(c -> c.ageDays() <= VERY_STALE_AFTER_DAYS).toList()
                : candidates;

        EffectiveCandidate winner = eligiblePool.stream()
                .min(Comparator
                        .comparingInt((EffectiveCandidate c) -> SOURCE_PRIORITY.get(c.source()))
                        .thenComparingInt(c -> scopeRank(c.scope()))
                        .thenComparing(EffectiveCandidate::observedAt, Comparator.reverseOrder())
                        .thenComparingLong(EffectiveCandidate::observationId))
                .orElseThrow();

        // Group observations in the winning (source, scope) bucket for point median and 30-day spread
        List<EffectiveCandidate> sameBucket = eligiblePool.stream()
                .filter(c -> c.source() == winner.source() && c.scope() == winner.scope())
                .toList();

        LocalDate latestDate = winner.observedAt();
        List<Integer> latestDatePrices = sameBucket.stream()
                .filter(c -> c.observedAt().equals(latestDate))
                .map(EffectiveCandidate::effectivePricePerKgPaise)
                .sorted()
                .toList();

        LocalDate rangeCutoff = latestDate.minusDays(STALE_AFTER_DAYS);
        List<Integer> recentBucketPrices = sameBucket.stream()
                .filter(c -> !c.observedAt().isBefore(rangeCutoff))
                .map(EffectiveCandidate::effectivePricePerKgPaise)
                .sorted()
                .toList();

        int pointPrice = median(latestDatePrices);
        int rangeLow = recentBucketPrices.get(0);
        int rangeHigh = recentBucketPrices.get(recentBucketPrices.size() - 1);

        return new PlanningPriceResponse(
                ingredient.getId(),
                ingredient.getName(),
                locationId,
                winner.locationId(),
                asOfDate,
                pointPrice,
                rangeLow,
                rangeHigh,
                winner.source(),
                winner.scope(),
                latestDate,
                winner.ageDays(),
                winner.confidence(),
                false,
                false,
                winner.source() == PlanningPriceSource.MANDI_ADJUSTED
                        ? "Wholesale mandi price adjusted with category retail markup"
                        : null);
    }

    private PlanningPriceResponse buildCategoryFallback(
            Ingredient ingredient,
            Long locationId,
            LocalDate asOfDate,
            Map<com.indianmealplanner.ingredient.model.IngredientCategory, PriceMarkupConfig> markups) {
        List<PriceObservation> categoryObs = observationRepository.findAllByCategoryUpTo(ingredient.getCategory(), asOfDate);

        Map<Long, List<Integer>> perIngredientPrices = new LinkedHashMap<>();
        for (PriceObservation obs : categoryObs) {
            if (obs.getIngredient().getId().equals(ingredient.getId())) {
                continue;
            }
            Optional<EffectiveCandidate> candidate = toEffectiveCandidate(
                    obs, obs.getIngredient(), null, asOfDate, markups);
            candidate.ifPresent(c -> perIngredientPrices
                    .computeIfAbsent(obs.getIngredient().getId(), k -> new ArrayList<>())
                    .add(c.effectivePricePerKgPaise()));
        }

        List<Integer> ingredientMedians = perIngredientPrices.values().stream()
                .map(list -> {
                    list.sort(Integer::compareTo);
                    return median(list);
                })
                .sorted()
                .toList();

        Integer rangeLow = null;
        Integer rangeHigh = null;
        String note;
        if (ingredientMedians.isEmpty()) {
            note = "No price observations found for this ingredient or its category";
        } else if (ingredientMedians.size() < 4) {
            rangeLow = ingredientMedians.get(0);
            rangeHigh = ingredientMedians.get(ingredientMedians.size() - 1);
            note = "Estimated range from category min/max (" + ingredient.getCategory() + "); exact price unavailable";
        } else {
            int lowIdx = (ingredientMedians.size() - 1) / 4;
            int highIdx = (3 * (ingredientMedians.size() - 1)) / 4;
            rangeLow = ingredientMedians.get(lowIdx);
            rangeHigh = ingredientMedians.get(highIdx);
            note = "Estimated interquartile range around category median ("
                    + ingredient.getCategory()
                    + "); exact price unavailable";
        }

        return new PlanningPriceResponse(
                ingredient.getId(),
                ingredient.getName(),
                locationId,
                null,
                asOfDate,
                null,
                rangeLow,
                rangeHigh,
                PlanningPriceSource.CATEGORY_MEDIAN_FALLBACK,
                LocationMatchScope.CATEGORY_FALLBACK,
                null,
                null,
                PriceConfidence.NONE,
                true,
                true,
                note);
    }

    private Optional<EffectiveCandidate> toEffectiveCandidate(
            PriceObservation obs,
            Ingredient ingredient,
            Location requestedLocation,
            LocalDate asOfDate,
            Map<com.indianmealplanner.ingredient.model.IngredientCategory, PriceMarkupConfig> markups) {
        PlanningPriceSource effectiveSource;
        int effectivePricePerKg;
        PriceConfidence baseConfidence;

        if (obs.getSourceType() == PriceSourceType.MANDI) {
            PriceMarkupConfig markup = markups.get(ingredient.getCategory());
            if (markup == null) {
                return Optional.empty();
            }
            effectiveSource = PlanningPriceSource.MANDI_ADJUSTED;
            effectivePricePerKg = PriceConversionUtils.applyMarkupPct(
                    obs.getPricePerKgPaise(), markup.getMarkupPct());
            baseConfidence = PriceConfidence.MEDIUM;
        } else {
            effectiveSource = mapDirectSource(obs.getSourceType());
            effectivePricePerKg = obs.getPricePerKgPaise();
            baseConfidence = (obs.getSourceType() == PriceSourceType.USER_ENTERED)
                    ? PriceConfidence.MEDIUM
                    : PriceConfidence.HIGH;
        }

        long ageDays = ChronoUnit.DAYS.between(obs.getObservedAt(), asOfDate);
        PriceConfidence finalConfidence = applyFreshness(baseConfidence, ageDays);
        LocationMatchScope scope = resolveScope(requestedLocation, obs.getLocation());
        Long matchedLocId = obs.getLocation() != null ? obs.getLocation().getId() : null;

        return Optional.of(new EffectiveCandidate(
                obs.getId(),
                effectiveSource,
                effectivePricePerKg,
                obs.getObservedAt(),
                ageDays,
                finalConfidence,
                scope,
                matchedLocId));
    }

    private static PriceConfidence applyFreshness(PriceConfidence base, long ageDays) {
        if (ageDays > VERY_STALE_AFTER_DAYS) {
            return PriceConfidence.LOW;
        }
        if (ageDays > STALE_AFTER_DAYS) {
            return base.degradeOneLevel();
        }
        return base;
    }

    private static PlanningPriceSource mapDirectSource(PriceSourceType sourceType) {
        return switch (sourceType) {
            case GOVT_RETAIL -> PlanningPriceSource.GOVT_RETAIL;
            case VENDOR_VERIFIED -> PlanningPriceSource.VENDOR_VERIFIED;
            case MANUAL -> PlanningPriceSource.MANUAL;
            case USER_ENTERED -> PlanningPriceSource.USER_ENTERED;
            case MANDI -> PlanningPriceSource.MANDI_ADJUSTED;
        };
    }

    private static LocationMatchScope resolveScope(Location requested, Location observed) {
        if (observed == null) {
            return LocationMatchScope.NATIONAL;
        }
        if (requested == null) {
            return LocationMatchScope.CROSS_STATE;
        }
        if (!requested.getDistrict().isBlank()
                && observed.getState().equalsIgnoreCase(requested.getState())
                && observed.getDistrict().equalsIgnoreCase(requested.getDistrict())) {
            return LocationMatchScope.DISTRICT;
        }
        if (observed.getState().equalsIgnoreCase(requested.getState())) {
            return LocationMatchScope.STATE;
        }
        return LocationMatchScope.CROSS_STATE;
    }

    private static int scopeRank(LocationMatchScope scope) {
        return switch (scope) {
            case DISTRICT -> 0;
            case STATE -> 1;
            case NATIONAL -> 2;
            case CROSS_STATE -> 3;
            case CATEGORY_FALLBACK -> 4;
        };
    }

    private Map<com.indianmealplanner.ingredient.model.IngredientCategory, PriceMarkupConfig> loadMarkupsByCategory() {
        Map<com.indianmealplanner.ingredient.model.IngredientCategory, PriceMarkupConfig> map =
                new EnumMap<>(com.indianmealplanner.ingredient.model.IngredientCategory.class);
        for (PriceMarkupConfig config : markupConfigRepository.findAll()) {
            map.put(config.getCategory(), config);
        }
        return map;
    }

    static int median(List<Integer> sortedValues) {
        if (sortedValues.isEmpty()) {
            throw new IllegalArgumentException("Cannot compute median of empty list");
        }
        int n = sortedValues.size();
        if (n % 2 == 1) {
            return sortedValues.get(n / 2);
        }
        long sum = (long) sortedValues.get(n / 2 - 1) + sortedValues.get(n / 2);
        return (int) ((sum + 1L) / 2L);
    }

    private record EffectiveCandidate(
            Long observationId,
            PlanningPriceSource source,
            int effectivePricePerKgPaise,
            LocalDate observedAt,
            long ageDays,
            PriceConfidence confidence,
            LocationMatchScope scope,
            Long locationId) {
    }
}

