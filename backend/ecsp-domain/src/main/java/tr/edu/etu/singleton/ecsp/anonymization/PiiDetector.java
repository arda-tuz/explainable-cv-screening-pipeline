package tr.edu.etu.singleton.ecsp.anonymization;

/**
 * Pattern: Strategy (Strategy) - PAT-03. One way of finding personal data in the normalized CV text. Implementations
 * are interchangeable (rule tree, seeds, NER model, gazetteer, Null Object) and never rewrite text.
 * Contract: never throws for content; a detector that cannot run returns DetectorReport.unavailable(id()).
 *
 * <p>Teaching points (4.7, 9.22): the second place we use Strategy, next to scoring. The ensemble only knows this
 * interface, so a new detector is one new class plus one line in the assembly. A model that can't run is replaced by
 * UnavailableDetector instead of a null check, and its UNAVAILABLE status forces a review, because "the detector did
 * not run" must never look the same as "nothing found". Propagation is a Decorator around the ensemble: same interface,
 * and it only ever adds spans.
 */
public interface PiiDetector {

  /** RULES, SEED, NER, GAZETTEER or PROPAGATION; recorded in every DetectorProvenance. */
  String id();

  DetectorReport detect(DetectionInput input);
}
