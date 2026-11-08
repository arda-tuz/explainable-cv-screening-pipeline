export interface Keyed<T> {
  key: string;
  item: T;
  /** 0-based position in the server list (used for anchors such as llm-<stage>-<position>). */
  position: number;
}

/**
 * Stable React keys for a server-ordered list whose items may repeat (two attempts of one LLM call share a hash, two
 * paragraphs may be equal): the item's own identity plus its occurrence count. The order is never changed (R-FE-2).
 */
export function keyed<T>(items: readonly T[], identity: (item: T) => string): Keyed<T>[] {
  const seen = new Map<string, number>();
  const out: Keyed<T>[] = [];
  for (const item of items) {
    const id = identity(item);
    const n = seen.get(id) ?? 0;
    seen.set(id, n + 1);
    out.push({ key: `${id}#${n}`, item, position: out.length });
  }
  return out;
}
