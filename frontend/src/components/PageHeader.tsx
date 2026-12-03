import { Group, Text, Title } from '@mantine/core';
import type { CSSProperties, ReactNode } from 'react';

export interface PageHeaderProps {
  title: string;
  level?: 1 | 2;
  actions?: ReactNode;
  description?: ReactNode;
}

/** Page heading; RouteFocus moves focus to the element marked data-route-heading (16.10.4). */
export function PageHeader({ title, level = 1, actions, description }: PageHeaderProps) {
  return (
    <div className="ecsp-page-head">
      <Group justify="space-between" align="flex-end" wrap="wrap" gap="md">
        <Title
          order={level}
          data-route-heading
          tabIndex={-1}
          className="ecsp-uncover"
          style={{ minWidth: 0, '--ecsp-order': level - 1 } as CSSProperties}
        >
          {title}
        </Title>
        {actions !== undefined && actions !== false && (
          <Group gap="sm" wrap="wrap">
            {actions}
          </Group>
        )}
      </Group>
      {description !== undefined && (
        <Text c="dimmed" size="sm" component="div" mt="md">
          {description}
        </Text>
      )}
    </div>
  );
}
