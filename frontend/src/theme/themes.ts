/** The looks a viewer can choose between (16.13). Both are light: the app has no dark scheme. */
export const THEME_NAMES = ['lumen', 'ink'] as const;
export type ThemeName = (typeof THEME_NAMES)[number];
export const DEFAULT_THEME: ThemeName = 'lumen';

const KEY = 'ecsp.theme';
let memoryTheme: ThemeName | null = null;

function isThemeName(value: string | null): value is ThemeName {
  return value !== null && (THEME_NAMES as readonly string[]).includes(value);
}

/** The viewer's choice for this browser tab (session storage, like the access token of 16.6), else the default. */
export function readThemeName(): ThemeName {
  try {
    const stored = sessionStorage.getItem(KEY);
    if (isThemeName(stored)) return stored;
  } catch {
    /* memory fallback only */
  }
  return memoryTheme ?? DEFAULT_THEME;
}

export function writeThemeName(name: ThemeName): void {
  memoryTheme = name;
  try {
    sessionStorage.setItem(KEY, name);
  } catch {
    /* memory fallback only */
  }
}

/** The style sheets select their rules by this attribute of the root element. */
export function markDocument(name: ThemeName): void {
  document.documentElement.dataset.ecspTheme = name;
}
