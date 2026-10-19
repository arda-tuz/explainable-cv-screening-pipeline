package tr.edu.etu.singleton.ecsp.port;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;

/** Pattern: Abstract Factory (AbstractProduct C) - PAT-14. A value object: between families it varies in data, not behaviour. */
public record PriceTable(Map<String, ModelPrice> byModel) {
  public PriceTable {
    byModel = Map.copyOf(byModel);
  } // section 3.5.3 calls new PriceTable(map)

  /** Fake family: an empty table; every model costs 0. */
  public static PriceTable free() {
    return new PriceTable(Map.of());
  }

  public boolean isFree() {
    return byModel.isEmpty();
  }

  /** Free table -> ZERO; priced table without the model -> UnknownModelException(ERR-UNKNOWN-MODEL). */
  public ModelPrice priceOf(String model) {
    if (isFree()) return ModelPrice.ZERO;
    ModelPrice p = byModel.get(model);
    if (p == null) throw new UnknownModelException("ERR-UNKNOWN-MODEL");
    return p;
  }

  public BigDecimal costUsd(
      String model, int inputTokens, int outputTokens, int cacheReadTokens, int cacheWriteTokens) {
    return priceOf(model).costUsd(inputTokens, outputTokens, cacheReadTokens, cacheWriteTokens);
  }

  /** Priced model ids, ascending (the Anthropic table has exactly one: claude-haiku-5-5). */
  public List<String> pricedModels() {
    return byModel.keySet().stream().sorted().toList();
  }

  /** USD per million tokens ({@code ecsp.llm.pricing.<model-id>.{input,output,cache-read,cache-write}-per-mtok}). */
  public record ModelPrice(
      BigDecimal inputPerMtok,
      BigDecimal outputPerMtok,
      BigDecimal cacheReadPerMtok,
      BigDecimal cacheWritePerMtok) {
    public static final ModelPrice ZERO =
        new ModelPrice(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
    private static final BigDecimal MILLION = BigDecimal.valueOf(1_000_000);

    public ModelPrice {
      for (BigDecimal v :
          List.of(
              inputPerMtok,
              outputPerMtok,
              cacheReadPerMtok,
              cacheWritePerMtok)) // List.of rejects null
      if (v.signum() < 0) throw new IllegalArgumentException("prices must not be negative");
    }

    /** cost = (in x input + out x output + cacheRead x cacheRead + cacheWrite x cacheWrite) / 10^6, scale 6, HALF_UP. */
    public BigDecimal costUsd(int in, int out, int cacheRead, int cacheWrite) {
      return inputPerMtok
          .multiply(BigDecimal.valueOf(in))
          .add(outputPerMtok.multiply(BigDecimal.valueOf(out)))
          .add(cacheReadPerMtok.multiply(BigDecimal.valueOf(cacheRead)))
          .add(cacheWritePerMtok.multiply(BigDecimal.valueOf(cacheWrite)))
          .divide(MILLION, 6, RoundingMode.HALF_UP);
    }
  }
}
