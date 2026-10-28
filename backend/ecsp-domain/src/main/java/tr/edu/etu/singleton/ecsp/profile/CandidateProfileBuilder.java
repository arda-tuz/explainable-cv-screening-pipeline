package tr.edu.etu.singleton.ecsp.profile;

import static tr.edu.etu.singleton.ecsp.kernel.Invariants.*;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import tr.edu.etu.singleton.ecsp.history.ProfileMemento;
import tr.edu.etu.singleton.ecsp.history.RedactedSummary;
import tr.edu.etu.singleton.ecsp.history.StageChange;
import tr.edu.etu.singleton.ecsp.kernel.ApplicationId;
import tr.edu.etu.singleton.ecsp.kernel.Fingerprinter;
import tr.edu.etu.singleton.ecsp.kernel.SectionType;
import tr.edu.etu.singleton.ecsp.kernel.Stage;

/**
 * Pattern: Builder (ConcreteBuilder) - PAT-02; Memento (Originator) - PAT-04; Audited Step (Snapshotable) - PAT-09; Builder + Memento - H-2
 *
 * <p>Teaching points (4.6, 4.8): this is the GoF Builder with one ConcreteBuilder and the Product
 * {@code CandidateProfile}; there is no abstract Builder (one representation) and no Director class
 * (the order is the pipeline's filter order, each step done by another filter, possibly in another
 * request, hence the long-lived {@code resume} entry). The construction protocol also carries a
 * non-functional rule: {@code withAnonymizedCv} drops the raw text, so personal data cannot reach
 * stages 3-6. As Memento Originator it keeps GoF's two interfaces with the type system: the
 * mementos are private nested records behind the narrow {@code ProfileMemento} (nest-based access
 * instead of C++ {@code friend}); {@code ProfileMemento} cannot be sealed, so {@code restore}
 * rejects foreign implementations at run time. A memento is the state before a stage and never
 * holds the stage's result (that belongs in its {@code StageRecord}); sharing parts between
 * snapshots is safe only because every part is deeply immutable. Opacity is a compile-time
 * property, not a security boundary, and persistence needs one explicit, narrow and checkable
 * breach: {@code MementoCodec} (ArchUnit A20).
 */
public final class CandidateProfileBuilder {

  private final ApplicationId id;
  private final Clock clock;
  private final Fingerprinter fingerprinter; // kernel: keyed HMAC-SHA-256 (javax.crypto)

  private ExtractedText extractedText; // raw text with PII: lives only between stage 1 and stage 2
  private AnonymizedCv anonymizedCv;
  private SkillSet skills;
  private MatchResult match;
  private Score score;
  private Justification justification;

  private CandidateProfileBuilder(ApplicationId id, Clock clock, Fingerprinter fingerprinter) {
    this.id = Objects.requireNonNull(id);
    this.clock = Objects.requireNonNull(clock);
    this.fingerprinter = Objects.requireNonNull(fingerprinter);
  }

  /** UC-01, RESCORE and what-if entry: an empty builder. */
  public static CandidateProfileBuilder start(ApplicationId id, Clock clock, Fingerprinter f) {
    return new CandidateProfileBuilder(id, clock, f);
  }

  /** UC-02 / RETRY entry: continue construction from the persisted stage-2 result. */
  public static CandidateProfileBuilder resume(
      ApplicationId id, AnonymizedCv cv, Clock clock, Fingerprinter f) {
    return start(id, clock, f).withAnonymizedCv(cv);
  }

  // ---- Builder steps (append-once; restore(..) is the only way back) ----

  public CandidateProfileBuilder withExtractedText(ExtractedText t) {
    if (anonymizedCv != null)
      throw stepError("extractedText", "raw text cannot re-enter an anonymized profile");
    requireAbsent(extractedText, "extractedText");
    extractedText = nonNull(t, "extractedText");
    return this;
  }

  public CandidateProfileBuilder withAnonymizedCv(AnonymizedCv cv) {
    requireAbsent(anonymizedCv, "anonymizedCv");
    anonymizedCv = nonNull(cv, "anonymizedCv");
    extractedText = null; // FR-01.5: raw PII cannot reach stages 3-6
    return this;
  }

