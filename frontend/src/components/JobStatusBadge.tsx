import { useTranslation } from 'react-i18next';
import type { JobStatus } from '@/api/generated/client/model';
import { EnumBadge } from './EnumBadge';
import { JOB_STATUS_META } from './enumMeta';

export interface JobStatusBadgeProps {
  status: JobStatus;
  size?: 'sm' | 'md';
}

export function JobStatusBadge({ status, size = 'md' }: JobStatusBadgeProps) {
  const { t } = useTranslation();
  const meta = JOB_STATUS_META[status];
  return (
    <EnumBadge
      family={meta.family}
      icon={meta.icon}
      label={t(meta.labelKey)}
      animated={status === 'RUNNING'}
      size={size}
      dataAttributes={{ 'data-job-status': status }}
    />
  );
}
