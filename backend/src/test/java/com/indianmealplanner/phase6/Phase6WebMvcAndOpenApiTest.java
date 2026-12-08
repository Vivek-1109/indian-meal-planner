package com.indianmealplanner.phase6;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.indianmealplanner.auth.controller.AuthController;
import com.indianmealplanner.auth.dto.RegisterRequest;
import com.indianmealplanner.auth.security.JwtAuthenticationFilter;
import com.indianmealplanner.auth.security.JwtService;
import com.indianmealplanner.auth.security.SecurityConfig;
import com.indianmealplanner.auth.security.SecurityProblemSupport;
import com.indianmealplanner.auth.service.AuthService;
import com.indianmealplanner.budget.controller.BudgetController;
import com.indianmealplanner.budget.dto.BudgetSummaryResponse;
import com.indianmealplanner.budget.service.BudgetLedgerService;
import com.indianmealplanner.common.config.AppCorsProperties;
import com.indianmealplanner.common.config.OpenApiConfig;
import com.indianmealplanner.common.config.TimeConfig;
import com.indianmealplanner.common.error.GlobalExceptionHandler;
import com.indianmealplanner.common.error.ProblemDetailFactory;
import com.indianmealplanner.dietary.controller.DietController;
import com.indianmealplanner.dietary.service.HouseholdDietService;
import com.indianmealplanner.household.controller.HouseholdController;
import com.indianmealplanner.household.service.HouseholdService;
import com.indianmealplanner.ingredient.controller.IngredientController;
import com.indianmealplanner.ingredient.service.IngredientQueryService;
import com.indianmealplanner.mealplan.controller.MealPlanController;
import com.indianmealplanner.mealplan.service.MealPlanService;
import com.indianmealplanner.pricing.controller.PriceController;
import com.indianmealplanner.pricing.service.LocationService;
import com.indianmealplanner.pricing.service.PriceService;
import com.indianmealplanner.recipe.controller.RecipeController;
import com.indianmealplanner.recipe.service.RecipeQueryService;
import com.indianmealplanner.user.controller.UserController;
import com.indianmealplanner.user.service.UserService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springdoc.core.configuration.SpringDocConfiguration;
import org.springdoc.core.properties.SpringDocConfigProperties;
import org.springdoc.core.properties.SwaggerUiConfigProperties;
import org.springdoc.webmvc.core.configuration.SpringDocWebMvcConfiguration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Verifies CORS policy, RFC 9457 fieldErrors across MVC layers, controller bindings, and exports
 * the live Springdoc OpenAPI specification to {@code frontend/openapi.json} for {@code openapi-typescript}.
 */
@WebMvcTest(controllers = {
        AuthController.class,
        UserController.class,
        HouseholdController.class,
        DietController.class,
        BudgetController.class,
        IngredientController.class,
        PriceController.class,
        RecipeController.class,
        MealPlanController.class
})
@Import({
        SecurityConfig.class,
        SecurityProblemSupport.class,
        JwtAuthenticationFilter.class,
        GlobalExceptionHandler.class,
        ProblemDetailFactory.class,
        OpenApiConfig.class,
        TimeConfig.class
})
@ImportAutoConfiguration({
        SpringDocConfiguration.class,
        SpringDocWebMvcConfiguration.class
})
@EnableConfigurationProperties({
        AppCorsProperties.class,
        SpringDocConfigProperties.class,
        SwaggerUiConfigProperties.class
})
class Phase6WebMvcAndOpenApiTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;

    @MockitoBean private AuthService authService;
    @MockitoBean private JwtService jwtService;
    @MockitoBean private UserService userService;
    @MockitoBean private HouseholdService householdService;
    @MockitoBean private HouseholdDietService householdDietService;
    @MockitoBean private BudgetLedgerService budgetLedgerService;
    @MockitoBean private IngredientQueryService ingredientQueryService;
    @MockitoBean private PriceService priceService;
    @MockitoBean private LocationService locationService;
    @MockitoBean private RecipeQueryService recipeQueryService;
    @MockitoBean private MealPlanService mealPlanService;

    @Test
    void enforcesConfiguredCorsOriginAndRejectsDisallowedOrigin() throws Exception {
        mockMvc.perform(options("/api/v1/meal-plans")
                        .header(HttpHeaders.ORIGIN, "http://localhost:5173")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "Authorization,Content-Type"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:5173"));

        mockMvc.perform(options("/api/v1/meal-plans")
                        .header(HttpHeaders.ORIGIN, "https://untrusted.example.com")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    }

    @Test
    void returnsRfc9457ProblemJsonWithFieldErrorsOnValidationFailureAndMissingAuth() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RegisterRequest("bad-email", "short", ""))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fieldErrors", hasSize(greaterThanOrEqualTo(2))));

        mockMvc.perform(get("/api/v1/meal-plans").param("householdId", "1"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void exportsCompleteOpenApiDocumentToFrontendWorkspace() throws Exception {
        MvcResult result = mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn();

        String rawJson = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode root = objectMapper.readTree(rawJson);

        assertThat(root.path("paths").has("/api/v1/meal-plans")).isTrue();
        assertThat(root.path("paths").has("/api/v1/meal-plans/{id}/items/{itemId}/swap-candidates")).isTrue();
        assertThat(root.path("paths").has("/api/v1/budgets/{yearMonth}/summary")).isTrue();
        assertThat(root.path("paths").has("/api/v1/budgets/window-preview")).isTrue();
        assertThat(root.path("components").path("schemas").has("ApiProblemDetail")).isTrue();
        assertThat(rawJson).doesNotContain("\"currentUser\"");

        Path out = Path.of("../frontend/openapi.json");
        if (out.getParent() != null) {
            Files.createDirectories(out.getParent());
        }
        String pretty = objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(root);
        Files.writeString(out, pretty + "\n", StandardCharsets.UTF_8);
    }
}