  public CandidateProfileBuilder withSkills(SkillSet s) {
    requirePresent(anonymizedCv, "anonymizedCv");
    requireAbsent(skills, "skills");
    skills = nonNull(s, "skills");
    return this;
  }

  public CandidateProfileBuilder withMatch(MatchResult m) {
    requirePresent(skills, "skills");
    requireAbsent(match, "match");
    match = nonNull(m, "match");
    return this;
  }

  public CandidateProfileBuilder withScore(Score s) {
    requirePresent(match, "match");
    requireAbsent(score, "score");
    score = nonNull(s, "score");
    return this;
  }

  public CandidateProfileBuilder withJustification(Justification j) {
    requirePresent(score, "score");
    requireAbsent(justification, "justification");
    justification = nonNull(j, "justification");
    return this;
  }

  // ---- Queries for validateInput hooks ----
  public boolean hasExtractedText() {
    return extractedText != null;
  }

  public boolean hasAnonymizedCv() {
    return anonymizedCv != null;
  }

  public boolean hasSkills() {
    return skills != null;
  }

  public boolean hasMatch() {
    return match != null;
  }

  public boolean hasScore() {
    return score != null;
  }

  // ---- Accessors only for parts a filter needs (no accessor for justification) ----
  public ApplicationId applicationId() {
    return id;
  }

  public ExtractedText extractedText() {
    return requirePresent(extractedText, "extractedText");
  }

  public AnonymizedCv anonymizedCv() {
    return requirePresent(anonymizedCv, "anonymizedCv");
  }

  public SkillSet skills() {
    return requirePresent(skills, "skills");
  }

  public MatchResult match() {
    return requirePresent(match, "match");
  }

  public Score score() {
    return requirePresent(score, "score");
  }

  /** The only way to obtain a CandidateProfile: all parts or nothing (ArchUnit profiles_only_from_builder). */
  public CandidateProfile build() {
    requirePresent(justification, "justification");
    return new CandidateProfile(id, anonymizedCv, skills, match, score, justification);
  }

  // ---- Memento: Originator side ----

  /** Pattern: Memento (Originator, createMemento) - PAT-04. Redacted iff no AnonymizedCv yet (7.2.3). */
  public ProfileMemento createMemento(Stage before) {
    Objects.requireNonNull(before);
    Instant now = clock.instant();
    if (anonymizedCv == null)
      return new RedactedSnapshot(before, id, now, summarize(extractedText));
    return new Snapshot(
        before,
        id,
        now,
        anonymizedCv,
        skills,
        match,
        score,
        justification); // shares immutable parts
  }

  /** Pattern: Memento (Originator, restore) - PAT-04. The type check happens INSIDE the Originator: legitimate. */
  public void restore(ProfileMemento memento) {
    Objects.requireNonNull(memento);
    switch (memento) {
      case Snapshot s when s.applicationId().equals(id) -> {
        extractedText = null;
        anonymizedCv = s.cv();
        skills = s.skills();
        match = s.match();
        score = s.score();
        justification = s.justification();
      }
      case RedactedSnapshot r -> throw new IllegalStateException("ERR-REPLAY-REDACTED");
      default ->
          throw new IllegalArgumentException(
              "ERR-MEMENTO-FOREIGN"); // other application or foreign class
    }
  }

