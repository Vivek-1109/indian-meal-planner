package com.indianmealplanner.pricing.service;

import com.indianmealplanner.common.ingestion.DataImportProperties;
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
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Imports Agmarknet wholesale mandi modal prices (Rs/quintal -> paise/kg) across configured states/commodities.
 */
@Service
public class AgmarknetImporter {

    private static final DateTimeFormatter ARRIVAL_DATE_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final AgmarknetApiClient apiClient;
    private final DataImportProperties.AgmarknetProperties props;
    private final AliasResolutionService aliasResolutionService;
    private final LocationService locationService;
    private final PriceObservationRepository observationRepository;
    private final ImportRunService importRunService;

    public AgmarknetImporter(
            AgmarknetApiClient apiClient,
            DataImportProperties importProperties,
            AliasResolutionService aliasResolutionService,
            LocationService locationService,
            PriceObservationRepository observationRepository,
            ImportRunService importRunService) {
        this.apiClient = apiClient;
        this.props = importProperties.agmarknet();
        this.aliasResolutionService = aliasResolutionService;
        this.locationService = locationService;
        this.observationRepository = observationRepository;
        this.importRunService = importRunService;
    }

    @Transactional
    public ImportRun importConfiguredMarkets() {
        return importMarkets(props.states(), props.commodities());
    }

    @Transactional
    public ImportRun importMarkets(List<String> states, List<String> commodities) {
        ImportRun run = importRunService.startRun("agmarknet-mandi-import", PriceSourceType.MANDI.name());
        int read = 0;
        int inserted = 0;
        int skipped = 0;
        int unmapped = 0;
        ImportRunService.UnmappedAccumulator unmappedItems = new ImportRunService.UnmappedAccumulator("AGMARKNET");

        try {
            List<String> targetStates = (states == null || states.isEmpty()) ? List.of("") : states;
            List<String> targetCommodities = (commodities == null || commodities.isEmpty()) ? List.of("") : commodities;

            for (String state : targetStates) {
                for (String commodity : targetCommodities) {
                    int pageSize = Math.max(1, props.pageSize());
                    int maxPages = Math.max(1, props.maxPagesPerQuery());

                    for (int page = 0; page < maxPages; page++) {
                        int offset = page * pageSize;
                        AgmarknetApiClient.AgmarknetPage result = apiClient.fetchPage(state, commodity, pageSize, offset);
                        List<AgmarknetApiClient.AgmarknetRecord> records = result.records();
                        if (records.isEmpty()) {
                            break;
                        }

                        for (AgmarknetApiClient.AgmarknetRecord rec : records) {
                            read++;
                            Optional<Ingredient> ingredientOpt = aliasResolutionService.resolve(rec.commodity());
                            if (ingredientOpt.isEmpty()) {
                                unmapped++;
                                unmappedItems.record(null, rec.commodity(), rec.state() + "/" + rec.market());
                                continue;
                            }
                            if (rec.modalPriceRsPerQuintal() == null
                                    || rec.modalPriceRsPerQuintal().compareTo(BigDecimal.ZERO) <= 0
                                    || rec.state().isBlank()
                                    || rec.arrivalDate().isBlank()) {
                                skipped++;
                                continue;
                            }

                            Ingredient ingredient = ingredientOpt.get();
                            LocalDate observedAt = LocalDate.parse(rec.arrivalDate(), ARRIVAL_DATE_FORMAT);
                            Location location = locationService.findOrCreate(
                                    rec.state(), rec.district(), rec.market());

                            int pricePaise = PriceConversionUtils.quintalRsToPaise(rec.modalPriceRsPerQuintal());
                            int pricePerKgPaise = PriceConversionUtils.computePricePerKgPaise(
                                    pricePaise, PriceConversionUtils.GRAMS_PER_QUINTAL);
                            String sourceRef = buildSourceRef(rec.variety(), rec.grade());

                            if (observationRepository.existsObservation(
                                    ingredient.getId(),
                                    PriceSourceType.MANDI,
                                    location.getId(),
                                    observedAt,
                                    sourceRef)) {
                                skipped++;
                                continue;
                            }

                            observationRepository.save(new PriceObservation(
                                    ingredient,
                                    location,
                                    PriceConversionUtils.GRAMS_PER_QUINTAL,
                                    pricePaise,
                                    pricePerKgPaise,
                                    PriceSourceType.MANDI,
                                    observedAt,
                                    sourceRef,
                                    null,
                                    true,
                                    run));
                            inserted++;
                        }

                        if (records.size() < pageSize) {
                            break;
                        }
                    }
                }
            }

            return importRunService.completeRun(
                    run.getId(),
                    new ImportCounts(read, inserted, skipped, unmapped),
                    unmappedItems.values());
        } catch (Exception ex) {
            importRunService.failRun(run.getId(), new ImportCounts(read, inserted, skipped, unmapped), ex);
            throw new IllegalStateException("Agmarknet import failed: " + ex.getMessage(), ex);
        }
    }

    private static String buildSourceRef(String variety, String grade) {
        String v = variety == null || variety.isBlank() ? "standard" : variety.trim();
        String g = grade == null || grade.isBlank() ? "na" : grade.trim();
        return "agmarknet:variety=" + v + ":grade=" + g;
    }
}

