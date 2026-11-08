const FALLBACK = '/postings';

/** Redirect target after login (16.6): only same-origin paths, never `//host`, `/login` or a backslash. */
export function safeNext(next: string | null | undefined): string {
  if (!next) return FALLBACK;
  if (
    !next.startsWith('/') ||
    next.startsWith('//') ||
    next.startsWith('/login') ||
    next.includes('\\')
  ) {
    return FALLBACK;
  }
  return next;
}
