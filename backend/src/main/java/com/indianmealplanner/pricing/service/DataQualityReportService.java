package com.indianmealplanner.pricing.service;

import com.indianmealplanner.common.ingestion.DataImportProperties;
import com.indianmealplanner.common.ingestion.ImportRun;
import com.indianmealplanner.common.ingestion.ImportRunRepository;
import com.indianmealplanner.common.ingestion.ImportUnmappedItem;
import com.indianmealplanner.common.ingestion.ImportUnmappedItemRepository;
import com.indianmealplanner.ingredient.model.Ingredient;
import com.indianmealplanner.ingredient.model.IngredientCategory;
import com.indianmealplanner.ingredient.repository.IngredientRepository;
import com.indianmealplanner.nutrition.model.NutritionBasis;
import com.indianmealplanner.nutrition.repository.IngredientNutritionRepository;
import com.indianmealplanner.pricing.dto.PlanningPriceResponse;
import com.indianmealplanner.pricing.model.PriceMarkupConfig;
import com.indianmealplanner.pricing.model.PriceObservation;
import com.indianmealplanner.pricing.model.PriceSourceType;
import com.indianmealplanner.pricing.repository.PriceMarkupConfigRepository;
import com.indianmealplanner.pricing.repository.PriceObservationRepository;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Generates and optionally saves the Markdown data quality report used as the Phase 2 exit check.
 */
@Service
@Transactional(readOnly = true)
public class DataQualityReportService {

    private final IngredientRepository ingredientRepository;
    private final IngredientNutritionRepository nutritionRepository;
    private final PriceObservationRepository priceObservationRepository;
    private final PriceMarkupConfigRepository markupConfigRepository;
    private final PriceService priceService;
    private final ImportRunRepository importRunRepository;
    private final ImportUnmappedItemRepository unmappedItemRepository;
    private final DataImportProperties importProperties;
    private final Clock clock;

    public DataQualityReportService(
            IngredientRepository ingredientRepository,
            IngredientNutritionRepository nutritionRepository,
            PriceObservationRepository priceObservationRepository,
            PriceMarkupConfigRepository markupConfigRepository,
            PriceService priceService,
            ImportRunRepository importRunRepository,
            ImportUnmappedItemRepository unmappedItemRepository,
            DataImportProperties importProperties,
            Clock clock) {
        this.ingredientRepository = ingredientRepository;
        this.nutritionRepository = nutritionRepository;
        this.priceObservationRepository = priceObservationRepository;
        this.markupConfigRepository = markupConfigRepository;
        this.priceService = priceService;
        this.importRunRepository = importRunRepository;
        this.unmappedItemRepository = unmappedItemRepository;
        this.importProperties = importProperties;
        this.clock = clock;
    }

