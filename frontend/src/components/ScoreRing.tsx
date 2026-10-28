import { Box, Text } from '@mantine/core';
import { useTranslation } from 'react-i18next';
import { formatScore } from '@/app/format';

export interface ScoreRingProps {
  /** Server score 0..100; the mark sits at the server value directly (R-FE-1). */
  value: number | null;
  size?: number;
}

/**
 * The score as a number with a 0-100 tick scale and one mark (16.11.3); the value comes from the server and is never
 * computed here.
 */
export function ScoreRing({ value, size = 112 }: ScoreRingProps) {
  const { t } = useTranslation();
  const label =
    value === null ? t('score.notScored') : t('score.ariaLabel', { score: formatScore(value) });
  return (
    <Box role="img" aria-label={label} w={size}>
      <Text
        component="span"
        fw={700}
        fz={size >= 96 ? '2.6rem' : '1.4rem'}
        lh={1}
        className="ecsp-tabular"
        aria-hidden="true"
        style={{ letterSpacing: '-0.02em' }}
      >
        {formatScore(value)}
      </Text>
      <Box
        aria-hidden="true"
        mt={8}
        h={12}
        pos="relative"
        style={{
          borderBottom: '1px solid var(--mantine-color-dimmed)',
          background:
            'repeating-linear-gradient(90deg, var(--mantine-color-dimmed) 0 1px, transparent 1px 10%) bottom / 100% 5px no-repeat',
        }}
      >
        {value !== null && (
          <Box
            pos="absolute"
            bottom={-1}
            h={12}
            w={2}
            bg="var(--mantine-color-text)"
            style={{ left: `${Math.min(100, Math.max(0, value))}%` }}
          />
        )}
      </Box>
    </Box>
  );
}
