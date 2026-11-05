package tr.edu.etu.singleton.ecsp.infrastructure.ner;

import java.util.Map;

/**
 * The NER model of DEC-ANON-ENSEMBLE (9.22.4; English only, DEC-ANON-26): detector id, directory under ecsp.anonymization.ner.models-dir,
 * the label map of the model's config.json, whether the ONNX graph takes token_type_ids, and the classpath resource
 * of the OpenNLP sentence model. File names, URLs with pinned revisions and SHA-256 values are in the classpath
 * resource ner/models.lock (17.5.1), the single source for scripts/fetch-models and for the startup check.
 */
enum NerModel {
  ENGLISH(
      "NER",
      "en-distilbert-ner",
      Map.of(
          0, "O", 1, "B-PER", 2, "I-PER", 3, "B-ORG", 4, "I-ORG", 5, "B-LOC", 6, "I-LOC", 7,
          "B-MISC", 8, "I-MISC"),
      false,
      "opennlp-en-ud-ewt-sentence-1.3-2.5.4.bin");
  final String detectorId, directory, sentenceModelResource;
  final Map<Integer, String> labels;
  final boolean tokenTypeIds;

  NerModel(
      String detectorId,
      String directory,
      Map<Integer, String> labels,
      boolean tokenTypeIds,
      String sentenceModelResource) {
    this.detectorId = detectorId;
    this.directory = directory;
    this.labels = labels;
    this.tokenTypeIds = tokenTypeIds;
    this.sentenceModelResource = sentenceModelResource;
  }
}
