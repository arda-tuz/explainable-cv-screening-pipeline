import { useTranslation } from 'react-i18next';
import type { Verdict } from '@/api/generated/client/model';
import { EnumBadge } from './EnumBadge';
import { VERDICT_META } from './enumMeta';

export interface VerdictBadgeProps {
  verdict: Verdict;
  size?: 'sm' | 'md';
}

export function VerdictBadge({ verdict, size = 'md' }: VerdictBadgeProps) {
  const { t } = useTranslation();
  const meta = VERDICT_META[verdict];
  return (
    <EnumBadge
      family={meta.family}
      icon={meta.icon}
      label={t(meta.labelKey)}
      size={size}
      dataAttributes={{ 'data-verdict': verdict }}
    />
  );
}
