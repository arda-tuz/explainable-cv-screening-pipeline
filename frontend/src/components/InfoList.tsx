import { Box, Text } from '@mantine/core';
import { Fragment, type ReactNode } from 'react';

export interface InfoListProps {
  items: { label: string; value: ReactNode }[];
  /** Many short facts (a stage's counters): label and value pairs flow into as many columns as fit. */
  dense?: boolean;
}

/** Lets a comma list break after a comma; the text itself is not changed. */
function breakable(text: string, where: RegExp): ReactNode {
  let offset = 0;
  return text.split(where).map((part) => {
    const start = offset;
    offset += part.length;
    return (
      <Fragment key={start}>
        {start > 0 && <wbr />}
        {part}
      </Fragment>
    );
  });
}

/** Metadata block as a `<dl>` grid (WCAG 1.3.1): label muted, value text. */
export function InfoList({ items, dense = false }: InfoListProps) {
  if (dense) {
    return (
      <Box component="dl" m={0} className="ecsp-facts-dense">
        {items.map((item) => (
          // a long value (a list of counts) takes a line of its own
          <div key={item.label} data-wide={String(item.value).length > 14}>
            <Text component="dt" c="dimmed" size="xs">
              {item.label}
            </Text>
            <Text component="dd" size="sm" m={0} style={{ overflowWrap: 'anywhere' }}>
              {typeof item.value === 'string' ? breakable(item.value, /(?<=,)/) : item.value}
            </Text>
          </div>
        ))}
      </Box>
    );
  }
  return (
    <Box component="dl" m={0} className="ecsp-facts">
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
