package tr.edu.etu.singleton.ecsp.infrastructure.text;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.FloatBuffer;
import javax.imageio.ImageIO;
import net.sourceforge.lept4j.Leptonica1;
import net.sourceforge.lept4j.Pix;
import net.sourceforge.lept4j.util.LeptUtils;

/**
 * Prepares rendered PDF pages for OCR: 8-bit gray, deskew. Never binarizes (Tesseract's own Otsu/Sauvola thresholding
 * is better). Not a pattern participant.
 */
public final class ImagePreprocessor {

  static final float MIN_DESKEW_DEGREES = 0.3f; // smaller corrections are skipped
  private static final System.Logger LOG = System.getLogger(ImagePreprocessor.class.getName());

  public ImagePreprocessor() {
    ImageIO.setUseCache(false); // DEC-EXT-15: before any image decoding
  }

  /** A PDF page rendered GRAY at the render DPI (8.5.3): deskew only. */
  public BufferedImage forPdfPage(BufferedImage rendered) {
    return deskew(toGray(rendered));
  }

  static BufferedImage toGray(BufferedImage src) {
    if (src.getType() == BufferedImage.TYPE_BYTE_GRAY) return src;
    BufferedImage gray =
        new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_BYTE_GRAY);
    Graphics2D g = gray.createGraphics();
    try {
      g.setColor(Color.WHITE);
      g.fillRect(0, 0, src.getWidth(), src.getHeight()); // transparent pixels become white
      g.drawImage(src, 0, 0, null); // SrcOver composite, luminance conversion by Java2D
    } finally {
      g.dispose();
    }
    return gray;
  }

  /** Leptonica skew search (+-7 degrees); best effort: any library failure keeps the original image. */
  static BufferedImage deskew(BufferedImage gray) {
    Pix pix = null, out = null;
    try {
      pix = LeptUtils.convertImageToPix(gray); // PNG round trip in memory inside Lept4J
      FloatBuffer angle = FloatBuffer.allocate(1), confidence = FloatBuffer.allocate(1);
      out = Leptonica1.pixFindSkewAndDeskew(pix, 0, angle, confidence);
      if (out == null || Math.abs(angle.get(0)) < MIN_DESKEW_DEGREES) return gray;
      return toGray(LeptUtils.convertPixToImage(out));
    } catch (IOException | RuntimeException e) {
      LOG.log(
          System.Logger.Level.WARNING,
          "event=ocr.deskew.skipped exception={0}",
          e.getClass().getName());
      return gray;
    } finally {
      if (out != null) LeptUtils.disposePix(out);
      if (pix != null) LeptUtils.disposePix(pix);
    }
  }
}
