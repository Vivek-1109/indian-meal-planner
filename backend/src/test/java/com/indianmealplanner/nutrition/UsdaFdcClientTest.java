package com.indianmealplanner.nutrition;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.indianmealplanner.common.http.HttpRetryExecutor;
import com.indianmealplanner.common.ingestion.DataImportProperties;
import com.indianmealplanner.nutrition.service.UsdaFdcClient;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.web.client.RestClient;

class UsdaFdcClientTest {

    @RegisterExtension
    static WireMockExtension wireMock = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort())
            .build();

    private UsdaFdcClient client;

    @BeforeEach
    void setUp() {
        DataImportProperties props = new DataImportProperties(
                "../data",
                "../docs/data-quality-report.md",
                "../docs/recipe-quality-report.md",
                new DataImportProperties.AgmarknetProperties(
                        wireMock.baseUrl(), "res", "key", 100, 5, 1, 10L, List.of(), List.of()),
                new DataImportProperties.UsdaProperties(wireMock.baseUrl(), "usda-test-key", 2, 10L));
        client = new UsdaFdcClient(RestClient.builder(), props, new HttpRetryExecutor());
    }

    @Test
    void parsesFoodDetailPayloadAndFiltersEnergyToKcalOnly() {
        wireMock.stubFor(get(urlPathEqualTo("/fdc/v1/food/170567"))
                .withHeader("X-Api-Key", equalTo("usda-test-key"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("""
                                {
                                  "fdcId": 170567,
                                  "description": "Oats, raw",
                                  "dataType": "SR Legacy",
                                  "foodNutrients": [
                                    {
                                      "nutrient": { "number": "208", "name": "Energy", "unitName": "kJ" },
                                      "amount": 1628
                                    },
                                    {
                                      "nutrient": { "number": "208", "name": "Energy", "unitName": "kcal" },
                                      "amount": 389.0
                                    },
                                    {
                                      "nutrient": { "number": "203", "name": "Protein", "unitName": "g" },
                                      "amount": 16.89
                                    },
                                    {
                                      "nutrient": { "number": "204", "name": "Total lipid (fat)", "unitName": "g" },
                                      "amount": 6.9
                                    },
                                    {
                                      "nutrient": { "number": "205", "name": "Carbohydrate", "unitName": "g" },
                                      "amount": 66.27
                                    }
                                  ]
                                }
                                """)));

        UsdaFdcClient.UsdaFoodDetail detail = client.fetchFood("170567");

        assertThat(detail.description()).isEqualTo("Oats, raw");
        assertThat(detail.nutrientsPer100g().get("ENERGY_KCAL")).isEqualByComparingTo(new BigDecimal("389.0"));
        assertThat(detail.nutrientsPer100g().get("PROTEIN_G")).isEqualByComparingTo(new BigDecimal("16.89"));
        assertThat(detail.nutrientsPer100g().get("FAT_G")).isEqualByComparingTo(new BigDecimal("6.9"));
        assertThat(detail.nutrientsPer100g().get("CARB_G")).isEqualByComparingTo(new BigDecimal("66.27"));
    }
}

