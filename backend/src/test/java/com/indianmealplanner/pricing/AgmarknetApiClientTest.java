package com.indianmealplanner.pricing;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.github.tomakehurst.wiremock.stubbing.Scenario;
import com.indianmealplanner.common.http.HttpRetryExecutor;
import com.indianmealplanner.common.ingestion.DataImportProperties;
import com.indianmealplanner.pricing.service.AgmarknetApiClient;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestClient;

class AgmarknetApiClientTest {

    @RegisterExtension
    static WireMockExtension wireMock = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort())
            .build();

    private AgmarknetApiClient client;

    @BeforeEach
    void setUp() {
        DataImportProperties props = new DataImportProperties(
                "../data",
                "../docs/data-quality-report.md",
                "../docs/recipe-quality-report.md",
                new DataImportProperties.AgmarknetProperties(
                        wireMock.baseUrl(),
                        "35985678-0d79-46b4-9ed6-6f13308a1d24",
                        "test-api-key",
                        100,
                        5,
                        2,
                        10L,
                        List.of("Karnataka"),
                        List.of("Onion")),
                new DataImportProperties.UsdaProperties(wireMock.baseUrl(), "usda-key", 1, 10L));
        client = new AgmarknetApiClient(RestClient.builder(), props, new HttpRetryExecutor());
    }

    @Test
    void parsesRecordedAgmarknetPayloadInBothPascalAndSnakeCase() {
        wireMock.stubFor(get(urlPathEqualTo("/resource/35985678-0d79-46b4-9ed6-6f13308a1d24"))
                .withQueryParam("api-key", equalTo("test-api-key"))
                .withQueryParam("format", equalTo("json"))
                .withQueryParam("limit", equalTo("100"))
                .withQueryParam("offset", equalTo("0"))
                .withQueryParam("filters[state]", equalTo("Karnataka"))
                .withQueryParam("filters[commodity]", equalTo("Onion"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("""
                                {
                                  "total": 2,
                                  "records": [
                                    {
                                      "State": "Karnataka",
                                      "District": "Bengaluru",
                                      "Market": "Binny Mill (F&V), Bangalore",
                                      "Commodity": "Onion",
                                      "Variety": "Local",
                                      "Grade": "FAQ",
                                      "Arrival_Date": "06/12/2026",
                                      "Min_Price": "2200",
                                      "Max_Price": "2800",
                                      "Modal_Price": "2500"
                                    },
                                    {
                                      "state": "Karnataka",
                                      "district": "Mysuru",
                                      "market": "Mysuru APMC",
                                      "commodity": "Onion",
                                      "variety": "Puna",
                                      "grade": "FAQ",
                                      "arrival_date": "06/12/2026",
                                      "min_price": "2000",
                                      "max_price": "2600",
                                      "modal_price": "2300"
                                    }
                                  ]
                                }
                                """)));

        AgmarknetApiClient.AgmarknetPage page = client.fetchPage("Karnataka", "Onion", 100, 0);

        assertThat(page.total()).isEqualTo(2);
        assertThat(page.records()).hasSize(2);
        assertThat(page.records().get(0).market()).isEqualTo("Binny Mill (F&V), Bangalore");
        assertThat(page.records().get(0).arrivalDate()).isEqualTo("06/12/2026");
        assertThat(page.records().get(0).modalPriceRsPerQuintal()).isEqualByComparingTo(new BigDecimal("2500"));
        assertThat(page.records().get(1).district()).isEqualTo("Mysuru");
        assertThat(page.records().get(1).modalPriceRsPerQuintal()).isEqualByComparingTo(new BigDecimal("2300"));
    }

    @Test
    void retriesOnRateLimit429AndSucceeds() {
        wireMock.stubFor(get(urlPathEqualTo("/resource/35985678-0d79-46b4-9ed6-6f13308a1d24"))
                .inScenario("rate-limit")
                .whenScenarioStateIs(Scenario.STARTED)
                .willReturn(aResponse().withStatus(429))
                .willSetStateTo("recovered"));

        wireMock.stubFor(get(urlPathEqualTo("/resource/35985678-0d79-46b4-9ed6-6f13308a1d24"))
                .inScenario("rate-limit")
                .whenScenarioStateIs("recovered")
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"total\": 0, \"records\": []}")));

        AgmarknetApiClient.AgmarknetPage page = client.fetchPage("Karnataka", "Onion", 100, 0);
        assertThat(page.records()).isEmpty();
        wireMock.verify(2, getRequestedFor(urlPathEqualTo("/resource/35985678-0d79-46b4-9ed6-6f13308a1d24")));
    }

    @Test
    void throwsAfterExhaustingRetriesOnServerError() {
        wireMock.stubFor(get(urlPathEqualTo("/resource/35985678-0d79-46b4-9ed6-6f13308a1d24"))
                .willReturn(aResponse().withStatus(503)));

        assertThatThrownBy(() -> client.fetchPage("Karnataka", "Onion", 100, 0))
                .isInstanceOf(HttpServerErrorException.ServiceUnavailable.class);
        wireMock.verify(3, getRequestedFor(urlPathEqualTo("/resource/35985678-0d79-46b4-9ed6-6f13308a1d24")));
    }
}

