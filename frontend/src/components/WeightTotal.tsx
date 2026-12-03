import { Group, Text } from '@mantine/core';
import { IconAlertTriangle, IconCircleCheck } from '@tabler/icons-react';
import { useTranslation } from 'react-i18next';

export interface WeightTotalProps {
  /** The weights the user is typing; empty inputs count as 0. */
  values: unknown[];
}

/**
 * Live sum of the weight inputs (16.0 P1): an informational hint only. Save is never blocked by it; the sum rule is
 * Java's (ERR-WEIGHT-SUM, ERR-RUBRIC-WEIGHT-SUM).
 */
export function WeightTotal({ values }: WeightTotalProps) {
  const { t } = useTranslation();
  const total = values.reduce<number>((sum, value) => {
    const n = typeof value === 'number' ? value : Number(value);
    return Number.isFinite(n) ? sum + n : sum;
  }, 0);
  const ok = total === 100;
  return (
    <div role="status" aria-live="polite" className="ecsp-weight-total" data-ok={ok}>
      {/* the bar fills with the total; the width is the number the text names */}
      <div className="ecsp-meter" aria-hidden="true">
        <span style={{ width: `${Math.min(100, Math.max(0, total))}%` }} />
      </div>
      <Group gap="xs" wrap="nowrap" align="flex-start">
        {ok ? (
          <IconCircleCheck size={18} aria-hidden="true" style={{ flexShrink: 0 }} />
        ) : (
          <IconAlertTriangle size={18} aria-hidden="true" style={{ flexShrink: 0 }} />
        )}
        <Text size="sm" className="ecsp-tabular">
          {ok ? t('weights.total', { total }) : t('weights.totalWrong', { total })}
        </Text>
      </Group>
    </div>
  );
}
