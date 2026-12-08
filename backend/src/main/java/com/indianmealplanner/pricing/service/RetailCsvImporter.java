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
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Imports Department of Consumer Affairs daily retail price CSV exports into GOVT_RETAIL observations.
 */
@Service
public class RetailCsvImporter {

    private static final Set<String> REQUIRED_COLUMNS = Set.of(
            "observed_at",
            "state",
            "center",
            "commodity",
            "unit",
            "retail_price_rs");

    private static final List<DateTimeFormatter> DATE_FORMATS = List.of(
            DateTimeFormatter.ISO_LOCAL_DATE,
            DateTimeFormatter.ofPattern("dd/MM/yyyy"),
            DateTimeFormatter.ofPattern("dd-MM-yyyy"));

    private static final Pattern UNIT_WITH_QUANTITY = Pattern.compile("^(\\d+(?:\\.\\d+)?)\\s*([a-zA-Z]+)$");

    private final AliasResolutionService aliasResolutionService;
    private final LocationService locationService;
    private final PriceObservationRepository observationRepository;
    private final ImportRunService importRunService;

    public RetailCsvImporter(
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
        ImportRun run = importRunService.startRun("govt-retail-csv-import", PriceSourceType.GOVT_RETAIL.name());
        int read = 0;
        int inserted = 0;
        int skipped = 0;
        int unmapped = 0;
        ImportRunService.UnmappedAccumulator unmappedItems =
                new ImportRunService.UnmappedAccumulator(PriceSourceType.GOVT_RETAIL.name());

        try (CSVParser parser = CsvUtils.openCsv(csvPath, REQUIRED_COLUMNS)) {
            for (CSVRecord record : parser) {
                read++;
                String commodity = CsvUtils.requireText(record, "commodity");
                Optional<Ingredient> ingredientOpt = aliasResolutionService.resolve(commodity);
                if (ingredientOpt.isEmpty()) {
                    unmapped++;
                    unmappedItems.record(null, commodity, CsvUtils.optionalText(record, "center"));
                    continue;
                }
                Ingredient ingredient = ingredientOpt.get();

                String state = CsvUtils.requireText(record, "state");
                String center = CsvUtils.optionalText(record, "center");
                Location location = "NATIONAL".equalsIgnoreCase(state)
                        ? null
                        : locationService.findOrCreate(state, center != null ? center : "", "");

                LocalDate observedAt = parseDate(CsvUtils.requireText(record, "observed_at"), record.getRecordNumber());
                int packageQtyG = parseRetailUnitGrams(
                        CsvUtils.requireText(record, "unit"),
                        ingredient.getDensityGPerMl());
                int pricePaise = PriceConversionUtils.rupeesToPaise(
                        new BigDecimal(CsvUtils.requireText(record, "retail_price_rs")));
                int pricePerKgPaise = PriceConversionUtils.computePricePerKgPaise(pricePaise, packageQtyG);

                String sourceRef = Optional.ofNullable(CsvUtils.optionalText(record, "source_ref"))
                        .orElse("consumeraffairs:" + commodity.toLowerCase(java.util.Locale.ROOT));
                Long locationId = location != null ? location.getId() : null;

                if (observationRepository.existsObservation(
                        ingredient.getId(),
                        PriceSourceType.GOVT_RETAIL,
                        locationId,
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
                        PriceSourceType.GOVT_RETAIL,
                        observedAt,
                        sourceRef,
                        null,
                        true,
                        run));
                inserted++;
            }

            return importRunService.completeRun(
                    run.getId(),
                    new ImportCounts(read, inserted, skipped, unmapped),
                    unmappedItems.values());
        } catch (Exception ex) {
            importRunService.failRun(run.getId(), new ImportCounts(read, inserted, skipped, unmapped), ex);
            throw new IllegalStateException("Retail CSV import failed: " + ex.getMessage(), ex);
        }
    }

    private static int parseRetailUnitGrams(String rawUnit, BigDecimal densityGPerMl) {
        String trimmed = rawUnit.trim();
        Matcher matcher = UNIT_WITH_QUANTITY.matcher(trimmed);
        if (matcher.matches()) {
            return PriceConversionUtils.toGrams(
                    new BigDecimal(matcher.group(1)),
                    matcher.group(2),
                    densityGPerMl);
        }
        return PriceConversionUtils.toGrams(BigDecimal.ONE, trimmed, densityGPerMl);
    }

    private static LocalDate parseDate(String raw, long rowNum) {
        for (DateTimeFormatter formatter : DATE_FORMATS) {
            try {
                return LocalDate.parse(raw, formatter);
            } catch (DateTimeParseException ignored) {
                // try next format
            }
        }
        throw new IllegalArgumentException(
                "Row %d has invalid observed_at date '%s'".formatted(rowNum, raw));
    }
}

