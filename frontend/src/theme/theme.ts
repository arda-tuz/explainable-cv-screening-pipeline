import {
  createTheme,
  defaultVariantColorsResolver,
  type MantineColorsTuple,
  type MantineThemeOverride,
  parseThemeColor,
  type VariantColorsResolver,
} from '@mantine/core';
import type { ThemeName } from './themes';

// Ink: shade 9 (#000000) is the light-scheme primary, shade 0 (#F4F4F2) the dark-scheme primary (16.13.1).
const inkShades: MantineColorsTuple = [
  '#F4F4F2',
  '#E7E7E4',
  '#D6D6D2',
  '#B8B8B4',
  '#8C8C8C',
  '#737373',
  '#5F5F5F',
  '#3D3D3D',
  '#191919',
  '#000000',
];

// The colours a component may ask for by name. They are not hues here: a warning or an error is the mark, the rest
// is ink on the panel tone (16.13.2), so no Alert, Badge or Notification brings a second accent.
const MARKED = new Set(['orange', 'red', 'yellow']);
const QUIET = new Set(['gray', 'blue', 'green', 'teal', 'cyan', 'indigo']);

const variantColorResolver: VariantColorsResolver = (input) => {
  const colors = defaultVariantColorsResolver(input);
  const name = input.color ?? input.theme.primaryColor;
  // A filled control in a marked colour is the confirm of something that cannot be undone: the mark itself.
  if (input.variant === 'filled' && MARKED.has(name))
    return {
      ...colors,
      background: 'var(--ecsp-mark)',
      hover: 'color-mix(in srgb, var(--ecsp-mark) 84%, #000000)',
      color: 'var(--ecsp-on-mark)',
      border: '1px solid transparent',
    };
  if (input.variant === 'light' || input.variant === 'outline' || input.variant === 'filled') {
    if (MARKED.has(name))
      return {
        ...colors,
        background: 'var(--ecsp-mark-wash)',
        hover: 'var(--ecsp-mark-wash)',
        color: 'var(--mantine-color-text)',
        border: '1px solid transparent',
      };
    if (QUIET.has(name))
      return {
        ...colors,
        background: 'var(--ecsp-bg-panel)',
        hover: 'var(--ecsp-bg-subtle)',
        color: 'var(--mantine-color-text)',
        border: '1px solid transparent',
      };
  }
  if ((MARKED.has(name) || QUIET.has(name)) && input.variant !== 'white')
    return { ...colors, color: 'var(--mantine-color-text)', hover: 'var(--ecsp-bg-subtle)' };
  const parsed = parseThemeColor({ color: name, theme: input.theme });
  const isInk = parsed.isThemeColor && parsed.color === 'ink' && parsed.shade === undefined;
  if (!isInk) return colors;
  // Mantine picks the label of a filled control once, from the light-scheme shade. The ink fill flips with the
  // colour scheme (black bar, white bar), so its label takes --ecsp-on-ink, which flips with it.
  if (input.variant === 'filled')
    return {
      ...colors,
      background: 'var(--ecsp-ink)',
      hover: 'var(--ecsp-ink-hover)',
      color: 'var(--ecsp-on-ink)',
    };
  if (input.variant === 'light')
    return {
      ...colors,
      background: 'var(--ecsp-bg-panel)',
      hover: 'var(--ecsp-bg-subtle)',
      color: 'var(--mantine-color-text)',
    };
  if (input.variant === 'subtle' || input.variant === 'transparent')
    return {
      ...colors,
      hover: input.variant === 'subtle' ? 'var(--ecsp-bg-subtle)' : 'transparent',
      color: 'var(--mantine-color-text)',
    };
  if (input.variant === 'outline')
    return {
      ...colors,
      hover: 'var(--ecsp-bg-panel)',
      color: 'var(--mantine-color-text)',
      border: '1px solid var(--ecsp-ink)',
    };
  return colors;
};

// A default button is the outline of a bar: same shape as the filled one, ink edge, no fill.
const outlinedBar: VariantColorsResolver = (input) =>
  input.variant === 'default'
    ? {
        background: 'transparent',
        hover: 'var(--ecsp-bg-panel)',
        color: 'var(--mantine-color-text)',
        border: '1px solid var(--ecsp-ink)',
      }
    : variantColorResolver(input);

const SANS = "'Instrument Sans Variable', 'Segoe UI', system-ui, sans-serif";
const MONO = "'JetBrains Mono Variable', ui-monospace, 'SFMono-Regular', Menlo, monospace";

