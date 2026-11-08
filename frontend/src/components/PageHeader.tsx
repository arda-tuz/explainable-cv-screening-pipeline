import { Group, Stack, Text, Title } from '@mantine/core';
import type { ReactNode } from 'react';

export interface PageHeaderProps {
  title: string;
  level?: 1 | 2;
  actions?: ReactNode;
  description?: ReactNode;
}

/** Page heading; RouteFocus moves focus to the element marked data-route-heading (16.10.4). */
export function PageHeader({ title, level = 1, actions, description }: PageHeaderProps) {
  return (
    <Group justify="space-between" align="flex-start" wrap="wrap" gap="md" mb="xl">
      <Stack gap="xs" style={{ minWidth: 0 }}>
        <Title order={level} data-route-heading tabIndex={-1}>
          {title}
        </Title>
        {description !== undefined && (
          <Text c="dimmed" size="sm" component="div">
            {description}
          </Text>
        )}
      </Stack>
      {actions !== undefined && (
        <Group gap="sm" wrap="wrap">
          {actions}
        </Group>
      )}
    </Group>
  );
}
