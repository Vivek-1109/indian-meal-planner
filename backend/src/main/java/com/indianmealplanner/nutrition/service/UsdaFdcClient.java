package com.indianmealplanner.nutrition.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.indianmealplanner.common.http.HttpRetryExecutor;
import com.indianmealplanner.common.ingestion.DataImportProperties;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * HTTP client for the USDA FoodData Central food detail endpoint with retries on transient errors.
 */
@Component
public class UsdaFdcClient {

    private static final Map<String, String> USDA_NUMBER_TO_CODE = Map.of(
            "208", "ENERGY_KCAL",
            "203", "PROTEIN_G",
            "205", "CARB_G",
            "204", "FAT_G",
            "291", "FIBER_G",
            "301", "CALCIUM_MG",
            "303", "IRON_MG",
            "307", "SODIUM_MG",
            "401", "VITAMIN_C_MG",
            "306", "POTASSIUM_MG");

    private final RestClient restClient;
    private final DataImportProperties.UsdaProperties props;
    private final HttpRetryExecutor retryExecutor;

    public UsdaFdcClient(
            RestClient.Builder restClientBuilder,
            DataImportProperties importProperties,
            HttpRetryExecutor retryExecutor) {
        this.props = importProperties.usda();
        this.restClient = restClientBuilder.baseUrl(props.baseUrl()).build();
        this.retryExecutor = retryExecutor;
    }

    public UsdaFoodDetail fetchFood(String fdcId) {
        if (props.apiKey() == null || props.apiKey().isBlank()) {
            throw new IllegalStateException("USDA_FDC_API_KEY must be configured to call FoodData Central");
        }

        JsonNode root = retryExecutor.executeWithRetry(
                "USDA FDC food/" + fdcId,
                props.maxRetries(),
                props.initialBackoffMs(),
                () -> restClient.get()
                        .uri("/fdc/v1/food/{fdcId}", fdcId)
                        .header("X-Api-Key", props.apiKey())
                        .retrieve()
                        .body(JsonNode.class));

        if (root == null) {
            throw new IllegalStateException("Empty response from USDA FoodData Central for fdcId " + fdcId);
        }

        String description = root.path("description").asText("");
        Map<String, BigDecimal> nutrients = new LinkedHashMap<>();

        JsonNode foodNutrients = root.path("foodNutrients");
        if (foodNutrients.isArray()) {
            for (JsonNode entry : foodNutrients) {
                JsonNode nutrientNode = entry.path("nutrient");
                String number = nutrientNode.path("number").asText("");
                String unitName = nutrientNode.path("unitName").asText("");
                String canonicalCode = USDA_NUMBER_TO_CODE.get(number);
                if (canonicalCode == null) {
                    continue;
                }
                // FDC returns energy in both kcal and kJ under different numbers; verify unit for 208.
                if ("208".equals(number) && !"kcal".equalsIgnoreCase(unitName)) {
                    continue;
                }
                if (entry.hasNonNull("amount")) {
                    BigDecimal amount = entry.path("amount").decimalValue();
                    if (amount.compareTo(BigDecimal.ZERO) >= 0) {
                        nutrients.put(canonicalCode, amount);
                    }
                }
            }
        }

        return new UsdaFoodDetail(fdcId, description, nutrients);
    }

    public record UsdaFoodDetail(
            String fdcId,
            String description,
            Map<String, BigDecimal> nutrientsPer100g) {
    }
}

