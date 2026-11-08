package tr.edu.etu.singleton.ecsp.application;

/** Disjoint buckets (13.12): total = scored + pending + needsReview + failed + inProgress (inProgress not exposed). */
public record RankingCounts(int total, int scored, int pending, int needsReview, int failed) {}
