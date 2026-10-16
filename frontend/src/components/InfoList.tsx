import { Box, Text } from '@mantine/core';
import { Fragment, type ReactNode } from 'react';

export interface InfoListProps {
  items: { label: string; value: ReactNode }[];
}

/** Metadata block as a `<dl>` grid (WCAG 1.3.1): label muted, value text. */
export function InfoList({ items }: InfoListProps) {
  return (
    <Box
      component="dl"
      m={0}
      style={{
        display: 'grid',
        gridTemplateColumns: 'minmax(6rem, max-content) minmax(0, 1fr)',
        columnGap: 'var(--mantine-spacing-lg)',
        rowGap: 'var(--mantine-spacing-xs)',
      }}
    >
      {items.map((item) => (
        <Fragment key={item.label}>
          <Text component="dt" c="dimmed" size="sm">
            {item.label}
          </Text>
          <Text component="dd" size="sm" m={0} style={{ overflowWrap: 'anywhere' }}>
            {item.value}
          </Text>
        </Fragment>
      ))}
    </Box>
  );
}
