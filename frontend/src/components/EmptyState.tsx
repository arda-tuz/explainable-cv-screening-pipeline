import { Button, Paper, Stack, Text, Title } from '@mantine/core';
import { Link } from 'react-router';

export interface EmptyStateProps {
  title: string;
  text: string;
  action?: { label: string; onClick?: () => void; to?: string };
}

/** Text-only empty state with at most one primary action (16.11.3, 16.13.5). */
export function EmptyState({ title, text, action }: EmptyStateProps) {
  return (
    <Paper withBorder p="xl">
      <Stack gap="sm" align="flex-start">
        <Title order={3}>{title}</Title>
        <Text>{text}</Text>
        {action !== undefined &&
          (action.to !== undefined ? (
            <Button component={Link} to={action.to}>
              {action.label}
            </Button>
          ) : (
            <Button onClick={action.onClick}>{action.label}</Button>
          ))}
      </Stack>
    </Paper>
  );
}
