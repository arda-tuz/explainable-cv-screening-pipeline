import type { ScrollAreaProps } from '@mantine/core';

/**
 * Props for a Table.ScrollContainer whose cells hold no focusable element (WCAG 2.1.1, axe
 * scrollable-region-focusable): at 390 px the table scrolls sideways, so the scroll viewport takes a tab stop and is
 * named as a region; the arrow keys then scroll it. The label is the table's caption.
 */
export function scrollRegionProps(label: string): { scrollAreaProps: ScrollAreaProps } {
  return {
    scrollAreaProps: {
      classNames: { viewport: 'ecsp-scroll-region' },
      viewportProps: { tabIndex: 0, role: 'region', 'aria-label': label },
    },
  };
}
