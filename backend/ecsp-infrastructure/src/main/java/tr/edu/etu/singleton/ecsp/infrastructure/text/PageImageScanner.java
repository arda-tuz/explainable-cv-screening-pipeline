package tr.edu.etu.singleton.ecsp.infrastructure.text;

import java.io.IOException;
import java.util.List;
import org.apache.pdfbox.contentstream.PDFStreamEngine;
import org.apache.pdfbox.contentstream.operator.DrawObject;
import org.apache.pdfbox.contentstream.operator.Operator;
import org.apache.pdfbox.contentstream.operator.OperatorName;
import org.apache.pdfbox.contentstream.operator.state.Concatenate;
import org.apache.pdfbox.contentstream.operator.state.Restore;
import org.apache.pdfbox.contentstream.operator.state.Save;
import org.apache.pdfbox.contentstream.operator.state.SetGraphicsStateParameters;
import org.apache.pdfbox.contentstream.operator.state.SetMatrix;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.graphics.PDXObject;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.util.Matrix;

/**
 * Counts images actually DRAWN on a page (not merely listed in resources) and the largest one's page coverage
 * (PDFBox example PrintImageLocations). Pixels are never decoded. Adaptee-side helper of PdfBoxTextExtractor.
 */
final class PageImageScanner extends PDFStreamEngine {

  record Stats(int drawnImages, double maxCoverage /* 0..1 */) {}

  private final double pageArea;
  private int drawnImages;
  private double maxCoverage;

  private PageImageScanner(PDPage page) {
    PDRectangle box = page.getCropBox();
    this.pageArea = Math.max(0.0, (double) box.getWidth() * box.getHeight());
    addOperator(new Concatenate(this));
    // reached only for a "Do" without operands; processOperator handles "Do" itself
    addOperator(new DrawObject(this));
    addOperator(new SetGraphicsStateParameters(this));
    addOperator(new Save(this));
    addOperator(new Restore(this));
    addOperator(new SetMatrix(this));
  }

  static Stats scan(PDPage page) throws IOException {
    try {
      PageImageScanner scanner = new PageImageScanner(page);
      scanner.processPage(page);
      return new Stats(scanner.drawnImages, Math.min(1.0, scanner.maxCoverage));
    } catch (RuntimeException e) {
      throw new IOException("ERR-DOCUMENT-UNREADABLE", e);
    }
  }

  @Override
  protected void processOperator(Operator operator, List<COSBase> operands) throws IOException {
    String name = operator.getName();
    if (OperatorName.DRAW_OBJECT.equals(name)
        && !operands.isEmpty()
        && operands.get(0) instanceof COSName objectName) {
      PDXObject xobject = getResources().getXObject(objectName);
      if (xobject instanceof PDImageXObject) {
        drawnImages++;
        Matrix ctm = getGraphicsState().getCurrentTransformationMatrix();
        // image unit square -> page units
        double area = Math.abs((double) ctm.getScalingFactorX() * ctm.getScalingFactorY());
        if (pageArea > 0) maxCoverage = Math.max(maxCoverage, area / pageArea);
      } else if (xobject instanceof PDFormXObject form) {
        showForm(form); // images nested in form XObjects
      }
    } else if (OperatorName.BEGIN_INLINE_IMAGE.equals(name)) {
      drawnImages++; // inline image: counted, coverage not measured
    } else {
      super.processOperator(operator, operands);
    }
  }
}
