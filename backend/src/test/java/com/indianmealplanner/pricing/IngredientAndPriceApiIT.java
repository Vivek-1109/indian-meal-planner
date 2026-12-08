package com.indianmealplanner.pricing;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.indianmealplanner.auth.dto.RegisterRequest;
import com.indianmealplanner.ingredient.model.Ingredient;
import com.indianmealplanner.ingredient.repository.IngredientRepository;
import com.indianmealplanner.ingredient.service.IngredientSeedImporter;
import com.indianmealplanner.pricing.service.ManualPriceImporter;
import com.indianmealplanner.pricing.service.RetailCsvImporter;
import com.indianmealplanner.support.IntegrationTestBase;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

class IngredientAndPriceApiIT extends IntegrationTestBase {

    private static final Path FIXTURES = Path.of("src/test/resources/fixtures");

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private IngredientSeedImporter ingredientSeedImporter;
    @Autowired
    private RetailCsvImporter retailCsvImporter;
    @Autowired
    private ManualPriceImporter manualPriceImporter;
    @Autowired
    private IngredientRepository ingredientRepository;

    @BeforeEach
    void setupFixtures() {
        jdbcTemplate.execute("""
                TRUNCATE TABLE
                    price_observations,
                    price_markup_config,
                    import_unmapped_items,
                    import_runs,
                    locations,
                    ingredient_nutrition,
                    ingredient_aliases,
                    ingredients
                RESTART IDENTITY CASCADE
                """);
        ingredientSeedImporter.importIngredients(FIXTURES.resolve("ingredients.csv"));
        ingredientSeedImporter.importAliases(FIXTURES.resolve("aliases.csv"));
        retailCsvImporter.importCsv(FIXTURES.resolve("retail_consumeraffairs.csv"));
        manualPriceImporter.importCsv(FIXTURES.resolve("manual_prices.csv"));
    }

    @Test
    void endpointsRequireAuthenticationAndReturnIngredientsAndPrices() throws Exception {
        mockMvc.perform(get("/api/v1/ingredients").param("q", "jeera"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/prices").param("ingredientId", "1"))
                .andExpect(status().isUnauthorized());

        String token = registerAndGetToken("phase2.api@example.com", "Phase Two User");

        mockMvc.perform(get("/api/v1/ingredients")
                        .param("q", "jeera")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].name").value("cumin seeds"))
                .andExpect(jsonPath("$[0].aliases[*].alias", hasItem("jeera")));

        Ingredient onion = ingredientRepository.findByName("onion").orElseThrow();
        mockMvc.perform(get("/api/v1/prices")
                        .param("ingredientId", String.valueOf(onion.getId()))
                        .param("location", "Bengaluru")
                        .param("asOfDate", "2026-12-07")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ingredientName").value("onion"))
                .andExpect(jsonPath("$.pricePerKgPaise").value(4200))
                .andExpect(jsonPath("$.sourceType").value("GOVT_RETAIL"))
                .andExpect(jsonPath("$.locationScope").value("DISTRICT"))
                .andExpect(jsonPath("$.confidence").value("HIGH"))
                .andExpect(jsonPath("$.priceMissing").value(false));

        // fenugreek leaves has no price observation -> category fallback range with NONE confidence
        Ingredient methi = ingredientRepository.findByName("fenugreek leaves").orElseThrow();
        mockMvc.perform(get("/api/v1/prices")
                        .param("ingredientId", String.valueOf(methi.getId()))
                        .param("asOfDate", "2026-12-07")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pricePerKgPaise").value(nullValue()))
                .andExpect(jsonPath("$.confidence").value("NONE"))
                .andExpect(jsonPath("$.priceMissing").value(true))
                .andExpect(jsonPath("$.estimatedFromCategory").value(true))
                .andExpect(jsonPath("$.rangeLowPaisePerKg").value(3600))
                .andExpect(jsonPath("$.rangeHighPaisePerKg").value(4200));
    }

    private String registerAndGetToken(String email, String fullName) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new RegisterRequest(email, "StrongPass123", fullName))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .get("accessToken")
                .asText();
    }
}