// Component defaults that both looks share.
const components: MantineThemeOverride['components'] = {
  Table: {
    defaultProps: {
      verticalSpacing: 'md',
      horizontalSpacing: 'md',
      highlightOnHover: true,
      stickyHeaderOffset: 56,
    },
  },
  Button: { defaultProps: { size: 'sm' } },
  ActionIcon: { defaultProps: { size: 'md', variant: 'subtle' } },
  TextInput: { defaultProps: { size: 'sm' } },
  // the arrow keys step the value; the stepper buttons are left out
  NumberInput: { defaultProps: { size: 'sm', hideControls: true } },
  // an overlay opens below the band, never over it
  Modal: { defaultProps: { yOffset: '5.5rem' } },
  Badge: { defaultProps: { size: 'md', radius: 'xs', tt: 'none' } },
  Paper: { defaultProps: { withBorder: false, shadow: undefined, radius: 0 } },
  Notification: {
    defaultProps: { withBorder: true },
    // Mantine's grey description under a title misses 4.5:1 (tokens.css)
    classNames: { description: 'ecsp-notification-description' },
  },
  Skeleton: { defaultProps: { animate: false, className: 'ecsp-skeleton' } },
};

// ---- Ink (16.13): black bars on white paper, one yellow mark ---------------------------------------------------

const ink = createTheme({
  primaryColor: 'ink',
  primaryShade: 9,
  colors: { ink: inkShades },
  autoContrast: true,
  variantColorResolver: outlinedBar,
  respectReducedMotion: true,
  fontFamily: SANS,
  fontFamilyMonospace: MONO,
  fontSizes: {
    xs: '0.8125rem',
    sm: '0.9375rem',
    md: '1rem',
    lg: '1.25rem',
    xl: '1.625rem',
  },
  lineHeights: { xs: '1.4', sm: '1.45', md: '1.5', lg: '1.4', xl: '1.3' },
  headings: {
    fontFamily: SANS,
    fontWeight: '700',
    // Display steps of 16.13.4: each one clearly larger than the next; h1 to h3 are set condensed (global.css).
    sizes: {
      h1: { fontSize: 'clamp(2rem, 1.2rem + 3.2vw, 3.25rem)', lineHeight: '1.02' },
      h2: { fontSize: 'clamp(1.5rem, 1.2rem + 1.2vw, 1.875rem)', lineHeight: '1.1' },
      h3: { fontSize: '1.375rem', lineHeight: '1.2' },
      h4: { fontSize: '1rem', lineHeight: '1.4' },
    },
  },
  spacing: { xs: '0.25rem', sm: '0.5rem', md: '0.75rem', lg: '1rem', xl: '1.5rem' },
  // A bar and a mark have square ends: every radius token is 0 (16.13.5).
  radius: { xs: '0', sm: '0', md: '0', lg: '0', xl: '0' },
  defaultRadius: 'xs',
  // Overlays are cut out with an ink edge, not lifted with a soft shadow.
  shadows: {
    xs: '0 0 0 1px var(--ecsp-ink)',
    sm: '0 0 0 1px var(--ecsp-ink)',
    md: '0 0 0 1px var(--ecsp-ink)',
    lg: '0 0 0 1px var(--ecsp-ink)',
    xl: '0 0 0 1px var(--ecsp-ink)',
  },
  components,
});

// ---- Lumen (16.13): cool canvas, white sheets, iris for what acts ------------------------------------------------

// Iris: shade 6 (#5448E0) is the primary; white text on it 6.21:1.
const irisShades: MantineColorsTuple = [
  '#F5F5FF',
  '#ECEBFF',
  '#D9D6FE',
  '#BDB8FB',
  '#9D95F6',
  '#7B70EE',
  '#5448E0',
  '#473BCB',
  '#3B31A8',
  '#2F2885',
];

// The colour a component names selects one of the status families of 16.13.2, so an Alert or a Badge takes the
// same soft hues as the status badges and never Mantine's own palette.
const FAMILY: Record<string, string> = {
  orange: 'warning',
  yellow: 'warning',
  red: 'danger',
  blue: 'info',
  cyan: 'info',
  indigo: 'info',
  green: 'success',
  teal: 'success',
  gray: 'neutral',
};

