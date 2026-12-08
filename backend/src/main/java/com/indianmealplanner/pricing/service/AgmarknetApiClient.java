package com.indianmealplanner.pricing.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.indianmealplanner.common.http.HttpRetryExecutor;
import com.indianmealplanner.common.ingestion.DataImportProperties;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Paginated HTTP client for data.gov.in Agmarknet daily mandi price API with retry handling.
 */
@Component
public class AgmarknetApiClient {

    private final RestClient restClient;
    private final DataImportProperties.AgmarknetProperties props;
    private final HttpRetryExecutor retryExecutor;

    public AgmarknetApiClient(
            RestClient.Builder restClientBuilder,
            DataImportProperties importProperties,
            HttpRetryExecutor retryExecutor) {
        this.props = importProperties.agmarknet();
        this.restClient = restClientBuilder.baseUrl(props.baseUrl()).build();
        this.retryExecutor = retryExecutor;
    }

    public AgmarknetPage fetchPage(String state, String commodity, int limit, int offset) {
        if (props.apiKey() == null || props.apiKey().isBlank()) {
            throw new IllegalStateException("DATA_GOV_IN_API_KEY must be configured to call Agmarknet API");
        }

        JsonNode root = retryExecutor.executeWithRetry(
                "Agmarknet " + state + "/" + commodity + " offset=" + offset,
                props.maxRetries(),
                props.initialBackoffMs(),
                () -> restClient.get()
                        .uri(uriBuilder -> {
                            var builder = uriBuilder
                                    .path("/resource/{resourceId}")
                                    .queryParam("api-key", props.apiKey())
                                    .queryParam("format", "json")
                                    .queryParam("limit", limit)
                                    .queryParam("offset", offset);
                            if (state != null && !state.isBlank()) {
                                builder.queryParam("filters[state]", state);
                            }
                            if (commodity != null && !commodity.isBlank()) {
                                builder.queryParam("filters[commodity]", commodity);
                            }
                            return builder.build(props.resourceId());
                        })
                        .retrieve()
                        .body(JsonNode.class));

        if (root == null) {
            throw new IllegalStateException("Empty response from Agmarknet API");
        }

        int total = root.path("total").asInt(0);
        JsonNode recordsNode = root.path("records");
        List<AgmarknetRecord> records = new ArrayList<>();
        if (recordsNode.isArray()) {
            for (JsonNode item : recordsNode) {
                records.add(parseRecord(item));
            }
        }
        return new AgmarknetPage(total, records);
    }

    private static AgmarknetRecord parseRecord(JsonNode item) {
        return new AgmarknetRecord(
                findFieldText(item, "state", "State"),
                findFieldText(item, "district", "District"),
                findFieldText(item, "market", "Market"),
                findFieldText(item, "commodity", "Commodity"),
                findFieldText(item, "variety", "Variety"),
                findFieldText(item, "grade", "Grade"),
                findFieldText(item, "arrival_date", "Arrival_Date"),
                parseDecimalOrNull(findFieldText(item, "min_price", "Min_Price")),
                parseDecimalOrNull(findFieldText(item, "max_price", "Max_Price")),
                parseDecimalOrNull(findFieldText(item, "modal_price", "Modal_Price")));
    }

    private static String findFieldText(JsonNode node, String primary, String alternate) {
        if (node.hasNonNull(primary)) {
            return node.get(primary).asText().trim();
        }
        if (node.hasNonNull(alternate)) {
            return node.get(alternate).asText().trim();
        }
        Iterator<String> fieldNames = node.fieldNames();
        while (fieldNames.hasNext()) {
            String key = fieldNames.next();
            if (key.equalsIgnoreCase(primary) && !node.get(key).isNull()) {
                return node.get(key).asText().trim();
            }
        }
        return "";
    }

    private static BigDecimal parseDecimalOrNull(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return new BigDecimal(raw.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    public record AgmarknetPage(int total, List<AgmarknetRecord> records) {
    }

    public record AgmarknetRecord(
            String state,
            String district,
            String market,
            String commodity,
            String variety,
            String grade,
            String arrivalDate,
            BigDecimal minPriceRsPerQuintal,
            BigDecimal maxPriceRsPerQuintal,
            BigDecimal modalPriceRsPerQuintal) {
    }
}