    public String generateReportMarkdown() {
        LocalDate asOfDate = LocalDate.now(clock);
        List<Ingredient> allIngredients = ingredientRepository.findAllByOrderByNameAsc();
        Set<Long> rawNutritionIds = nutritionRepository.findDistinctIngredientIdsByBasis(NutritionBasis.RAW_EDIBLE);
        List<Ingredient> withoutAliases = ingredientRepository.findAllWithoutAliases();
        List<Ingredient> incompleteAllergens = ingredientRepository.findAllByAllergenDataCompleteFalseOrderByNameAsc();

        List<Ingredient> missingNutrition = allIngredients.stream()
                .filter(i -> !rawNutritionIds.contains(i.getId()))
                .toList();

        List<Ingredient> missingPlanningPrice = allIngredients.stream()
                .filter(i -> {
                    PlanningPriceResponse price = priceService.getPlanningPrice(i.getId(), null, asOfDate);
                    return price.priceMissing();
                })
                .toList();
        Set<Long> missingPriceIds = missingPlanningPrice.stream().map(Ingredient::getId).collect(Collectors.toSet());

        List<Ingredient> staplesAndVegetables = allIngredients.stream()
                .filter(i -> i.isStaple() || i.getCategory() == IngredientCategory.VEGETABLE)
                .toList();
        long pricedStaplesAndVeg = staplesAndVegetables.stream()
                .filter(i -> !missingPriceIds.contains(i.getId()))
                .count();

        int totalCount = allIngredients.size();
        double nutritionPct = totalCount == 0 ? 0.0 : (rawNutritionIds.size() * 100.0) / totalCount;
        double stapleVegPricePct = staplesAndVegetables.isEmpty()
                ? 0.0
                : (pricedStaplesAndVeg * 100.0) / staplesAndVegetables.size();

        List<PriceObservation> allPrices = priceObservationRepository.findAll();
        Map<PriceSourceType, AgeBreakdown> bySourceAndAge = computePriceBreakdown(allPrices, asOfDate);

        Set<IngredientCategory> configuredMarkups = markupConfigRepository.findAll().stream()
                .map(PriceMarkupConfig::getCategory)
                .collect(Collectors.toSet());
        List<IngredientCategory> missingMarkups = priceObservationRepository.findCategoriesWithMandiObservations()
                .stream()
                .filter(cat -> !configuredMarkups.contains(cat))
                .sorted()
                .toList();

        List<ImportUnmappedItem> unmappedItems = unmappedItemRepository.findFromLatestSucceededRuns();
        List<ImportRun> recentRuns = importRunRepository.findTop20ByOrderByStartedAtDescIdDesc();

        StringBuilder md = new StringBuilder();
        md.append("# Phase 2 Data Quality Report\n\n");
        md.append("- Generated on: `").append(asOfDate).append("`\n");
        md.append("- Total ingredients: **").append(totalCount).append("** (target: >= 250)\n");
        md.append(String.format(
                "- Ingredients with RAW_EDIBLE nutrition: **%d / %d (%.1f%%)** (target: >= 90%%)%n",
                rawNutritionIds.size(), totalCount, nutritionPct));
        md.append(String.format(
                "- Staples & vegetables with planning price: **%d / %d (%.1f%%)** (target: >= 80%%)%n",
                pricedStaplesAndVeg, staplesAndVegetables.size(), stapleVegPricePct));
        md.append("- Ingredients without aliases: **").append(withoutAliases.size()).append("**\n");
        md.append("- Ingredients with incomplete allergen data: **")
                .append(incompleteAllergens.size()).append("**\n\n");

        appendPriceBreakdownSection(md, bySourceAndAge);
        appendMissingMarkupsSection(md, missingMarkups);
        appendIngredientListSection(md, "Ingredients Missing Planning Price", missingPlanningPrice);
        appendIngredientListSection(md, "Ingredients Missing RAW_EDIBLE Nutrition", missingNutrition);
        appendIngredientListSection(md, "Ingredients Without Aliases", withoutAliases);
        appendIngredientListSection(md, "Ingredients With Incomplete Allergen Data", incompleteAllergens);
        appendUnmappedSection(md, unmappedItems);
        appendImportRunsSection(md, recentRuns);

        return md.toString();
    }

    public Path writeReportToConfiguredPath() throws IOException {
        Path outputPath = Path.of(importProperties.reportOutputPath());
        if (outputPath.getParent() != null) {
            Files.createDirectories(outputPath.getParent());
        }
        String markdown = generateReportMarkdown();
        Files.writeString(outputPath, markdown, StandardCharsets.UTF_8);
        return outputPath;
    }

    private static Map<PriceSourceType, AgeBreakdown> computePriceBreakdown(
            List<PriceObservation> observations, LocalDate asOfDate) {
        Map<PriceSourceType, AgeBreakdown> result = new EnumMap<>(PriceSourceType.class);
        for (PriceSourceType type : PriceSourceType.values()) {
            result.put(type, new AgeBreakdown());
        }
        for (PriceObservation obs : observations) {
            long ageDays = ChronoUnit.DAYS.between(obs.getObservedAt(), asOfDate);
            result.get(obs.getSourceType()).record(ageDays);
        }
        return result;
    }

