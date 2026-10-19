package tr.edu.etu.singleton.ecsp.port;

import java.math.BigDecimal;

/** Pattern: Adapter (Target) - PAT-07. Cumulative spend of this database (DEC-OPS-13, DEC-GW-04). */
public interface SpendLedger {
  /** Sum of cost_usd over every llm_request_log row, scale 6; 0.000000 for an empty log. Read-only, no lock. */
  BigDecimal totalUsd();
}
