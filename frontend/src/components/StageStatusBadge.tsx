import { useTranslation } from 'react-i18next';
import type { StageStatus } from '@/api/generated/client/model';
import { EnumBadge } from './EnumBadge';
import { STAGE_STATUS_META } from './enumMeta';

export interface StageStatusBadgeProps {
  /** `null` = the stage has no record (not run, 16.11.2). */
  status: StageStatus | null;
  size?: 'sm' | 'md';
}

export function StageStatusBadge({ status, size = 'md' }: StageStatusBadgeProps) {
  const { t } = useTranslation();
  const value = status ?? 'NOT_RUN';
  const meta = STAGE_STATUS_META[value];
  return (
    <EnumBadge
      family={meta.family}
      icon={meta.icon}
      label={t(meta.labelKey)}
      size={size}
      dataAttributes={{ 'data-stage-status': value }}
    />
  );
}
