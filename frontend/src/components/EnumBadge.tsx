import { Badge } from '@mantine/core';
import type { Icon } from '@tabler/icons-react';
import type { StatusFamily } from './statusMeta';

export interface EnumBadgeProps {
  family: StatusFamily;
  icon: Icon;
  label: string;
  animated?: boolean;
  size?: 'sm' | 'md';
  /** data-* attributes of the locator contract (16.17.2), e.g. `{ 'data-status': 'SCORED' }`. */
  dataAttributes?: Record<`data-${string}`, string>;
}

/** Shared rendering of every enum badge (16.11.1 rendering contract): icon + text label + family colour, never hue alone. */
export function EnumBadge({
  family,
  icon: IconComponent,
  label,
  animated = false,
  size = 'md',
  dataAttributes,
}: EnumBadgeProps) {
  return (
    <Badge
      className="ecsp-status-badge"
      data-family={family}
      radius="sm"
      tt="none"
      size={size === 'sm' ? 'md' : 'lg'}
      h={size === 'sm' ? 22 : 26}
      leftSection={
        <IconComponent
          size={14}
          aria-hidden="true"
          className={animated ? 'ecsp-spin' : undefined}
        />
      }
      {...dataAttributes}
    >
      {label}
    </Badge>
  );
}
