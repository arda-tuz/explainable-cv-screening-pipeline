import { Box, Text } from '@mantine/core';
import type { CSSProperties } from 'react';
import { useTranslation } from 'react-i18next';
import { formatScore } from '@/app/format';

export interface ScoreRingProps {
  /** Server score 0..100; the mark sits at the server value directly (R-FE-1). */
  value: number | null;
  size?: number;
}

/**
 * The score as a number: in a ring where it is the head of a page, over a meter in a list (16.11.3); the value comes
 * from the server and is never computed here.
 */
export function ScoreRing({ value, size = 112 }: ScoreRingProps) {
  const { t } = useTranslation();
  const label =
    value === null ? t('score.notScored') : t('score.ariaLabel', { score: formatScore(value) });
  const large = size >= 96;
  return (
    <Box
      role="img"
      aria-label={label}
      className="ecsp-score-block"
      data-large={large}
      // the server's value for the style sheet (the ring); nothing is computed from it
      style={{ '--ecsp-score': value ?? 0 } as CSSProperties}
    >
      <Text
        component="span"
        className="ecsp-score-display ecsp-tabular ecsp-uncover"
        aria-hidden="true"
        data-scored={value !== null}
      >
        {formatScore(value)}
      </Text>
      <div className="ecsp-meter ecsp-meter-scale" aria-hidden="true">
        {value !== null && <span style={{ width: `${Math.min(100, Math.max(0, value))}%` }} />}
      </div>
    </Box>
  );
}
