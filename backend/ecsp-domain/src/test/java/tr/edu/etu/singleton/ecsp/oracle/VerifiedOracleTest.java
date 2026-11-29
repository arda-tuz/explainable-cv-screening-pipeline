package tr.edu.etu.singleton.ecsp.oracle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.port.LlmInvalidOutputException;
import tr.edu.etu.singleton.ecsp.port.LlmRequest;
import tr.edu.etu.singleton.ecsp.port.ModelSelection;
import tr.edu.etu.singleton.ecsp.port.PiiLeakBlockedException;
import tr.edu.etu.singleton.ecsp.spec.Violation;
import tr.edu.etu.singleton.ecsp.testkit.ScriptedLlmClient;

/** Demonstrates PAT-20 Verified Oracle. */
class VerifiedOracleTest {

  private static final ApplicationId APP = new ApplicationId(42);
  private static final LlmRequest QUESTION = ScriptedLlmClient.question(APP, 16_000);
  private static final String GOOD = "{\"skills\":[]}";
  private static final String BAD = "{\"skills\":[\"invented\"]}";
  private static final String MESSAGE = "the quote Jane wrote is not in the CV text";

  /** Scripted Verifier: accepts GOOD, rejects everything else with one fixed violation. */
  private static final OutputVerifier<String> VERIFIER =
      answer ->
          GOOD.equals(answer)
              ? new Verification.Accepted<>(answer, Map.of())
              : new Verification.Rejected<>(
                  List.of(new Violation("EVIDENCE_NOT_FOUND", "$.skills[0].evidence", MESSAGE)));

  private static VerifiedAnswer<String> ask(ScriptedLlmClient gateway) {
    return new VerifiedOracle(gateway, ScriptedLlmClient.PARSER)
        .ask(QUESTION, String.class, VERIFIER);
  }

  // ---------------------------------------------------------------- (a) S1

  @Test
  void anAnswerAcceptedOnTheFirstAttemptCostsExactlyOneCall() {
    ScriptedLlmClient gateway = new ScriptedLlmClient().answers(GOOD);

    VerifiedAnswer<String> answer = ask(gateway);

    assertThat(answer.value()).isEqualTo(GOOD);
    assertThat(answer.calls()).hasSize(1);
    assertThat(answer.corrections()).isZero();
    assertThat(answer.repairFacts()).isEmpty();
    assertThat(gateway.suffixes()).containsExactly("");
  }

  // ---------------------------------------------------------------- (b) S2

  @Test
  void aRejectedAnswerIsCorrectedOnceWithACorrectionRequest() {
    ScriptedLlmClient gateway = new ScriptedLlmClient().answers(BAD).answers(GOOD);

    VerifiedAnswer<String> answer = ask(gateway);

    assertThat(answer.value()).isEqualTo(GOOD);
    assertThat(answer.calls()).hasSize(2);
    assertThat(answer.corrections()).isEqualTo(1);
    assertThat(gateway.suffixes()).containsExactly("", "-c1");
    assertThat(gateway.requests().get(1).prompt().user())
        .startsWith(QUESTION.prompt().user())
        .contains("- EVIDENCE_NOT_FOUND at $.skills[0].evidence");
  }

  // ---------------------------------------------------------------- (c) S7

  @Test
  void twoRejectionsFailWithEveryPaidAttempt() {
    ScriptedLlmClient gateway = new ScriptedLlmClient().answers(BAD).answers(BAD);

    assertThatThrownBy(() -> ask(gateway))
        .isInstanceOfSatisfying(
            LlmInvalidOutputException.class,
            e -> {
              assertThat(e.errorCode()).isEqualTo("ERR-LLM-INVALID-OUTPUT");
              assertThat(e.ruleCodes()).isEqualTo("EVIDENCE_NOT_FOUND");
              assertThat(e.attempts()).hasSize(2);
            });
    assertThat(gateway.suffixes()).containsExactly("", "-c1");
  }

  // ---------------------------------------------------------------- (d) S3, S8

