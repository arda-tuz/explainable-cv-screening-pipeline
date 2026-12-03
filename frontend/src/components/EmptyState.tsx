import { Box, Button, Stack, Text, Title } from '@mantine/core';
import { Link } from 'react-router';

export interface EmptyStateProps {
  title: string;
  text: string;
  action?: { label: string; onClick?: () => void; to?: string };
}

/** Text-only empty state with at most one primary action (16.11.3, 16.13.5); an ink rule above, no card. */
export function EmptyState({ title, text, action }: EmptyStateProps) {
  return (
    <Box className="ecsp-empty">
      <Stack gap="lg" align="flex-start" maw="60ch">
        <Stack gap="xs">
          <Title order={3}>{title}</Title>
          <Text>{text}</Text>
        </Stack>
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
