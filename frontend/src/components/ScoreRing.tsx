import { RingProgress, Text } from '@mantine/core';
import { useTranslation } from 'react-i18next';
import { formatScore } from '@/app/format';

export interface ScoreRingProps {
  /** Server score 0..100; the ring fill uses it directly (R-FE-1). */
  value: number | null;
  size?: number;
}

export function ScoreRing({ value, size = 72 }: ScoreRingProps) {
  const { t } = useTranslation();
  const label =
    value === null ? t('score.notScored') : t('score.ariaLabel', { score: formatScore(value) });
  return (
    <RingProgress
      size={size}
      thickness={Math.max(4, Math.round(size / 12))}
      roundCaps
      role="img"
      aria-label={label}
      sections={value === null ? [] : [{ value, color: 'brand' }]}
      label={
        <Text ta="center" fw={600} className="ecsp-tabular" aria-hidden="true">
          {formatScore(value)}
        </Text>
      }
    />
  );
}
