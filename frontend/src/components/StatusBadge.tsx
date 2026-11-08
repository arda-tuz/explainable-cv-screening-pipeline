import { Stack, Text } from '@mantine/core';
import { useTranslation } from 'react-i18next';
import type { ApplicationStatus } from '@/api/generated/client/model';
import { EnumBadge } from './EnumBadge';
import { STATUS_META } from './statusMeta';

export interface StatusBadgeProps {
  status: ApplicationStatus;
  size?: 'sm' | 'md';
  withHint?: boolean;
}

/** Application status from the server (16.11.1); never derived in the client (R-FE-1). */
export function StatusBadge({ status, size = 'md', withHint = false }: StatusBadgeProps) {
  const { t } = useTranslation();
  const meta = STATUS_META[status];
  const badge = (
    <EnumBadge
      family={meta.family}
      icon={meta.icon}
      label={t(meta.labelKey)}
      animated={meta.animated}
      size={size}
      dataAttributes={{ 'data-status': status, 'data-testid': 'status-badge' }}
    />
  );
  if (!withHint) return badge;
  return (
    <Stack gap={4} align="flex-start">
      {badge}
      <Text size="sm" c="dimmed">
        {t(meta.hintKey)}
      </Text>
    </Stack>
  );
}
