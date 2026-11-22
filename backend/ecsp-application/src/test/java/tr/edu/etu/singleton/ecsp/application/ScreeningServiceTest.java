package tr.edu.etu.singleton.ecsp.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.annotation.Annotation;
import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.RecordComponent;
import java.net.URL;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import tr.edu.etu.singleton.ecsp.posting.JobPosting;

/** Demonstrates PAT-05 Facade; H-5 Facade over Pipes and Filters; Layered architecture. */
class ScreeningServiceTest {

  /** One Facade method of 13.5.1: return type, name and parameter types by simple name. */
  record Row(String f, String returnType, String name, List<String> parameterTypes) {
    boolean matches(Method m) {
      return m.getName().equals(name)
          && m.getReturnType().getSimpleName().equals(returnType)
          && Arrays.stream(m.getParameterTypes())
              .map(Class::getSimpleName)
              .toList()
              .equals(parameterTypes);
    }
  }

  private static final List<Row> FACADE_METHODS =
      List.of(
          new Row("F1", "PostingView", "createPosting", List.of("CreatePostingCommand")),
          new Row(
              "F2", "PostingView", "updatePosting", List.of("PostingId", "UpdatePostingCommand")),
          new Row("F3", "List", "listPostings", List.of()),
          new Row("F4", "PostingView", "getPosting", List.of("PostingId")),
          new Row("F5", "ImportResult", "importApplications", List.of("PostingId", "List")),
          new Row("F6", "List", "listApplications", List.of("PostingId", "Set")),
          new Row("F7", "ApplicationView", "getApplication", List.of("ApplicationId")),
          new Row(
              "F8",
              "ApplicationView",
              "reviewApplication",
              List.of("ApplicationId", "ReviewDecision")),
          new Row("F9", "JobView", "startScreening", List.of("PostingId", "ScreeningRequest")),
          new Row("F10", "JobView", "getJob", List.of("JobId")),
          new Row("F11", "RankingView", "ranking", List.of("PostingId")),
          new Row("F12", "List", "strategies", List.of()),
          new Row("F13", "PostingView", "setStrategy", List.of("PostingId", "StrategyConfig")),
          new Row("F14", "JobView", "startRescoring", List.of("PostingId")),
          new Row("F15", "ExplanationReport", "explain", List.of("ApplicationId")),
          new Row("F16", "WhatIfComparison", "whatIf", List.of("ApplicationId", "WhatIfRequest")),
          new Row("F17", "String", "exportRankingMarkdown", List.of("PostingId")),
          new Row("F18", "String", "exportExplanationMarkdown", List.of("ApplicationId")),
          new Row("F19", "SystemInfoView", "systemInfo", List.of()));

  /** F-methods merged so far (responsibilities 6.1); the WP that adds the last one turns this into the full table. */
  private static final Set<String> DELIVERED =
      Set.of(
          "F1", "F2", "F3", "F4", "F5", "F6", "F7", "F8", "F9", "F10", "F11", "F12", "F13", "F14",
          "F19");

  static Stream<Row> deliveredFacadeMethods() {
    return FACADE_METHODS.stream().filter(r -> DELIVERED.contains(r.f()));
  }

  private static List<Method> publicMethods() {
    return Arrays.stream(ScreeningService.class.getDeclaredMethods())
        .filter(m -> Modifier.isPublic(m.getModifiers()) && !m.isSynthetic())
        .toList();
  }

  @Test
  void facadeIsFinal() {
    assertThat(Modifier.isFinal(ScreeningService.class.getModifiers())).isTrue();
  }

  @Test
  void facadeHasExactlyOneConstructorTakingCollaborators() {
    Constructor<?>[] constructors = ScreeningService.class.getConstructors();
    assertThat(constructors).hasSize(1);
    assertThat(constructors[0].getParameterTypes())
        .containsExactly(ScreeningService.Collaborators.class);
  }

  @Test
  void everyPublicMethodIsAFacadeMethodOfTheTable() {
    assertThat(publicMethods())
        .allSatisfy(
            m ->
                assertThat(FACADE_METHODS.stream().anyMatch(r -> r.matches(m)))
                    .as("public method %s is one of F1..F19", m)
                    .isTrue());
  }

  @ParameterizedTest
  @MethodSource("deliveredFacadeMethods")
  void deliveredFacadeMethodHasItsSignature(Row row) {
    assertThat(publicMethods().stream().filter(row::matches)).as(row.f()).hasSize(1);
  }

  @Test
  void facadeCarriesNoAnnotationFromOutsideTheJdk() {
    List<AnnotatedElement> elements = new ArrayList<>();
    elements.add(ScreeningService.class);
    elements.addAll(Arrays.asList(ScreeningService.class.getDeclaredConstructors()));
    elements.addAll(Arrays.asList(ScreeningService.class.getDeclaredMethods()));
    elements.addAll(Arrays.asList(ScreeningService.class.getDeclaredFields()));
    Arrays.stream(ScreeningService.class.getDeclaredMethods())
        .forEach(m -> elements.addAll(Arrays.asList(m.getParameters())));
    List<String> annotations =
        elements.stream()
            .flatMap(e -> Arrays.stream(e.getAnnotations()))
            .map(Annotation::annotationType)
            .map(Class::getName)
            .toList();
    assertThat(annotations).allSatisfy(name -> assertThat(name).startsWith("java."));
  }

  @Test
  void collaboratorsComeFromDomainOrApplicationOnly() {
    URL application = location(ScreeningService.class);
    URL domain = location(JobPosting.class);
    assertThat(ScreeningService.Collaborators.class.getRecordComponents())
        .extracting(RecordComponent::getType)
        .allSatisfy(
            type ->
                assertThat(
                        isJdk(type)
                            || location(type).equals(application)
                            || location(type).equals(domain))
                    .as("%s is a JDK, ecsp-domain or ecsp-application type", type.getName())
                    .isTrue());
  }

  private static boolean isJdk(Class<?> type) {
    return type.getModule().isNamed() && type.getModule().getName().startsWith("java.");
  }

  private static URL location(Class<?> type) {
    return type.getProtectionDomain().getCodeSource().getLocation();
  }
}
