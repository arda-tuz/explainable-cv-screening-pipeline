import { Box, Button, Stack, Text, Title } from '@mantine/core';
import { Link } from 'react-router';

export interface EmptyStateProps {
  title: string;
  text: string;
  action?: { label: string; onClick?: () => void; to?: string };
}

/** Text-only empty state with at most one primary action (16.11.3, 16.13.5); a rule above, no card. */
export function EmptyState({ title, text, action }: EmptyStateProps) {
  return (
    <Box py="xl" style={{ borderTop: '1px solid var(--ecsp-border-subtle)' }}>
      <Stack gap="sm" align="flex-start" maw="60ch">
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
    </Box>
  );
}
