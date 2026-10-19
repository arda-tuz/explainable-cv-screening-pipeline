package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;

/** springdoc metadata: info, bearer scheme, required properties, problem responses (15.9). Not pattern code. */
@Configuration(proxyBeanMethods = false)
public class OpenApiConfiguration {

  private static final String PROBLEM_REF = "#/components/schemas/ProblemDetail";

  @Bean
  OpenAPI ecspOpenApi(@Value("${info.app.name:ECSP}") String name) {
    return new OpenAPI()
        .info(
            new Info()
                .title(name + " REST API")
                .version("1")
                .description("Contract between the ECSP SPA and backend (section 15)."))
        .components(
            new Components()
                .addSecuritySchemes(
                    "bearerAuth",
                    new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer")))
        .addSecurityItem(new SecurityRequirement().addList("bearerAuth"));
  }

  /** Request-only schemas whose nullable properties stay optional (O-5). */
  static final Set<String> REQUEST_SCHEMAS =
      Set.of(
          "CreatePostingCommand",
          "UpdatePostingCommand",
          "RequirementDraft",
          "ReviewDecision",
          "ScreeningRequest",
          "WhatIfRequest");

  /** O-5: every property is required (nulls are written, J-API-6), except nullable properties of request-only schemas. */
  @Bean
  OpenApiCustomizer allPropertiesRequired() {
    return api ->
        api.getComponents()
            .getSchemas()
            .forEach(
                (name, raw) -> {
                  Schema<?> schema = raw; // getSchemas() returns a raw map
                  if (schema.getProperties() == null) return;
                  TreeSet<String> required = new TreeSet<>();
                  schema
                      .getProperties()
                      .forEach(
                          (property, propertySchema) -> {
                            boolean optional =
                                REQUEST_SCHEMAS.contains(name)
                                    && isNullable((Schema<?>) propertySchema);
                            if (!optional) required.add(property);
                          });
                  schema.setRequired(new ArrayList<>(required));
                });
  }

  private static boolean isNullable(Schema<?> s) {
    return Boolean.TRUE.equals(s.getNullable())
        || (s.getTypes() != null && s.getTypes().contains("null"));
  }

  /** O-8: problem responses per operation. */
  @Bean
  OperationCustomizer problemResponses() {
    return (operation, handlerMethod) -> {
      Set<Integer> statuses = new TreeSet<>(List.of(400, 401, 500));
      ApiErrors extra = handlerMethod.getMethodAnnotation(ApiErrors.class);
      if (extra != null) Arrays.stream(extra.value()).forEach(statuses::add);
      for (int s : statuses) {
        operation
            .getResponses()
            .addApiResponse(
                Integer.toString(s),
                new ApiResponse()
                    .description(HttpStatus.valueOf(s).getReasonPhrase())
                    .content(
                        new Content()
                            .addMediaType(
                                "application/problem+json",
                                new MediaType().schema(new Schema<>().$ref(PROBLEM_REF)))));
      }
      return operation;
    };
  }
}
