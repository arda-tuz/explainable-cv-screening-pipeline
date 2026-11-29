import type { CSSVariablesResolver } from '@mantine/core';

// 16.13.1: the reading area is the plain surface; side regions and table heads use the panel tone. Status
// families (16.13.2) keep a quiet tint: meaning is carried by icon and label, never by hue alone.
const status = (fg: string, bg: string, family: string) => ({
  [`--ecsp-status-${family}-fg`]: fg,
  [`--ecsp-status-${family}-bg`]: bg,
});

export const cssVariablesResolver: CSSVariablesResolver = () => ({
  variables: {
    '--ecsp-font-reading': "'Source Serif 4 Variable', Georgia, 'Times New Roman', serif",
  },
  light: {
    '--mantine-color-body': '#FFFFFF',
    '--mantine-color-text': '#22302D',
    '--mantine-color-dimmed': '#58655F',
    '--mantine-color-placeholder': '#58655F',
    '--mantine-color-default-border': '#7A8A84',
    '--mantine-color-anchor': '#1E5C55',
    '--ecsp-bg-page': '#FFFFFF',
    '--ecsp-bg-panel': '#F1F3EF',
    '--ecsp-bg-subtle': '#E4E9E4',
    '--ecsp-border-subtle': '#D9DFDA',
    '--ecsp-text-secondary': '#3F4B47',
    '--ecsp-danger-text': '#A12A2A',
    '--ecsp-focus-ring': '#1E5C55',
    '--ecsp-on-primary': '#FFFFFF', // 7.73 on pine 7
    '--ecsp-shine': 'rgba(255, 255, 255, 0.65)',
    '--ecsp-chart-1': '#1E5C55',
    '--ecsp-chart-2': '#B0632B',
    '--ecsp-orange-light-fg': '#9A3D00', // 6.3 on the light-orange tint (Alert color="orange" variant="light")
    // One ink for every family; only "needs your action" (warning) carries the brand tint.
    ...status('#3F4B47', '#F1F3EF', 'neutral'),
    ...status('#3F4B47', '#F1F3EF', 'info'),
    ...status('#1E5C55', '#EAF4F2', 'warning'),
    ...status('#3F4B47', '#F1F3EF', 'progress'),
    ...status('#3F4B47', '#F1F3EF', 'success'),
    ...status('#3F4B47', '#F1F3EF', 'danger'),
    ...status('#3F4B47', '#F1F3EF', 'alert'),
  },
  dark: {
    '--mantine-color-body': '#161D1B',
    '--mantine-color-text': '#E3EAE7',
    '--mantine-color-dimmed': '#9DAAA5',
    '--mantine-color-placeholder': '#9DAAA5',
    '--mantine-color-default-border': '#6F7E78',
    '--mantine-color-anchor': '#7CCFC2',
    '--ecsp-bg-page': '#161D1B',
    '--ecsp-bg-panel': '#1C2522',
    '--ecsp-bg-subtle': '#263230',
    '--ecsp-border-subtle': '#2E3A36',
    '--ecsp-text-secondary': '#C2CCC8',
    '--ecsp-danger-text': '#F2A3A0',
    '--ecsp-focus-ring': '#7CCFC2',
    '--ecsp-on-primary': '#161D1B', // 9.43 on pine 3 (16.13.1)
    '--ecsp-shine': 'rgba(255, 255, 255, 0.07)',
    '--ecsp-chart-1': '#7CCFC2',
    '--ecsp-chart-2': '#E0A06E',
    '--ecsp-orange-light-fg': 'var(--mantine-color-orange-4)', // Mantine's dark default, 7.1 on its tint
    ...status('#C2CCC8', '#1C2522', 'neutral'),
    ...status('#C2CCC8', '#1C2522', 'info'),
    ...status('#7CCFC2', '#1D3632', 'warning'),
    ...status('#C2CCC8', '#1C2522', 'progress'),
    ...status('#C2CCC8', '#1C2522', 'success'),
    ...status('#C2CCC8', '#1C2522', 'danger'),
    ...status('#C2CCC8', '#1C2522', 'alert'),
  },
});
