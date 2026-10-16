import { useTranslation } from 'react-i18next';
import type { RequirementKind } from '@/api/generated/client/model';
import { EnumBadge } from './EnumBadge';
import { REQUIREMENT_KIND_META } from './enumMeta';

export interface RequirementKindBadgeProps {
  kind: RequirementKind;
  size?: 'sm' | 'md';
}

export function RequirementKindBadge({ kind, size = 'md' }: RequirementKindBadgeProps) {
  const { t } = useTranslation();
  const meta = REQUIREMENT_KIND_META[kind];
  return (
    <EnumBadge
      family={meta.family}
      icon={meta.icon}
      label={t(meta.labelKey)}
      size={size}
      dataAttributes={{ 'data-requirement-kind': kind }}
    />
  );
}
