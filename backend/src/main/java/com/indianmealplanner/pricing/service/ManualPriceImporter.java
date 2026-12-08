package com.indianmealplanner.pricing.service;

import com.indianmealplanner.common.ingestion.CsvUtils;
import com.indianmealplanner.common.ingestion.ImportCounts;
import com.indianmealplanner.common.ingestion.ImportRun;
import com.indianmealplanner.common.ingestion.ImportRunService;
import com.indianmealplanner.ingredient.model.Ingredient;
import com.indianmealplanner.ingredient.service.AliasResolutionService;
import com.indianmealplanner.pricing.model.Location;
import com.indianmealplanner.pricing.model.PriceObservation;
import com.indianmealplanner.pricing.model.PriceSourceType;
import com.indianmealplanner.pricing.repository.PriceObservationRepository;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Optional;
import java.util.Set;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Imports store-collected prices (paneer, spices, packaged goods, eggs, etc.) as MANUAL observations.
 */
@Service
public class ManualPriceImporter {

    private static final Set<String> REQUIRED_COLUMNS = Set.of(
            "ingredient_name",
            "store_name",
            "state",
            "district",
            "observed_at",
            "package_qty",
            "package_unit",
            "price_rs");

    private final AliasResolutionService aliasResolutionService;
    private final LocationService locationService;
    private final PriceObservationRepository observationRepository;
    private final ImportRunService importRunService;

    public ManualPriceImporter(
            AliasResolutionService aliasResolutionService,
            LocationService locationService,
            PriceObservationRepository observationRepository,
            ImportRunService importRunService) {
        this.aliasResolutionService = aliasResolutionService;
        this.locationService = locationService;
        this.observationRepository = observationRepository;
        this.importRunService = importRunService;
    }

    @Transactional
    public ImportRun importCsv(Path csvPath) {
        ImportRun run = importRunService.startRun("manual-price-import", PriceSourceType.MANUAL.name());
        int read = 0;
        int inserted = 0;
        int skipped = 0;
        int unmapped = 0;
        ImportRunService.UnmappedAccumulator unmappedItems =
                new ImportRunService.UnmappedAccumulator(PriceSourceType.MANUAL.name());

        try (CSVParser parser = CsvUtils.openCsv(csvPath, REQUIRED_COLUMNS)) {
            for (CSVRecord record : parser) {
                read++;
                String ingredientRaw = CsvUtils.requireText(record, "ingredient_name");
                Optional<Ingredient> ingredientOpt = aliasResolutionService.resolve(ingredientRaw);
                if (ingredientOpt.isEmpty()) {
                    unmapped++;
                    unmappedItems.record(null, ingredientRaw, CsvUtils.optionalText(record, "store_name"));
                    continue;
                }
                Ingredient ingredient = ingredientOpt.get();

                String storeName = CsvUtils.requireText(record, "store_name");
                String state = CsvUtils.requireText(record, "state");
                String district = CsvUtils.optionalText(record, "district");
                Location location = locationService.findOrCreate(state, district, "");

                LocalDate observedAt = LocalDate.parse(CsvUtils.requireText(record, "observed_at"));
                BigDecimal packageQty = new BigDecimal(CsvUtils.requireText(record, "package_qty"));
                String packageUnit = CsvUtils.requireText(record, "package_unit");
                int packageQtyG = PriceConversionUtils.toGrams(
                        packageQty, packageUnit, ingredient.getDensityGPerMl());

                int pricePaise = PriceConversionUtils.rupeesToPaise(
                        new BigDecimal(CsvUtils.requireText(record, "price_rs")));
                int pricePerKgPaise = PriceConversionUtils.computePricePerKgPaise(pricePaise, packageQtyG);

                String sourceRef = "manual:" + storeName + ":" + packageQty.stripTrailingZeros().toPlainString()
                        + packageUnit;
                boolean verified = record.isMapped("verified")
                        && CsvUtils.optionalText(record, "verified") != null
                        ? CsvUtils.requireStrictBoolean(record, "verified")
                        : true;

                if (observationRepository.existsObservation(
                        ingredient.getId(),
                        PriceSourceType.MANUAL,
                        location.getId(),
                        observedAt,
                        sourceRef)) {
                    skipped++;
                    continue;
                }

                observationRepository.save(new PriceObservation(
                        ingredient,
                        location,
                        packageQtyG,
                        pricePaise,
                        pricePerKgPaise,
                        PriceSourceType.MANUAL,
                        observedAt,
                        sourceRef,
                        storeName,
                        verified,
                        run));
                inserted++;
            }

            return importRunService.completeRun(
                    run.getId(),
                    new ImportCounts(read, inserted, skipped, unmapped),
                    unmappedItems.values());
        } catch (Exception ex) {
            importRunService.failRun(run.getId(), new ImportCounts(read, inserted, skipped, unmapped), ex);
            throw new IllegalStateException("Manual price import failed: " + ex.getMessage(), ex);
        }
    }
}

