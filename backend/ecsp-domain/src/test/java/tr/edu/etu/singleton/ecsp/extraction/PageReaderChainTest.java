package tr.edu.etu.singleton.ecsp.extraction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.image.BufferedImage;
import java.lang.reflect.Modifier;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import tr.edu.etu.singleton.ecsp.kernel.ExtractionMethod;
import tr.edu.etu.singleton.ecsp.port.OcrEngine;
import tr.edu.etu.singleton.ecsp.port.OcrFailedException;
import tr.edu.etu.singleton.ecsp.port.OcrHints;
import tr.edu.etu.singleton.ecsp.port.OcrResult;
import tr.edu.etu.singleton.ecsp.profile.PageText;

/** Demonstrates PAT-16 Chain of Responsibility; Ports and adapters. */
class PageReaderChainTest {

  // a broken font map: glyph ids instead of letters, so the text layer exists but is unusable
  private static final String GARBLED_LAYER =
      "G38G43G36G39G3A G38G43G36G39G3A G38G43G36G39G3A G38G43G36G39G3A G38G43G36G39G3A";

  private static final String GOOD_LAYER =
      "Software engineer with five years of experience in Java, Spring Boot and PostgreSQL.";
  private static final OcrResult RECOGNISED = new OcrResult("Senior Java Developer", 91.5, 19, 3);
  private static final OcrResult NOTHING = new OcrResult("", 0.0, 0, 0);

  private final TextLayerQualityGate gate = new TextLayerQualityGate(25);

  @Test
  void goodTextLayerIsHandledByTheTextLayerReaderWithoutRendering() {
    RecordingOcrEngine engine = new RecordingOcrEngine(RECOGNISED);
    CountingImage image = new CountingImage();

    PageText page =
        PageReaders.forPdf(gate, engine, true).read(new PageInput(1, GOOD_LAYER, 0.06, image));

    assertThat(page.method()).isEqualTo(ExtractionMethod.PDF_TEXT_LAYER);
    assertThat(page.text()).isEqualTo(GOOD_LAYER);
    assertThat(page.ocrConfidence()).isNull();
    assertThat(image.calls.get()).isZero();
    assertThat(engine.calls.get()).isZero();
  }

  @Test
  void badTextLayerIsPassedOnAndOcrIsCalledOnce() {
    RecordingOcrEngine engine = new RecordingOcrEngine(RECOGNISED);
    CountingImage image = new CountingImage();

    PageText page =
        PageReaders.forPdf(gate, engine, true).read(new PageInput(2, GARBLED_LAYER, 0.0, image));

    assertThat(engine.calls.get()).isEqualTo(1);
    assertThat(engine.lastHints).isEqualTo(OcrHints.PDF_PAGE);
    assertThat(image.calls.get()).isEqualTo(1);
    assertThat(page.method()).isEqualTo(ExtractionMethod.OCR);
    assertThat(page.text()).isEqualTo("Senior Java Developer");
    assertThat(page.ocrConfidence()).isEqualTo(91.5);
    assertThat(page.pageNumber()).isEqualTo(2);
  }

  @Test
  void zeroOcrCharactersEndAtTheTerminalWithMethodOcr() {
    RecordingOcrEngine engine = new RecordingOcrEngine(NOTHING);

    PageText page =
        PageReaders.forPdf(gate, engine, true)
            .read(new PageInput(3, "Page 3", 0.98, new CountingImage()));

    assertThat(engine.calls.get()).isEqualTo(1);
    assertThat(page.method()).isEqualTo(ExtractionMethod.OCR);
    assertThat(page.text()).isEmpty();
    assertThat(page.ocrConfidence()).isEqualTo(0.0);
  }

  @Test
  void chainWithoutOcrNeverCallsTheEngine() {
    RecordingOcrEngine engine = new RecordingOcrEngine(RECOGNISED);
    CountingImage image = new CountingImage();

    PageText page = PageReaders.forPdf(gate, engine, false).read(new PageInput(1, "", 1.0, image));

    assertThat(engine.calls.get()).isZero();
    assertThat(image.calls.get()).isZero();
    assertThat(page.method()).isEqualTo(ExtractionMethod.PDF_TEXT_LAYER);
    assertThat(page.text()).isEmpty();
    assertThat(page.ocrConfidence()).isNull();
  }

  @Test
  void ocrFailureIsNotPassedOnToTheTerminal() {
    OcrEngine failing = new FailingOcrEngine();
    PageReader chain = PageReaders.forPdf(gate, failing, true);

    assertThatThrownBy(() -> chain.read(new PageInput(1, "", 1.0, new CountingImage())))
        .isInstanceOf(OcrFailedException.class)
        .hasMessage("ERR-OCR-FAILED");
  }

  @Test
  void everyChainEndsWithATerminalAndForwardingIsFinal() throws NoSuchMethodException {
    UnreadablePageReader terminal = new UnreadablePageReader(ExtractionMethod.OCR);

    assertThatThrownBy(() -> new TextLayerPageReader(gate, null))
        .isInstanceOf(NullPointerException.class);
    assertThatThrownBy(
            () -> new OcrPageReader(new RecordingOcrEngine(RECOGNISED), OcrHints.PDF_PAGE, null))
        .isInstanceOf(NullPointerException.class);
    assertThat(terminal.read(new PageInput(4, GOOD_LAYER, 0.0, new CountingImage())).text())
        .isEmpty();
    assertThat(Modifier.isFinal(PageReader.class.getMethod("read", PageInput.class).getModifiers()))
        .isTrue();
  }

  /** Fake behind the OcrEngine port: records how often and with which hint the chain called it. */
  private static final class RecordingOcrEngine implements OcrEngine {
    private final OcrResult answer;
    private final AtomicInteger calls = new AtomicInteger();
    private volatile OcrHints lastHints;

    RecordingOcrEngine(OcrResult answer) {
      this.answer = answer;
    }

    @Override
    public boolean isAvailable() {
      return true;
    }

    @Override
    public OcrResult recognize(BufferedImage page, OcrHints hints) {
      calls.incrementAndGet();
      lastHints = hints;
      return answer;
    }
  }

  /** Fake behind the OcrEngine port that fails like the real engine would. */
  private static final class FailingOcrEngine implements OcrEngine {
    @Override
    public boolean isAvailable() {
      return true;
    }

    @Override
    public OcrResult recognize(BufferedImage page, OcrHints hints) {
      throw new OcrFailedException("ERR-OCR-FAILED");
    }
  }

  /** Lazy page image that counts how often the chain rendered it. */
  private static final class CountingImage implements Supplier<BufferedImage> {
    private final AtomicInteger calls = new AtomicInteger();

    @Override
    public BufferedImage get() {
      calls.incrementAndGet();
      return new BufferedImage(1, 1, BufferedImage.TYPE_BYTE_GRAY);
    }
  }
}
