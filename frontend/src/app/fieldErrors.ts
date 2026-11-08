export interface FieldPathOptions {
  /** Removed from the start of a server path (Settings: `strategyConfig.`, because its form value is the body itself). */
  stripPrefix?: string;
}

/**
 * Steps 1-3 of the applyFieldErrors algorithm (16.9): a request-body path as the API emits it (DEC-API-06) becomes a
 * Mantine form path (`requirements[2].text` -> `requirements.2.text`). No other path mapping exists in the client.
 */
export function toFormPath(field: string, options: FieldPathOptions = {}): string {
  let path = field;
  if (options.stripPrefix && path.startsWith(options.stripPrefix)) {
    path = path.slice(options.stripPrefix.length);
  }
  return path.replace(/\[(\d+)\]/g, '.$1');
}