  /**
   * Only the Originator reads two mementos and describes the difference (UC-04 step 3).
   * before = snapshot before stage k, after = snapshot before k.next() (COMPLETED after JUSTIFICATION).
   * The change is what stage k added; it is read from `after` because `after` contains every part built before k.next().
   */
  public static StageChange changeBetween(ProfileMemento before, ProfileMemento after) {
    Objects.requireNonNull(before);
    Objects.requireNonNull(after);
    if (!before.applicationId().equals(after.applicationId()))
      throw new IllegalArgumentException("ERR-MEMENTO-FOREIGN");
    if (before.before() == Stage.COMPLETED || before.before().next() != after.before())
      throw new IllegalArgumentException("ERR-MEMENTO-FOREIGN"); // DEC-MEM-02: adjacent only
    return switch (after) {
      case RedactedSnapshot r when r.before() == Stage.ANONYMIZATION -> // change made by PARSING
          new StageChange.Parsing(
              r.summary().method(), r.summary().ocrConfidence(), r.summary().presentSections());
      case Snapshot s ->
          switch (s.before()) { // exhaustive over Stage, no default
            case SKILL_EXTRACTION -> anonymizationChange(s.cv());
            case MATCHING ->
                new StageChange.SkillExtraction(
                    s.skills().names(), s.skills().droppedForMissingEvidence());
            case SCORING -> new StageChange.Matching(s.match().metIds(), s.match().notMetIds());
            case JUSTIFICATION ->
                new StageChange.Scoring(s.score().value(), s.score().strategyName());
            case COMPLETED -> new StageChange.Justification(s.justification().summary());
            case PARSING, ANONYMIZATION ->
                throw new IllegalArgumentException(
                    "ERR-MEMENTO-FOREIGN"); // excluded by Snapshot's invariant
          };
      default -> throw new IllegalArgumentException("ERR-MEMENTO-FOREIGN");
    };
  }

  /** The ANONYMIZATION change from the CV it produced (DEC-MEM-02); also used for runs paused after UC-01. */
  public static StageChange.Anonymization anonymizationChange(AnonymizedCv cv) {
    Objects.requireNonNull(cv);
    return new StageChange.Anonymization(cv.totalReplacements(), cv.imagesRemoved());
  }

  private RedactedSummary summarize(ExtractedText raw) {
    if (raw == null) return RedactedSummary.nothingExtracted();
    List<SectionType> present =
        raw.sections().entrySet().stream()
            .filter(e -> !e.getValue().isBlank())
            .map(Map.Entry::getKey)
            .toList();
    return new RedactedSummary(
        present,
        raw.method(),
        raw.ocrConfidence(),
        fingerprinter.hmacHex(raw.text()),
        raw.pageCount(),
        raw.imageCount());
  }

  // ---- guards ----

  private <T> T requirePresent(T part, String name) {
    if (part == null) throw stepError(name, "missing, the previous stage has not run");
    return part;
  }

  private void requireAbsent(Object part, String name) {
    if (part != null) throw stepError(name, "already built, use restore(memento) to replay");
  }

  private <T> T nonNull(T value, String name) {
    if (value == null)
      throw new NullPointerException(
          CODE + " CandidateProfileBuilder." + name + ": must not be null");
    return value;
  }

  private IllegalStateException stepError(String part, String rule) {
    return new IllegalStateException(
        CODE + " CandidateProfileBuilder." + part + ": " + rule + " (" + id.displayId() + ")");
  }

  /** J-12: never print parts; only the id and which parts exist. */
  @Override
  public String toString() {
    List<String> parts = new ArrayList<>(6);
    if (extractedText != null) parts.add("extractedText");
    if (anonymizedCv != null) parts.add("anonymizedCv");
    if (skills != null) parts.add("skills");
    if (match != null) parts.add("match");
    if (score != null) parts.add("score");
    if (justification != null) parts.add("justification");
    return "CandidateProfileBuilder[" + id.displayId() + ", parts=" + parts + "]";
  }

  // ---- Memento: wide interface (private nested records, nestmates of the Originator) ----