  @Test
  void aTruncatedAnswerIsAskedAgainOnceWithDoubledMaxTokens() {
    ScriptedLlmClient gateway = new ScriptedLlmClient().truncates().answers(GOOD);

    VerifiedAnswer<String> answer = ask(gateway);

    assertThat(answer.calls()).hasSize(2);
    assertThat(answer.corrections()).isZero();
    assertThat(answer.repairFacts()).containsEntry("truncationRetries", "1");
    assertThat(gateway.suffixes()).containsExactly("", "-t1");
    assertThat(gateway.requests().get(1).model().maxTokens()).isEqualTo(32_000);
  }

  @Test
  void aSecondTruncationOfTheSameQuestionFailsWithBothAttempts() {
    ScriptedLlmClient gateway = new ScriptedLlmClient().truncates().truncates();

    assertThatThrownBy(() -> ask(gateway))
        .isInstanceOfSatisfying(
            LlmInvalidOutputException.class,
            e -> {
              assertThat(e.errorCode()).isEqualTo("ERR-LLM-TRUNCATED");
              assertThat(e.ruleCodes()).isEqualTo("TRUNCATED");
              assertThat(e.attempts()).hasSize(2);
            });
  }

  @Test
  void aTruncationAtTheModelMaximumIsNotRepeated() {
    ScriptedLlmClient gateway = new ScriptedLlmClient().truncates().answers(GOOD);
    LlmRequest atMaximum = ScriptedLlmClient.question(APP, ModelSelection.MAX_TOKENS_LIMIT);

    assertThatThrownBy(
            () ->
                new VerifiedOracle(gateway, ScriptedLlmClient.PARSER)
                    .ask(atMaximum, String.class, VERIFIER))
        .isInstanceOfSatisfying(
            LlmInvalidOutputException.class,
            e -> {
              assertThat(e.errorCode()).isEqualTo("ERR-LLM-TRUNCATED");
              assertThat(e.attempts()).hasSize(1);
            });
    assertThat(gateway.suffixes()).containsExactly("");
  }

  // ---------------------------------------------------------------- (e) S6, DEC-PAT-38

  @Test
  void theWorstCaseMakesExactlyFourCalls() {
    ScriptedLlmClient gateway =
        new ScriptedLlmClient().truncates().answers(BAD).truncates().answers(GOOD);

    VerifiedAnswer<String> answer = ask(gateway);

    assertThat(gateway.suffixes()).containsExactly("", "-t1", "-c1", "-c1-t1");
    assertThat(answer.calls()).hasSize(4);
    assertThat(answer.corrections()).isEqualTo(1);
    assertThat(answer.repairFacts()).containsEntry("truncationRetries", "2");
  }

  // ---------------------------------------------------------------- (f) DEC-PAT-14

  @Test
  void theCorrectiveParagraphNeverQuotesAViolationMessage() {
    ScriptedLlmClient gateway = new ScriptedLlmClient().answers(BAD).answers(GOOD);

    ask(gateway);

    String corrected = gateway.requests().get(1).prompt().user();
    assertThat(corrected).doesNotContain(MESSAGE).doesNotContain("Jane");
    assertThat(corrected).contains("EVIDENCE_NOT_FOUND", "$.skills[0].evidence");
  }

  // ---------------------------------------------------------------- S10, rule 6

  @Test
  void anOtherLlmFailureKeepsItsTypeAndCarriesThePaidAttemptsInFront() {
    ScriptedLlmClient gateway =
        new ScriptedLlmClient()
            .answers(BAD)
            .fails(
                new PiiLeakBlockedException(
                    "ERR-PII-BLOCKED", "candidate_cv", List.of("email.strict")));

    assertThatThrownBy(() -> ask(gateway))
        .isInstanceOfSatisfying(
            PiiLeakBlockedException.class,
            e -> {
              assertThat(e.errorCode()).isEqualTo("ERR-PII-BLOCKED");
              assertThat(e.attempts()).hasSize(1);
            });
  }
}
