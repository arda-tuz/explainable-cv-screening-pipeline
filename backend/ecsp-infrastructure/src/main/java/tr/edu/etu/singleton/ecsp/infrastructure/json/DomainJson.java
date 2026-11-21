package tr.edu.etu.singleton.ecsp.infrastructure.json;

import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;
import tr.edu.etu.singleton.ecsp.anonymization.RedactionSpan;
import tr.edu.etu.singleton.ecsp.kernel.LlmCallMetadata;
import tr.edu.etu.singleton.ecsp.kernel.ReviewReason;
import tr.edu.etu.singleton.ecsp.posting.StrategyConfig;
import tr.edu.etu.singleton.ecsp.profile.AnonymizedCv;
import tr.edu.etu.singleton.ecsp.profile.CandidateProfile;

/**
 * Pattern: Adapter (Adapter) - PAT-07. Target: every JSON column of 5.9 except mementos; Adaptee: Jackson 3.
 * The only class outside profile.CandidateProfileBuilder that calls the CandidateProfile constructor (via Jackson,
 * ArchUnit profiles_only_from_builder allows ..infrastructure.json..).
 */
public final class DomainJson {
  public static final String PROFILE_CORRUPT = "ERR-PROFILE-CORRUPT";
  public static final String STORE_CORRUPT = "ERR-STORE-CORRUPT";
  private static final String PROFILE_PREFIX = "{\"formatVersion\":1,";

  private static final TypeReference<List<LlmCallMetadata>> CALLS = new TypeReference<>() {};
  private static final TypeReference<Map<String, String>> FACTS = new TypeReference<>() {};
  private static final TypeReference<List<ReviewReason>> REASONS = new TypeReference<>() {};
  private static final TypeReference<List<String>> STRINGS = new TypeReference<>() {};
  private static final TypeReference<List<RedactionSpan>> SPANS = new TypeReference<>() {};

  private final JsonMapper mapper = EcspJson.mapper();

  // ---- candidate_profile.profile_json (enveloped, JS-9) ----
  public String writeProfile(CandidateProfile profile) {
    return PROFILE_PREFIX + write(profile).substring(1);
  }

  public CandidateProfile readProfile(String stored) {
    if (stored == null || !stored.startsWith(PROFILE_PREFIX))
      throw new IllegalStateException(PROFILE_CORRUPT);
    return read(
        "{" + stored.substring(PROFILE_PREFIX.length()), CandidateProfile.class, PROFILE_CORRUPT);
  }

  // ---- plain documents (no envelope) ----
  public String writeStrategyConfig(StrategyConfig c) {
    return write(c);
  }

  public StrategyConfig readStrategyConfig(String s) {
    return read(s, StrategyConfig.class, STORE_CORRUPT);
  }

  public String writeAnonymizedCv(AnonymizedCv cv) {
    return write(cv);
  }

  public AnonymizedCv readAnonymizedCv(String s) {
    return read(s, AnonymizedCv.class, STORE_CORRUPT);
  }

  public String writeLlmCall(LlmCallMetadata m) {
    return write(m);
  }

  public LlmCallMetadata readLlmCall(String s) {
    return read(s, LlmCallMetadata.class, STORE_CORRUPT);
  }

  public String writeLlmCalls(List<LlmCallMetadata> calls) {
    return mapper.writerFor(CALLS).writeValueAsString(List.copyOf(calls));
  }

  public List<LlmCallMetadata> readLlmCalls(String s) {
    return List.copyOf(read(s, CALLS, STORE_CORRUPT));
  }

  public String writeFacts(Map<String, String> facts) {
    return mapper.writerFor(FACTS).writeValueAsString(new TreeMap<>(facts));
  }

  public Map<String, String> readFacts(String s) {
    return read(s, FACTS, STORE_CORRUPT);
  }

  /** review_reasons: JSON array of names in enum order. */
  public String writeReviewReasons(Set<ReviewReason> reasons) {
    EnumSet<ReviewReason> ordered =
        reasons.isEmpty() ? EnumSet.noneOf(ReviewReason.class) : EnumSet.copyOf(reasons);
    return mapper.writerFor(REASONS).writeValueAsString(List.copyOf(ordered));
  }

  public Set<ReviewReason> readReviewReasons(String s) {
    List<ReviewReason> list = read(s, REASONS, STORE_CORRUPT);
    return list.isEmpty() ? EnumSet.noneOf(ReviewReason.class) : EnumSet.copyOf(list);
  }

  /** redactions_json: JSON array of RedactionSpan in stored order (ascending start, 9.22.9); detectors in their stored order. */
  public String writeRedactions(List<RedactionSpan> spans) {
    return mapper.writerFor(SPANS).writeValueAsString(List.copyOf(spans));
  }

  public List<RedactionSpan> readRedactions(String s) {
    return List.copyOf(read(s, SPANS, STORE_CORRUPT));
  }

  /** pii_fingerprints_json and acknowledged_pii_keys: JSON array of distinct strings, ascending (deterministic, R-DM-6). */
  public String writeSortedStrings(Collection<String> values) {
    return mapper.writerFor(STRINGS).writeValueAsString(List.copyOf(new TreeSet<>(values)));
  }

  public SortedSet<String> readSortedStrings(String s) {
    return Collections.unmodifiableSortedSet(new TreeSet<>(read(s, STRINGS, STORE_CORRUPT)));
  }

  private String write(Object value) {
    return mapper.writeValueAsString(Objects.requireNonNull(value));
  }

  private <T> T read(String json, Class<T> type, String code) {
    try {
      return mapper.readValue(Objects.requireNonNull(json), type);
    } catch (RuntimeException e) {
      EcspJson.logDecodeFailure(type.getSimpleName(), e);
      throw new IllegalStateException(code);
    } // never chained (DEC-DB-12)
  }

  private <T> T read(String json, TypeReference<T> type, String code) {
    try {
      return mapper.readValue(Objects.requireNonNull(json), type);
    } catch (RuntimeException e) {
      EcspJson.logDecodeFailure(type.getType().getTypeName(), e);
      throw new IllegalStateException(code);
    }
  }
}
