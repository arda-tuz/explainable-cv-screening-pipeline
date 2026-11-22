package tr.edu.etu.singleton.ecsp.extraction;

/** Pattern: Proxy (smart-reference output) - PAT-17. Counters since startup; read by ScreeningService.systemInfo() (13, 15). */
public record OcrStats(long inFlight, long total, long timeouts, boolean available) {}
