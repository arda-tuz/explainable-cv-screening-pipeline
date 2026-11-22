package tr.edu.etu.singleton.ecsp.e2e.support;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.simple.JdbcClient;
import tr.edu.etu.singleton.ecsp.infrastructure.config.EcspProperties;
import tr.edu.etu.singleton.ecsp.port.PriceTable;

/** Test-only beans of the E2E contexts (EB-5). Not pattern code. */
@TestConfiguration(proxyBeanMethods = false)
public class E2eSupportConfiguration {

  /**
   * Hands the bound per-stage {@code max_tokens} and effort (CC-9, CC-11) and the context's API key (CC-1) to the fake
   * Claude's contract (18.3.3), as 18.2.4 assigns to this class. Registers no bean.
   */
  public E2eSupportConfiguration(EcspProperties properties) {
    EcspProperties.Llm llm = properties.llm();
    EcspProperties.Stages s = llm.stages();
    Map<String, ClaudeContract.StageExpectation> m = new LinkedHashMap<>();
    m.put("skill-extraction", expectation(s.skillExtraction(), llm.effort()));
    m.put("requirement-matching", expectation(s.requirementMatching(), llm.effort()));
    m.put("rubric-scoring", expectation(s.rubricScoring(), llm.effort()));
    m.put("justification", expectation(s.justification(), llm.effort()));
    ClaudeContract.expectStageSettings(m);
    String key = firstLine(Path.of(llm.apiKeyFile()));
    if (key != null) ClaudeContract.acceptApiKey(key);
  }

  @Bean
  TestDb testDb(JdbcClient jdbc) {
    return new TestDb(jdbc);
  }

  @Bean(initMethod = "attach", destroyMethod = "detach")
  LogCapture logCapture() {
    return new LogCapture();
  }

  /** Same mapping as EcspAssembly.priceTable (3.5.2), so DEC-TEST-11 prices equal the adapter's prices. */
  @Bean
  PriceTable e2ePriceTable(EcspProperties properties) {
    Map<String, PriceTable.ModelPrice> m = new TreeMap<>();
    properties
        .llm()
        .pricing()
        .forEach(
            (model, p) ->
                m.put(
                    model,
                    new PriceTable.ModelPrice(
                        p.inputPerMtok(),
                        p.outputPerMtok(),
                        p.cacheReadPerMtok(),
                        p.cacheWritePerMtok())));
    return new PriceTable(m);
  }

  private static ClaudeContract.StageExpectation expectation(
      EcspProperties.StageModel stage, String globalEffort) {
    return new ClaudeContract.StageExpectation(stage.maxTokens(), stage.effortOr(globalEffort));
  }

  /** The key as ApiKeyFile reads it (first line, byte order mark and surrounding blanks removed); null if unreadable. */
  private static String firstLine(Path file) {
    try (BufferedReader in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
      String first = in.readLine();
      if (first == null) return null;
      if (!first.isEmpty() && first.charAt(0) == '﻿') first = first.substring(1);
      first = first.strip();
      return first.isEmpty() ? null : first;
    } catch (IOException e) {
      // missing or unreadable key file: the context's real call fails; CC-1 stays as it is
      return null;
    }
  }
}
