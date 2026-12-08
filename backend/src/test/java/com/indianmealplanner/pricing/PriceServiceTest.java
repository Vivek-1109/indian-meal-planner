package com.indianmealplanner.pricing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.indianmealplanner.common.ingestion.ImportRun;
import com.indianmealplanner.ingredient.model.BaseUnit;
import com.indianmealplanner.ingredient.model.Ingredient;
import com.indianmealplanner.ingredient.model.IngredientCategory;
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
import com.indianmealplanner.pricing.service.PriceService;
import java.lang.reflect.Field;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PriceServiceTest {

    private static final LocalDate AS_OF = LocalDate.of(2026, 12, 7);

    @Mock
    private IngredientQueryService ingredientQueryService;
    @Mock
    private LocationRepository locationRepository;
    @Mock
    private PriceObservationRepository observationRepository;
    @Mock
    private PriceMarkupConfigRepository markupRepository;

    private PriceService priceService;
    private ImportRun dummyRun;

    @BeforeEach
    void setUp() {
        priceService = new PriceService(
                ingredientQueryService, locationRepository, observationRepository, markupRepository);
        dummyRun = new ImportRun("test", "test", Instant.now());
    }

    @Test
    void respectsSourceReliabilityOrderAndNeverPicksCheapestAutomatically() throws Exception {
        Ingredient onion = createIngredient(1L, "onion", IngredientCategory.VEGETABLE);
        Location bengaluru = createLocation(10L, "Karnataka", "Bengaluru Urban", "");

        when(ingredientQueryService.getRequiredIngredient(1L)).thenReturn(onion);
        when(locationRepository.findById(10L)).thenReturn(Optional.of(bengaluru));
        when(markupRepository.findAll()).thenReturn(List.of(
                new PriceMarkupConfig(IngredientCategory.VEGETABLE, 30, "test")));

        // Cheaper USER_ENTERED (Rs 15/kg) and MANDI_ADJUSTED (Rs 26/kg) must lose to GOVT_RETAIL (Rs 42/kg)
        PriceObservation userEntered = obs(1L, onion, bengaluru, 1_500, PriceSourceType.USER_ENTERED, AS_OF.minusDays(1));
        PriceObservation mandi = obs(2L, onion, bengaluru, 2_000, PriceSourceType.MANDI, AS_OF.minusDays(1));
        PriceObservation manual = obs(3L, onion, bengaluru, 3_800, PriceSourceType.MANUAL, AS_OF.minusDays(2));
        PriceObservation govtRetail = obs(4L, onion, bengaluru, 4_200, PriceSourceType.GOVT_RETAIL, AS_OF.minusDays(5));

        when(observationRepository.findAllForIngredientUpTo(1L, AS_OF))
                .thenReturn(List.of(userEntered, mandi, manual, govtRetail));

        PlanningPriceResponse result = priceService.getPlanningPrice(1L, 10L, AS_OF);

        assertThat(result.sourceType()).isEqualTo(PlanningPriceSource.GOVT_RETAIL);
        assertThat(result.pricePerKgPaise()).isEqualTo(4_200);
        assertThat(result.confidence()).isEqualTo(PriceConfidence.HIGH);
        assertThat(result.locationScope()).isEqualTo(LocationMatchScope.DISTRICT);
        assertThat(result.ageDays()).isEqualTo(5L);
    }

    @Test
    void appliesFreshnessConfidencePenaltiesAt31And91Days() throws Exception {
        Ingredient dal = createIngredient(2L, "toor dal", IngredientCategory.PULSE_DAL);
        when(ingredientQueryService.getRequiredIngredient(2L)).thenReturn(dal);
        when(markupRepository.findAll()).thenReturn(List.of());

        // 45 days old MANUAL -> HIGH degrades to MEDIUM
        PriceObservation manual45 = obs(10L, dal, null, 14_500, PriceSourceType.MANUAL, AS_OF.minusDays(45));
        when(observationRepository.findAllForIngredientUpTo(2L, AS_OF)).thenReturn(List.of(manual45));

        PlanningPriceResponse mediumResult = priceService.getPlanningPrice(2L, null, AS_OF);
        assertThat(mediumResult.confidence()).isEqualTo(PriceConfidence.MEDIUM);
        assertThat(mediumResult.ageDays()).isEqualTo(45L);

        // 95 days old GOVT_RETAIL -> LOW
        PriceObservation retail95 = obs(11L, dal, null, 14_000, PriceSourceType.GOVT_RETAIL, AS_OF.minusDays(95));
        when(observationRepository.findAllForIngredientUpTo(2L, AS_OF)).thenReturn(List.of(retail95));

        PlanningPriceResponse lowResult = priceService.getPlanningPrice(2L, null, AS_OF);
        assertThat(lowResult.confidence()).isEqualTo(PriceConfidence.LOW);
        assertThat(lowResult.ageDays()).isEqualTo(95L);
    }

    @Test
    void prefersDistrictThenStateThenNationalAndAppliesMandiMarkup() throws Exception {
        Ingredient tomato = createIngredient(3L, "tomato", IngredientCategory.VEGETABLE);
        Location userDistrict = createLocation(20L, "Karnataka", "Bengaluru Urban", "");
        Location stateOtherDistrict = createLocation(21L, "Karnataka", "Mysuru", "Mysuru APMC");

        when(ingredientQueryService.getRequiredIngredient(3L)).thenReturn(tomato);
        when(locationRepository.findById(20L)).thenReturn(Optional.of(userDistrict));
        when(markupRepository.findAll()).thenReturn(List.of(
                new PriceMarkupConfig(IngredientCategory.VEGETABLE, 40, "test")));

        PriceObservation national = obs(20L, tomato, null, 2_000, PriceSourceType.MANDI, AS_OF.minusDays(1));
        PriceObservation stateLevel = obs(21L, tomato, stateOtherDistrict, 2_500, PriceSourceType.MANDI, AS_OF.minusDays(2));

        when(observationRepository.findAllForIngredientUpTo(3L, AS_OF))
                .thenReturn(List.of(national, stateLevel));

        PlanningPriceResponse result = priceService.getPlanningPrice(3L, 20L, AS_OF);

        assertThat(result.sourceType()).isEqualTo(PlanningPriceSource.MANDI_ADJUSTED);
        assertThat(result.locationScope()).isEqualTo(LocationMatchScope.STATE);
        // 2500 paise/kg * 1.40 = 3500 paise/kg
        assertThat(result.pricePerKgPaise()).isEqualTo(3_500);
        assertThat(result.confidence()).isEqualTo(PriceConfidence.MEDIUM);
    }

    @Test
    void skipsMandiWhenMarkupUnconfiguredAndReturnsCategoryRangeWithConfidenceNone() throws Exception {
        Ingredient okra = createIngredient(4L, "okra", IngredientCategory.VEGETABLE);
        Ingredient potato = createIngredient(5L, "potato", IngredientCategory.VEGETABLE);
        Ingredient onion = createIngredient(6L, "onion", IngredientCategory.VEGETABLE);

        when(ingredientQueryService.getRequiredIngredient(4L)).thenReturn(okra);
        when(markupRepository.findAll()).thenReturn(List.of()); // no markup config for VEGETABLE

        // Unconfigured MANDI on okra must NOT be used as MANDI_ADJUSTED
        PriceObservation okraMandi = obs(30L, okra, null, 3_000, PriceSourceType.MANDI, AS_OF.minusDays(1));
        when(observationRepository.findAllForIngredientUpTo(4L, AS_OF)).thenReturn(List.of(okraMandi));

        PriceObservation potatoRetail = obs(31L, potato, null, 3_000, PriceSourceType.GOVT_RETAIL, AS_OF.minusDays(2));
        PriceObservation onionRetail = obs(32L, onion, null, 4_500, PriceSourceType.GOVT_RETAIL, AS_OF.minusDays(2));
        when(observationRepository.findAllByCategoryUpTo(IngredientCategory.VEGETABLE, AS_OF))
                .thenReturn(List.of(okraMandi, potatoRetail, onionRetail));

        PlanningPriceResponse fallback = priceService.getPlanningPrice(4L, null, AS_OF);

        assertThat(fallback.pricePerKgPaise()).isNull();
        assertThat(fallback.priceMissing()).isTrue();
        assertThat(fallback.estimatedFromCategory()).isTrue();
        assertThat(fallback.confidence()).isEqualTo(PriceConfidence.NONE);
        assertThat(fallback.sourceType()).isEqualTo(PlanningPriceSource.CATEGORY_MEDIAN_FALLBACK);
        assertThat(fallback.rangeLowPaisePerKg()).isEqualTo(3_000);
        assertThat(fallback.rangeHighPaisePerKg()).isEqualTo(4_500);
    }

    private PriceObservation obs(
            Long id,
            Ingredient ing,
            Location loc,
            int perKgPaise,
            PriceSourceType sourceType,
            LocalDate observedAt) throws Exception {
        PriceObservation obs = new PriceObservation(
                ing, loc, 1_000, perKgPaise, perKgPaise, sourceType, observedAt, "ref-" + id, null, true, dummyRun);
        setField(obs, "id", id);
        return obs;
    }

    private static Ingredient createIngredient(Long id, String name, IngredientCategory cat) throws Exception {
        Ingredient ing = new Ingredient(
                name, cat, BaseUnit.GRAM, null, (short) 100, false, true, 7, List.of(), true);
        setField(ing, "id", id);
        return ing;
    }

    private static Location createLocation(Long id, String state, String district, String market) throws Exception {
        Location loc = new Location(state, district, market);
        setField(loc, "id", id);
        return loc;
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }
}