    private static void appendPriceBreakdownSection(
            StringBuilder md, Map<PriceSourceType, AgeBreakdown> bySourceAndAge) {
        md.append("## Price Observations by Source and Age\n\n");
        md.append("| Source Type | <= 30d | 31-90d | > 90d | Total |\n");
        md.append("|---|---:|---:|---:|---:|\n");
        for (Map.Entry<PriceSourceType, AgeBreakdown> entry : bySourceAndAge.entrySet()) {
            AgeBreakdown b = entry.getValue();
            md.append(String.format("| %s | %d | %d | %d | %d |%n",
                    entry.getKey(), b.fresh, b.moderate, b.stale, b.total()));
        }
        md.append('\n');
    }

    private static void appendMissingMarkupsSection(StringBuilder md, List<IngredientCategory> missingMarkups) {
        md.append("## MANDI Categories Missing Wholesale-to-Retail Markup Config\n\n");
        if (missingMarkups.isEmpty()) {
            md.append("None.\n\n");
            return;
        }
        for (IngredientCategory cat : missingMarkups) {
            md.append("- ").append(cat).append('\n');
        }
        md.append('\n');
    }

    private static void appendIngredientListSection(
            StringBuilder md, String title, List<Ingredient> items) {
        md.append("## ").append(title).append(" (").append(items.size()).append(")\n\n");
        if (items.isEmpty()) {
            md.append("None.\n\n");
            return;
        }
        for (Ingredient item : items) {
            md.append("- ").append(item.getName())
                    .append(" (`").append(item.getCategory()).append("`)\n");
        }
        md.append('\n');
    }

    private static void appendUnmappedSection(StringBuilder md, List<ImportUnmappedItem> items) {
        md.append("## Unmapped External Foods and Commodities (Latest Succeeded Runs)\n\n");
        if (items.isEmpty()) {
            md.append("None.\n\n");
            return;
        }
        md.append("| Source | Code | Raw Name | Occurrences | Context |\n");
        md.append("|---|---|---|---:|---|\n");
        for (ImportUnmappedItem item : items) {
            md.append("| ").append(item.getSource())
                    .append(" | ").append(nullToDash(item.getExternalCode()))
                    .append(" | ").append(item.getRawName())
                    .append(" | ").append(item.getOccurrenceCount())
                    .append(" | ").append(nullToDash(item.getSampleContext()))
                    .append(" |\n");
        }
        md.append('\n');
    }

    private static void appendImportRunsSection(StringBuilder md, List<ImportRun> runs) {
        md.append("## Recent Import Runs\n\n");
        if (runs.isEmpty()) {
            md.append("No import runs recorded yet.\n");
            return;
        }
        md.append("| ID | Job | Source | Status | Read | Inserted | Skipped | Unmapped | Started |\n");
        md.append("|---:|---|---|---|---:|---:|---:|---:|---|\n");
        for (ImportRun r : runs) {
            md.append("| ").append(r.getId())
                    .append(" | ").append(r.getJobName())
                    .append(" | ").append(r.getSource())
                    .append(" | ").append(r.getStatus())
                    .append(" | ").append(r.getRowsRead())
                    .append(" | ").append(r.getRowsInserted())
                    .append(" | ").append(r.getRowsSkipped())
                    .append(" | ").append(r.getRowsUnmapped())
                    .append(" | ").append(r.getStartedAt())
                    .append(" |\n");
        }
    }

    private static String nullToDash(String value) {
        return value == null || value.isBlank() ? "-" : value;
    }

    private static final class AgeBreakdown {
        private int fresh;
        private int moderate;
        private int stale;

        void record(long ageDays) {
            if (ageDays <= 30) {
                fresh++;
            } else if (ageDays <= 90) {
                moderate++;
            } else {
                stale++;
            }
        }

        int total() {
            return fresh + moderate + stale;
        }
    }
}