  /** Pattern: Memento (Memento, wide interface) - PAT-04. Components visible only inside the Originator. */
  private record Snapshot(
      Stage before,
      ApplicationId applicationId,
      Instant createdAt,
      AnonymizedCv cv,
      SkillSet skills,
      MatchResult match,
      Score score,
      Justification justification)
      implements ProfileMemento {
    private Snapshot { // DEC-MEM-01: the rules of MementoState.Full (5.5.9)
      notNull(before, "Snapshot.before");
      check(
          before.compareTo(Stage.SKILL_EXTRACTION) >= 0,
          "Snapshot.before",
          "full snapshots start before SKILL_EXTRACTION");
      notNull(applicationId, "Snapshot.applicationId");
      notNull(createdAt, "Snapshot.createdAt");
      notNull(cv, "Snapshot.cv");
      presentIff(skills, before.compareTo(Stage.MATCHING) >= 0, "Snapshot.skills");
      presentIff(match, before.compareTo(Stage.SCORING) >= 0, "Snapshot.match");
      presentIff(score, before.compareTo(Stage.JUSTIFICATION) >= 0, "Snapshot.score");
      presentIff(justification, before == Stage.COMPLETED, "Snapshot.justification");
    }

    @Override
    public boolean isRedacted() {
      return false;
    }

    @Override
    public Optional<RedactedSummary> redactedSummary() {
      return Optional.empty();
    }

    /** Opacity: Object methods are reachable through the narrow interface; never print the wide state (J-12). */
    @Override
    public String toString() {
      return "ProfileMemento[" + applicationId.displayId() + ", before " + before + "]";
    }
  }

  /** Pattern: Memento (Memento, redacted variant) - PAT-04. FR-04.4: summary only, never raw text; not restorable. */
  private record RedactedSnapshot(
      Stage before, ApplicationId applicationId, Instant createdAt, RedactedSummary summary)
      implements ProfileMemento {
    private RedactedSnapshot { // DEC-MEM-01: the rules of MementoState.Redacted (5.5.9)
      notNull(before, "RedactedSnapshot.before");
      check(
          before == Stage.PARSING || before == Stage.ANONYMIZATION,
          "RedactedSnapshot.before",
          "redacted snapshots exist only before PARSING and ANONYMIZATION");
      notNull(applicationId, "RedactedSnapshot.applicationId");
      notNull(createdAt, "RedactedSnapshot.createdAt");
      notNull(summary, "RedactedSnapshot.summary");
      check(
          (before == Stage.PARSING) == summary.extractedNothing(),
          "RedactedSnapshot.summary",
          "before PARSING nothing is extracted; before ANONYMIZATION the summary describes the"
              + " extracted text");
    }

    @Override
    public boolean isRedacted() {
      return true;
    }

    @Override
    public Optional<RedactedSummary> redactedSummary() {
      return Optional.of(summary);
    }

    @Override
    public String toString() {
      return "ProfileMemento[" + applicationId.displayId() + ", before " + before + ", redacted]";
    }
  }

  private static void presentIff(Object part, boolean expected, String where) {
    check(
        (part != null) == expected,
        where,
        expected ? "required for this stage label" : "must be absent for this stage label");
  }

  // ---- The one explicit opening of the wide interface ----

  /**
   * Pattern: Memento (controlled persistence gate) - PAT-04.
   * Used only by ..infrastructure.persistence.. and ..infrastructure.json.. (ArchUnit A20 only_persistence_opens_mementos).
   */
  public static final class MementoCodec {
    private MementoCodec() {}

    public static MementoState encode(ProfileMemento m) {
      return switch (Objects.requireNonNull(m)) {
        case Snapshot s ->
            new MementoState.Full(
                s.before(),
                s.applicationId(),
                s.createdAt(),
                s.cv(),
                s.skills(),
                s.match(),
                s.score(),
                s.justification());
        case RedactedSnapshot r ->
            new MementoState.Redacted(r.before(), r.applicationId(), r.createdAt(), r.summary());
        default -> throw new IllegalArgumentException("ERR-MEMENTO-FOREIGN");
      };
    }

    public static ProfileMemento decode(MementoState state) {
      return switch (Objects.requireNonNull(
          state)) { // MementoState is sealed: exhaustive, no default
        case MementoState.Full f ->
            new Snapshot(
                f.before(),
                f.applicationId(),
                f.createdAt(),
                f.cv(),
                f.skills(),
                f.match(),
                f.score(),
                f.justification());
        case MementoState.Redacted r ->
            new RedactedSnapshot(r.before(), r.applicationId(), r.createdAt(), r.summary());
      };
    }
  }
}
