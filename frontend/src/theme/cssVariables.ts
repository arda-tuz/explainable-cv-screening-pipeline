import type { CSSVariablesResolver } from '@mantine/core';
import type { ThemeName } from './themes';

// Ink (16.13.1): paper, ink and one mark. What is hidden is a solid ink bar, what waits for the reviewer or was
// quoted from the CV carries the mark, everything else is quiet. Status families (16.13.2): meaning is carried by
// icon and label, never by hue.
const status = (fg: string, bg: string, family: string) => ({
  [`--ecsp-status-${family}-fg`]: fg,
  [`--ecsp-status-${family}-bg`]: bg,
});

const QUIET = ['neutral', 'info', 'progress', 'success'] as const;
const CLOSED = ['danger', 'alert'] as const;

// quiet and closed statuses are ink on the page (a closed one adds a hatched edge, tokens.css); "needs you" is the mark
const families = (text: string, mark: string, onMark: string) => ({
  ...Object.assign(
    {},
    ...[...QUIET, ...CLOSED].map((family) => status(text, 'transparent', family)),
  ),
  ...status(onMark, mark, 'warning'),
});

const inkVariables: CSSVariablesResolver = () => ({
  variables: {
    '--ecsp-font-reading': "'Source Serif 4 Variable', Georgia, 'Times New Roman', serif",
    '--ecsp-mark': '#FFE14D',
    '--ecsp-on-mark': '#0A0A0A', // 15.21 on the mark
    // The band at the top: black with white type.
    '--ecsp-band': '#000000',
    '--ecsp-on-band': '#FFFFFF',
    '--ecsp-on-band-dim': '#BDBDBD', // 11.18 on the band
  },
  light: {
    '--mantine-color-body': '#FFFFFF',
    '--mantine-color-text': '#0A0A0A',
    '--mantine-color-dimmed': '#5F5F5F',
    '--mantine-color-placeholder': '#5F5F5F',
    '--mantine-color-default-border': '#737373',
    '--mantine-color-anchor': '#0A0A0A',
    '--mantine-color-error': '#0A0A0A',
    '--ecsp-bg-page': '#FFFFFF',
    '--ecsp-bg-sheet': '#FFFFFF',
    '--ecsp-bg-panel': '#F3F3F1',
    '--ecsp-bg-subtle': '#E7E7E4',
    '--ecsp-border-subtle': '#D6D6D2',
    '--ecsp-text-secondary': '#3D3D3D',
    '--ecsp-danger-text': '#0A0A0A',
    '--ecsp-focus-ring': '#000000',
    '--ecsp-ink': '#000000',
    '--ecsp-ink-hover': '#2B2B2B',
    '--ecsp-on-ink': '#FFFFFF',
    '--ecsp-mark-wash': '#FFEE9D', // text 16.94, secondary 9.29, dimmed 5.46 on it
    '--ecsp-shine': 'rgba(255, 255, 255, 0.18)',
    '--ecsp-chart-1': '#000000',
    '--ecsp-chart-2': '#8C8C8C', // 3.36 on the page
    ...families('#0A0A0A', '#FFE14D', '#0A0A0A'),
  },
  dark: {}, // never applied: the colour scheme is forced to light (ThemeChoice)
});

// Lumen (16.13.1): a cool canvas, white sheets, iris for what acts, a soft hue per status family.
const HUES = {
  neutral: ['#3C445A', '#EEF0F6'], // 8.51
  info: ['#1257B5', '#E6F0FE'], // 5.97
  warning: ['#8A4B00', '#FFF2CC'], // 6.10
  progress: ['#4337C9', '#ECEBFF'], // 6.81
  success: ['#0E6B45', '#E4F6EC'], // 5.83
  danger: ['#B42318', '#FDECEA'], // 5.75
  alert: ['#B42318', '#FDECEA'],
} as const;

const lumenVariables: CSSVariablesResolver = () => ({
  variables: {
    '--ecsp-font-reading': "'Source Serif 4 Variable', Georgia, 'Times New Roman', serif",
    '--ecsp-mark': '#FFC53D',
    '--ecsp-on-mark': '#2B1B00', // 10.56 on the mark
    // The band at the top is frosted glass over the canvas (lumen.css).
    '--ecsp-band': 'rgba(255, 255, 255, 0.78)',
    '--ecsp-on-band': '#0D1220',
    '--ecsp-on-band-dim': '#5B647C',
    // The spectrum of a score ring; every stop keeps 3:1 on a white sheet.
    '--ecsp-spectrum': '#5448E0, #7C3AED 34%, #C026D3 67%, #EA580C',
  },
  light: {
    '--mantine-color-body': '#F6F7FB',
    '--mantine-color-text': '#0D1220', // 17.44 on the canvas, 18.68 on a sheet
    '--mantine-color-dimmed': '#5B647C', // 5.51 / 5.90
    '--mantine-color-placeholder': '#5B647C',
    '--mantine-color-default-border': '#8389A0', // 3.47 on a sheet (WCAG 1.4.11)
    '--mantine-color-anchor': '#4337C9', // 7.99 on a sheet
    '--mantine-color-error': '#B42318',
    '--ecsp-bg-page': '#F6F7FB',
    '--ecsp-bg-sheet': '#FFFFFF',
    '--ecsp-bg-panel': '#F3F4F9',
    '--ecsp-bg-subtle': '#E9EBF3',
    '--ecsp-border-subtle': '#E3E6EE',
    '--ecsp-border-strong': '#CDD2DE',
    '--ecsp-text-secondary': '#3C445A', // 9.05 / 9.69
    '--ecsp-danger-text': '#B42318',
    '--ecsp-danger-fill': '#D92D20', // white text 4.83
    '--ecsp-danger-fill-hover': '#B42318',
    '--ecsp-focus-ring': '#5448E0',
    '--ecsp-ink': '#5448E0', // what fills: primary buttons, meters, the chosen tab
    '--ecsp-ink-hover': '#473BCB',
    '--ecsp-on-ink': '#FFFFFF',
    '--ecsp-iris-text': '#4337C9',
    '--ecsp-iris-wash': '#ECEBFF',
    '--ecsp-iris-tint': '#F5F5FF',
    '--ecsp-chip': '#1B2133', // a redaction in the CV text; white on it 16.01
    '--ecsp-mark-wash': '#FFF4D1',
    '--ecsp-shine': 'rgba(255, 255, 255, 0.7)',
    '--ecsp-chart-1': '#5448E0',
    '--ecsp-chart-2': '#E8590C', // 3.58 on a sheet
    ...Object.assign(
      {},
      ...Object.entries(HUES).map(([family, [fg, bg]]) => status(fg, bg, family)),
    ),
  },
  dark: {}, // never applied: the colour scheme is forced to light (ThemeChoice)
});

/** One resolver per look of 16.13. */
export const cssVariablesResolvers: Record<ThemeName, CSSVariablesResolver> = {
  lumen: lumenVariables,
  ink: inkVariables,
};
