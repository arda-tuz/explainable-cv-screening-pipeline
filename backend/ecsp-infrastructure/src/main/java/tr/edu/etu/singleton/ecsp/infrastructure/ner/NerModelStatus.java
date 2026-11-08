package tr.edu.etu.singleton.ecsp.infrastructure.ner;

/** Whether the English NER model is usable after startup (read by NerHealthIndicator, 17.4, and by systemInfo, 13). No path, no content. */
public record NerModelStatus(boolean available) {}
