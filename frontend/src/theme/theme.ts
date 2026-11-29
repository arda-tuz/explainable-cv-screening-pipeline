import {
  createTheme,
  defaultVariantColorsResolver,
  type MantineColorsTuple,
  parseThemeColor,
  type VariantColorsResolver,
} from '@mantine/core';

// Pine: shade 7 (#1E5C55) is the light-scheme primary, shade 3 (#7CCFC2) the dark-scheme primary (16.13.1).
const pine: MantineColorsTuple = [
  '#EAF4F2',
  '#D2E9E5',
  '#A8D6CE',
  '#7CCFC2',
  '#4FAE9F',
  '#358F81',
  '#26756A',
  '#1E5C55',
  '#174A44',
  '#103733',
];

// Mantine picks the label colour of a filled control once, from the light-scheme shade (white on pine 7). On the
// dark-scheme fill (pine 3) white text falls far below 4.5:1, so filled pine controls take --ecsp-on-primary, a
// token that follows the colour scheme (cssVariables.ts).
const variantColorResolver: VariantColorsResolver = (input) => {
  const colors = defaultVariantColorsResolver(input);
  // Light orange (the warning alerts of 16.10 and 16.12) draws Mantine's orange 6 on its own tint: 2.3:1 in the light
  // scheme. --ecsp-orange-light-fg follows the colour scheme (cssVariables.ts) and keeps the text above 4.5:1.
  if (input.variant === 'light' && input.color === 'orange')
    return { ...colors, color: 'var(--ecsp-orange-light-fg)' };
  if (input.variant !== 'filled') return colors;
  const parsed = parseThemeColor({
    color: input.color || input.theme.primaryColor,
    theme: input.theme,
  });
  return parsed.isThemeColor && parsed.color === 'pine' && parsed.shade === undefined
    ? { ...colors, color: 'var(--ecsp-on-primary)' }
    : colors;
};

export const theme = createTheme({
  primaryColor: 'pine',
  primaryShade: { light: 7, dark: 3 },
  colors: { pine },
  autoContrast: true,
  variantColorResolver,
  respectReducedMotion: true,
  fontFamily: "'Instrument Sans Variable', 'Segoe UI', system-ui, sans-serif",
  fontFamilyMonospace:
    "'JetBrains Mono Variable', ui-monospace, 'SFMono-Regular', Menlo, monospace",
  headings: {
    fontFamily: "'Instrument Sans Variable', 'Segoe UI', system-ui, sans-serif",
    fontWeight: '700',
    sizes: {
      h1: { fontSize: '1.75rem', lineHeight: '2.2rem' },
      h2: { fontSize: '1.3rem', lineHeight: '1.8rem' },
      h3: { fontSize: '1.1rem', lineHeight: '1.6rem' },
      h4: { fontSize: '1rem', lineHeight: '1.5rem' },
    },
  },
  spacing: { xs: '0.25rem', sm: '0.5rem', md: '0.75rem', lg: '1rem', xl: '1.5rem' },
  // Regions are separated by tone and rules, not by rounded cards (16.13.5).
  radius: { xs: '0', sm: '0.125rem', md: '0.25rem', lg: '0.25rem', xl: '0.25rem' },
  defaultRadius: 'xs',
  shadows: { md: '0 6px 18px rgba(20, 30, 28, 0.10)' },
  components: {
    Table: {
      defaultProps: {
        verticalSpacing: 'sm',
        horizontalSpacing: 'sm',
        highlightOnHover: true,
        stickyHeaderOffset: 56,
      },
    },
    Button: { defaultProps: { size: 'sm' } },
    ActionIcon: { defaultProps: { size: 'md', variant: 'subtle' } },
    TextInput: { defaultProps: { size: 'sm' } },
    NumberInput: { defaultProps: { size: 'sm' } },
    Badge: { defaultProps: { size: 'md', radius: 'xs', tt: 'none' } },
    Paper: { defaultProps: { withBorder: false, shadow: undefined, radius: 0 } },
    Notification: {
      defaultProps: { withBorder: true },
      // Mantine's grey description under a title misses 4.5:1 (tokens.css)
      classNames: { description: 'ecsp-notification-description' },
    },
    Skeleton: { defaultProps: { animate: false, className: 'ecsp-skeleton' } },
  },
});
