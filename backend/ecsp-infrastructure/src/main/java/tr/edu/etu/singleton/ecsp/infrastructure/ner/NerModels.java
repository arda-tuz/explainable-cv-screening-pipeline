package tr.edu.etu.singleton.ecsp.infrastructure.ner;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import opennlp.dl.InferenceOptions;
import opennlp.dl.namefinder.NameFinderDL;
import opennlp.tools.sentdetect.SentenceDetectorME;
import opennlp.tools.sentdetect.SentenceModel;
import tr.edu.etu.singleton.ecsp.anonymization.DetectionInput;
import tr.edu.etu.singleton.ecsp.anonymization.DetectorStatus;
import tr.edu.etu.singleton.ecsp.anonymization.PiiDetector;
import tr.edu.etu.singleton.ecsp.anonymization.UnavailableDetector;
import tr.edu.etu.singleton.ecsp.anonymization.rules.NameProfile;
import tr.edu.etu.singleton.ecsp.profile.DocumentHints;

/**
 * Loader and factory of the English NER detector (DEC-ARC-12), built once by EcspAssembly. Never throws: NER disabled, a
 * model file missing or not matching ner/models.lock (SHA-256), ONNX natives that do not load (UnsatisfiedLinkError)
 * or a failing warm-up inference make detector() an UnavailableDetector (Null Object) under the same id "NER",
 * logged once; the stage then forces NEEDS_REVIEW (9.22.10). Owns the ONNX session and the daemon worker
 * of the per-document timeout; close() releases both. Not a pattern participant.
 */
public final class NerModels implements AutoCloseable {

  static final String LOCK = "ner/models.lock";
  static final int DOCUMENT_SPLIT_TOKENS = 200;
  static final int SPLIT_OVERLAP_TOKENS = 50;
  static final String WARM_UP = "Mary Carter worked with John Smith in London.";
  private static final System.Logger LOG = System.getLogger(NerModels.class.getName());

  private final PiiDetector detector;
  private final ExecutorService worker;

  private NerModels(PiiDetector detector, ExecutorService worker) {
    this.detector = detector;
    this.worker = worker;
  }

  public static NerModels load(Path modelsDir, boolean enabled, Duration timeout) {
    ExecutorService worker =
        Executors.newCachedThreadPool(
            Thread.ofPlatform().daemon(true).name("ecsp-ner-", 1).factory());
    List<String[]> lock = lockEntries(); // {sha256, "models/<dir>/<file>", url}
    return new NerModels(
        create(NerModel.ENGLISH, enabled, modelsDir, lock, timeout, worker), worker);
  }

  /** The English NER detector, or an UnavailableDetector("NER") when it could not be loaded. */
  public PiiDetector detector() {
    return detector;
  }

  public NerModelStatus status() {
    return new NerModelStatus(detector instanceof OnnxNerDetector);
  }

  @Override
  public void close() {
    worker.shutdownNow();
  }

  private static PiiDetector create(
      NerModel m,
      boolean enabled,
      Path modelsDir,
      List<String[]> lock,
      Duration timeout,
      ExecutorService worker) {
    if (!enabled) return unavailable(m, "disabled");
    Path dir = modelsDir.resolve(m.directory);
    int files = 0;
    for (String[] e : lock) {
      String prefix = "models/" + m.directory + "/";
      if (!e[1].startsWith(prefix)) continue;
      files++;
      String problem = verify(dir.resolve(e[1].substring(prefix.length())), e[0]);
      if (problem != null) return unavailable(m, problem);
    }
    if (files == 0) return unavailable(m, "not-in-lock");
    try {
      InferenceOptions options = new InferenceOptions();
      options.setIncludeTokenTypeIds(m.tokenTypeIds); // DistilBERT: false
      options.setDocumentSplitSize(DOCUMENT_SPLIT_TOKENS);
      options.setSplitOverlapSize(SPLIT_OVERLAP_TOKENS);
      SentenceDetectorME sentences;
      try (InputStream in =
          NerModels.class.getClassLoader().getResourceAsStream(m.sentenceModelResource)) {
        if (in == null) return unavailable(m, "sentence-model-missing");
        sentences = new SentenceDetectorME(new SentenceModel(in));
      }
      NameFinderDL finder =
          new NameFinderDL(
              dir.resolve("model.onnx").toFile(),
              dir.resolve("vocab.txt").toFile(),
              m.labels,
              options,
              sentences);
      OnnxNerDetector detector =
          new OnnxNerDetector(m.detectorId, finder, sentences, timeout, worker);
      DetectionInput probe =
          DetectionInput.of(WARM_UP, NameProfile.none(List.of()), 0, DocumentHints.none(), 0.5);
      if (detector.detect(probe).status() != DetectorStatus.RAN) return unavailable(m, "warm-up");
      LOG.log(System.Logger.Level.INFO, "event=ner.ready detector={0}", m.detectorId);
      return detector;
    } catch (Exception
        | LinkageError e) { // IOException, checked OrtException, UnsatisfiedLinkError (no natives)
      return unavailable(m, e.getClass().getSimpleName());
    }
  }

  /** Lines {@code "<sha256> <models/dir/file> <url>"} of the classpath lock file; comments and blank lines skipped. */
  static List<String[]> lockEntries() {
    List<String[]> out = new ArrayList<>();
    try (InputStream in = NerModels.class.getClassLoader().getResourceAsStream(LOCK)) {
      if (in == null) return out; // -> "not-in-lock"
      try (BufferedReader r =
          new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
        for (String line; (line = r.readLine()) != null; ) {
          String t = line.strip();
          if (t.isEmpty() || t.startsWith("#")) continue;
          String[] f = t.split("\\s+");
          if (f.length == 3) out.add(f);
        }
      }
    } catch (IOException e) {
      LOG.log(System.Logger.Level.WARNING, "event=ner.lock.unreadable");
    }
    return out;
  }

  /** null if the file exists with the pinned SHA-256, else the problem code. */
  static String verify(Path file, String sha256) {
    try {
      if (!Files.isRegularFile(file)) return "missing";
      MessageDigest sha = MessageDigest.getInstance("SHA-256");
      try (InputStream in = Files.newInputStream(file)) {
        byte[] buf = new byte[1 << 20];
        for (int r; (r = in.read(buf)) > 0; ) sha.update(buf, 0, r);
      }
      return HexFormat.of().formatHex(sha.digest()).equals(sha256) ? null : "checksum";
    } catch (IOException | NoSuchAlgorithmException e) {
      return "unreadable";
    }
  }

  private static PiiDetector unavailable(NerModel m, String cause) {
    LOG.log(
        System.Logger.Level.WARNING,
        "event=ner.unavailable detector={0} cause={1}",
        m.detectorId,
        cause);
    return new UnavailableDetector(m.detectorId);
  }
}
