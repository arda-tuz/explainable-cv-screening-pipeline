import { Group, Text } from '@mantine/core';
import { useTranslation } from 'react-i18next';
import type { Verdict } from '@/api/generated/client/model';
import { VERDICT_META } from './enumMeta';

export interface VerdictBadgeProps {
  verdict: Verdict;
  size?: 'sm' | 'md';
}

/** Harvey ball fill per verdict: full = met, half = partly met, empty = not met (16.13.2: shape, not hue). */
function HarveyBall({ verdict }: { verdict: Verdict }) {
  return (
    <svg className="ecsp-harvey" viewBox="0 0 16 16" aria-hidden="true">
      {verdict === 'MET' ? (
        <circle cx="8" cy="8" r="7" fill="currentColor" />
      ) : (
        <circle cx="8" cy="8" r="6.25" fill="none" stroke="currentColor" strokeWidth="1.5" />
      )}
      {verdict === 'PARTIAL' && <path d="M8 1.75a6.25 6.25 0 0 1 0 12.5z" fill="currentColor" />}
    </svg>
  );
}

export function VerdictBadge({ verdict, size = 'md' }: VerdictBadgeProps) {
  const { t } = useTranslation();
  const meta = VERDICT_META[verdict];
  return (
    <Group gap={6} wrap="nowrap" component="span" data-verdict={verdict}>
      <HarveyBall verdict={verdict} />
      <Text
        component="span"
        size={size === 'sm' ? 'xs' : 'sm'}
        fw={600}
        style={{ whiteSpace: 'nowrap' }}
      >
        {t(meta.labelKey)}
      </Text>
    </Group>
  );
}
