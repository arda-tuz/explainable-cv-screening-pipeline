package tr.edu.etu.singleton.ecsp.api;

import io.swagger.v3.core.converter.AnnotatedType;
import io.swagger.v3.core.converter.ModelConverter;
import io.swagger.v3.core.converter.ModelConverterContext;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.core.jackson.ModelResolver;
import io.swagger.v3.core.util.Json;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import jakarta.validation.constraints.NotBlank;
import java.lang.reflect.RecordComponent;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springdoc.core.customizers.ParameterCustomizer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatus;

/** springdoc metadata: info, bearer scheme, required properties, problem responses (15.9). Not pattern code. */
@Configuration(proxyBeanMethods = false)
public class OpenApiConfiguration {

  private static final String PROBLEM_REF = "#/components/schemas/ProblemDetail";

  private static final String SCHEMA_REF_PREFIX = "#/components/schemas/";

  static {
    // O-6, 16.4.1 item 5, 16.5: enums are named string-enum components referenced by $ref, so
    // Orval emits the 16.5 enum types (ApplicationStatus, Stage, ...), not one union per property.
    ModelResolver.enumsAsRef = true;
  }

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
        || "null".equals(s.getType())
        || (s.getTypes() != null && s.getTypes().contains("null"))
        || (s.getOneOf() != null && s.getOneOf().stream().anyMatch(o -> isNullable(o)));
  }

  /**
   * Shapes springdoc does not emit on its own (O-5, O-6, O-8; 16.4.1 item 5). It runs before {@link
   * #allPropertiesRequired()} (springdoc orders customizer instances, not bean methods), so the
   * flattened subtypes get their required list.
   *
   * <ul>
   *   <li>{@code ProblemDetail} and {@code FieldError} are components: the O-8 responses reference
   *       them, but no controller method returns them.
   *   <li>Union subtypes ({@code WeightedParameters}, {@code ParsingChange}, ...) are plain object
   *       schemas, not {@code allOf} of their {@code oneOf} parent; the parent carries only {@code
   *       oneOf} and the discriminator.
   *   <li>A nullable reference is {@code oneOf: [$ref, {type: null}]}; a {@code $ref} with the
   *       sibling {@code type: null} would admit only null.
   *   <li>A nullable {@code implementation = Object.class} value is {@code type: [object, null]},
   *       not only null.
   *   <li>A boolean enum lists booleans ({@code persisted: false}), not strings.
   * </ul>
   */
  @Bean
  OpenApiCustomizer contractShapes() {
    return new ContractShapes();
  }

  private static final class ContractShapes implements OpenApiCustomizer, Ordered {

    @Override
    public int getOrder() {
      return Ordered.HIGHEST_PRECEDENCE;
    }

    @Override
    public void customise(OpenAPI api) {
      @SuppressWarnings("rawtypes")
      Map<String, Schema> schemas = api.getComponents().getSchemas();
      ModelConverters.getInstance(true)
          .readAll(new AnnotatedType(ProblemDetailDto.class))
          .forEach(schemas::putIfAbsent);
      schemas.forEach(
          (name, raw) -> {
            Schema<?> schema = raw; // getSchemas() returns a raw map
            flattenUnionSubtype(schema, schemas);
            if (schema.getOneOf() != null && schema.getDiscriminator() != null) {
              schema.setProperties(null);
              schema.setRequired(null);
            }
            if (schema.getProperties() != null)
              schema.getProperties().replaceAll((property, s) -> normalize(s));
          });
    }
  }

  @SuppressWarnings("rawtypes")
  private static void flattenUnionSubtype(Schema<?> schema, Map<String, Schema> schemas) {
    if (schema.getAllOf() == null) return;
    List<Schema> parts = new ArrayList<>(schema.getAllOf());
    boolean unionParent =
        parts.removeIf(
            part -> {
              String ref = part.get$ref();
              if (ref == null || !ref.startsWith(SCHEMA_REF_PREFIX)) return false;
              Schema<?> parent = schemas.get(ref.substring(SCHEMA_REF_PREFIX.length()));
              return parent != null && parent.getOneOf() != null;
            });
    if (!unionParent || parts.stream().anyMatch(part -> part.get$ref() != null)) return;
    Map<String, Schema> properties = new LinkedHashMap<>();
    TreeSet<String> required = new TreeSet<>();
    if (schema.getRequired() != null) required.addAll(schema.getRequired());
    for (Schema<?> part : parts) {
      if (part.getProperties() != null) properties.putAll(part.getProperties());
      if (part.getRequired() != null) required.addAll(part.getRequired());
    }
    schema.setAllOf(null);
    schema.setType("object");
    schema.setTypes(types("object"));
    schema.setProperties(properties);
    schema.setRequired(required.isEmpty() ? null : new ArrayList<>(required));
  }

  @SuppressWarnings({"rawtypes", "unchecked"})
  private static Schema normalize(Schema s) {
    if (s.getItems() != null) s.setItems(normalize(s.getItems()));
    if (s.get$ref() != null && isNullable(s)) {
      return new Schema<>()
          .oneOf(
              new ArrayList<>(
                  List.of(new Schema<>().$ref(s.get$ref()), new Schema<>().types(types("null")))))
          .description(s.getDescription());
    }
    if (s.getTypes() != null && s.getTypes().equals(Set.of("null"))) {
      s.setType(null);
      s.setTypes(types("object", "null"));
    }
    boolean bool =
        "boolean".equals(s.getType()) || (s.getTypes() != null && s.getTypes().contains("boolean"));
    if (bool && s.getEnum() != null) {
      List<Object> values = new ArrayList<>();
      for (Object v : s.getEnum()) values.add(v instanceof String text ? Boolean.valueOf(text) : v);
      s.setEnum(values);
    }
    return s;
  }

  /** A mutable type set: springdoc and swagger-core add to {@code types} after the customizers. */
  private static Set<String> types(String... names) {
    return new LinkedHashSet<>(List.of(names));
  }

  /**
   * O-10: identifier path parameters (a String in Java, DEC-API-07) are documented with their wire
   * type; the {@code status} filter of {@code listApplications} lists {@code ApplicationStatus}
   * values (15.5.6).
   */
  @Bean
  ParameterCustomizer identifierPathParameters() {
    return (parameter, methodParameter) -> {
      if (parameter == null) return parameter;
      switch (parameter.getIn() + ":" + parameter.getName()) {
        case "path:postingId", "path:applicationId" ->
            parameter.setSchema(
                new Schema<Long>().types(types("integer")).format("int64").minimum(BigDecimal.ONE));
        case "path:jobId" ->
            parameter.setSchema(new Schema<String>().types(types("string")).format("uuid"));
        case "query:status" -> {
          Schema<List<String>> statuses = new Schema<>();
          statuses.setTypes(types("array"));
          statuses.setItems(new Schema<String>().$ref(SCHEMA_REF_PREFIX + "ApplicationStatus"));
          parameter.setSchema(statuses);
        }
        default -> {
          // any other parameter keeps the springdoc schema
        }
      }
      return parameter;
    };
  }

  /**
   * 15.4.1: a {@code @NotBlank} record component documents {@code minLength: 1}; swagger-core lets
   * the minimum 0 of the {@code @Size(max = n)} next to it win. Applied to the resolved model of
   * the record, after its bean validation annotations.
   */
  @Bean
  ModelConverter notBlankMinLength() {
    return new ModelConverter() {
      @Override
      @SuppressWarnings("rawtypes")
      public Schema resolve(
          AnnotatedType type, ModelConverterContext context, Iterator<ModelConverter> chain) {
        Schema resolved = chain.hasNext() ? chain.next().resolve(type, context, chain) : null;
        Class<?> raw = Json.mapper().constructType(type.getType()).getRawClass();
        if (!raw.isRecord()) return resolved;
        io.swagger.v3.oas.annotations.media.Schema named =
            raw.getAnnotation(io.swagger.v3.oas.annotations.media.Schema.class);
        String name = named != null && !named.name().isEmpty() ? named.name() : raw.getSimpleName();
        Schema<?> model = context.getDefinedModels().get(name);
        if (model == null || model.getProperties() == null) return resolved;
        for (RecordComponent component : raw.getRecordComponents()) {
          Schema<?> property = model.getProperties().get(component.getName());
          boolean notBlank = component.getAccessor().isAnnotationPresent(NotBlank.class);
          if (notBlank
              && property != null
              && (property.getMinLength() == null || property.getMinLength() < 1))
            property.setMinLength(1);
        }
        return resolved;
      }

      @Override
      public boolean isOpenapi31() {
        return true;
      }
    };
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