const softHues: VariantColorsResolver = (input) => {
  const colors = defaultVariantColorsResolver(input);
  // A default control is a white sheet with a hairline.
  if (input.variant === 'default')
    return {
      background: 'var(--ecsp-bg-sheet)',
      hover: 'var(--ecsp-bg-panel)',
      color: 'var(--mantine-color-text)',
      border: '1px solid var(--ecsp-border-strong)',
    };
  const family = FAMILY[input.color ?? input.theme.primaryColor];
  if (family === undefined) {
    // the primary colour: text in iris uses the one iris text ink of 16.13.1
    if (
      input.variant === 'subtle' ||
      input.variant === 'transparent' ||
      input.variant === 'outline'
    )
      return {
        ...colors,
        color: 'var(--ecsp-iris-text)',
        hover: input.variant === 'transparent' ? 'transparent' : 'var(--ecsp-iris-wash)',
      };
    return colors;
  }
  // The one filled control in a named colour is the confirm of something that cannot be undone.
  if (input.variant === 'filled' && family === 'danger')
    return {
      ...colors,
      background: 'var(--ecsp-danger-fill)',
      hover: 'var(--ecsp-danger-fill-hover)',
      color: '#FFFFFF',
      border: '1px solid transparent',
    };
  if (input.variant === 'light' || input.variant === 'outline' || input.variant === 'filled')
    return {
      ...colors,
      background: `var(--ecsp-status-${family}-bg)`,
      hover: `var(--ecsp-status-${family}-bg)`,
      color: `var(--ecsp-status-${family}-fg)`,
      border: `1px solid var(--ecsp-status-${family}-border)`,
    };
  if (input.variant === 'white') return colors;
  // quiet at rest; a control that removes something turns red under the pointer
  return {
    ...colors,
    color: 'var(--ecsp-text-secondary)',
    hover: family === 'danger' ? 'var(--ecsp-status-danger-bg)' : 'var(--ecsp-bg-subtle)',
    hoverColor: family === 'danger' ? 'var(--ecsp-status-danger-fg)' : 'var(--ecsp-text-secondary)',
  };
};

const lumen = createTheme({
  primaryColor: 'iris',
  primaryShade: 6,
  colors: { iris: irisShades },
  autoContrast: true,
  variantColorResolver: softHues,
  respectReducedMotion: true,
  fontFamily: SANS,
  fontFamilyMonospace: MONO,
  fontSizes: {
    xs: '0.75rem',
    sm: '0.875rem',
    md: '0.9375rem',
    lg: '1.0625rem',
    xl: '1.25rem',
  },
  lineHeights: { xs: '1.45', sm: '1.5', md: '1.55', lg: '1.45', xl: '1.35' },
  headings: {
    fontFamily: SANS,
    fontWeight: '600',
    sizes: {
      h1: { fontSize: 'clamp(1.75rem, 1.35rem + 1.6vw, 2.375rem)', lineHeight: '1.1' },
      h2: { fontSize: '1.375rem', lineHeight: '1.2' },
      h3: { fontSize: '1.0625rem', lineHeight: '1.3' },
      h4: { fontSize: '0.9375rem', lineHeight: '1.4' },
    },
  },
  spacing: { xs: '0.25rem', sm: '0.5rem', md: '0.75rem', lg: '1rem', xl: '1.5rem' },
  radius: { xs: '0.375rem', sm: '0.5rem', md: '0.625rem', lg: '0.875rem', xl: '1.25rem' },
  defaultRadius: 'md',
  // Layers are told apart by a hairline and a very soft shadow; only overlays rise clearly.
  shadows: {
    xs: '0 1px 2px rgba(13, 18, 32, 0.06)',
    sm: '0 1px 2px rgba(13, 18, 32, 0.05), 0 2px 6px rgba(13, 18, 32, 0.05)',
    md: '0 2px 4px -2px rgba(13, 18, 32, 0.06), 0 8px 24px -8px rgba(13, 18, 32, 0.14)',
    lg: '0 4px 8px -4px rgba(13, 18, 32, 0.08), 0 20px 40px -16px rgba(13, 18, 32, 0.2)',
    xl: '0 8px 16px -8px rgba(13, 18, 32, 0.1), 0 32px 64px -24px rgba(13, 18, 32, 0.28)',
  },
  components,
});

/** One Mantine theme per look of 16.13, chosen by the viewer (ThemeChoice). */
export const themes: Record<ThemeName, MantineThemeOverride> = { lumen, ink };
