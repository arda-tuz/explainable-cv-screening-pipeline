import { Alert, Button, Stack } from '@mantine/core';
import { IconAlertCircle } from '@tabler/icons-react';
import { useTranslation } from 'react-i18next';
import { problemMessage, problemTitle } from '@/app/problem';

export interface ErrorStateProps {
  error: unknown;
  onRetry?: () => void;
}

/** Inline query error (16.9): server `detail` (or the transport text) plus code and request id for a 5xx. */
export function ErrorState({ error, onRetry }: ErrorStateProps) {
  const { t } = useTranslation();
  return (
    <Alert
      color="red"
      icon={<IconAlertCircle aria-hidden="true" />}
      title={problemTitle(error)}
      role="alert"
    >
      <Stack gap="sm" align="flex-start">
        <div>{problemMessage(error)}</div>
        {onRetry !== undefined && (
          <Button variant="default" onClick={onRetry}>
            {t('app.retry')}
          </Button>
        )}
      </Stack>
    </Alert>
  );
}
