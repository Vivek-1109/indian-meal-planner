package com.indianmealplanner.common.config;

import com.indianmealplanner.common.error.FieldValidationError;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.security.SecurityScheme;
import java.util.Map;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.utils.SpringDocUtils;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.annotation.AuthenticationPrincipal;

/**
 * Configures OpenAPI 3 documentation, JWT Bearer authentication metadata, and RFC 9457 error schemas.
 */
@Configuration(proxyBeanMethods = false)
public class OpenApiConfig {

    public static final String BEARER_AUTH_SCHEME = "bearerAuth";

    static {
        SpringDocUtils.getConfig().addAnnotationsToIgnore(AuthenticationPrincipal.class);
    }

    @Bean
    public OpenAPI mealPlannerOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("Indian Meal Planner API")
                        .version("v1")
                        .description("Budget-aware, diet-safe meal planning and grocery list API"))
                .components(new Components()
                        .addSecuritySchemes(
                                BEARER_AUTH_SCHEME,
                                new SecurityScheme()
                                        .type(SecurityScheme.Type.HTTP)
                                        .scheme("bearer")
                                        .bearerFormat("JWT")));
    }

    @Bean
    public OpenApiCustomizer problemDetailOpenApiCustomizer() {
        return openApi -> {
            Components components = openApi.getComponents();
            if (components == null) {
                components = new Components();
                openApi.setComponents(components);
            }
            Map<String, Schema> fieldErrSchemas = ModelConverters.getInstance().read(FieldValidationError.class);
            fieldErrSchemas.forEach(components::addSchemas);

            Schema<?> apiProblemSchema = new ObjectSchema()
                    .addProperty("type", new StringSchema())
                    .addProperty("title", new StringSchema())
                    .addProperty("status", new IntegerSchema().format("int32"))
                    .addProperty("detail", new StringSchema())
                    .addProperty("instance", new StringSchema())
                    .addProperty("code", new StringSchema())
                    .addProperty("timestamp", new StringSchema())
                    .addProperty("fieldErrors", new ArraySchema()
                            .items(new Schema<>().$ref("#/components/schemas/FieldValidationError")));
            components.addSchemas("ApiProblemDetail", apiProblemSchema);

            if (openApi.getPaths() != null) {
                Schema<?> problemRef = new Schema<>().$ref("#/components/schemas/ApiProblemDetail");
                io.swagger.v3.oas.models.media.Content problemContent =
                        new io.swagger.v3.oas.models.media.Content()
                                .addMediaType("application/problem+json", new MediaType().schema(problemRef));
                openApi.getPaths().values().forEach(pathItem -> pathItem.readOperations().forEach(op -> {
                    op.getResponses().values().forEach(resp -> {
                        if (resp.getContent() != null && resp.getContent().containsKey("*/*")
                                && !resp.getContent().containsKey("application/json")) {
                            MediaType wildcard = resp.getContent().remove("*/*");
                            resp.getContent().addMediaType("application/json", wildcard);
                        }
                    });
                    op.getResponses().putIfAbsent("400",
                            new ApiResponse().description("Validation or malformed request error").content(problemContent));
                    op.getResponses().putIfAbsent("401",
                            new ApiResponse().description("Authentication required").content(problemContent));
                    op.getResponses().putIfAbsent("403",
                            new ApiResponse().description("Forbidden household resource").content(problemContent));
                    op.getResponses().putIfAbsent("404",
                            new ApiResponse().description("Resource not found").content(problemContent));
                }));
            }
        };
    }
}

