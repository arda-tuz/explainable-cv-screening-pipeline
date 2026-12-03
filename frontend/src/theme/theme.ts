import {
  createTheme,
  defaultVariantColorsResolver,
  type MantineColorsTuple,
  type MantineThemeOverride,
  type VariantColorsResolver,
} from '@mantine/core';

const SANS = "'Instrument Sans Variable', 'Segoe UI', system-ui, sans-serif";
const MONO = "'JetBrains Mono Variable', ui-monospace, 'SFMono-Regular', Menlo, monospace";

// Component defaults.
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
    // the primary colour: text in iris uses the one iris text colour of 16.13.1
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

/** The Mantine theme of the one look of 16.13, Lumen. */
export const theme: MantineThemeOverride = createTheme({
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
