import { Paper, Skeleton, Stack, VisuallyHidden } from '@mantine/core';
import { useTranslation } from 'react-i18next';

export interface LoadingStateProps {
  rows?: number;
  variant: 'table' | 'cards' | 'text';
}

/** Skeleton placeholders with a hidden "Loading..." text (16.11.3). */
export function LoadingState({ rows = 3, variant }: LoadingStateProps) {
  const { t } = useTranslation();
  const items = Array.from({ length: rows }, (_, i) => i);
  return (
    <Stack gap="sm" aria-busy="true">
      <VisuallyHidden>{t('app.loading')}</VisuallyHidden>
      {variant === 'table' && (
        <>
          <Skeleton height={32} />
          {items.map((i) => (
            <Skeleton key={i} height={28} />
          ))}
        </>
      )}
      {variant === 'cards' &&
        items.map((i) => (
          <Paper key={i} withBorder p="lg">
            <Skeleton height={18} width="40%" mb="sm" />
            <Skeleton height={14} mb="xs" />
            <Skeleton height={14} width="70%" />
          </Paper>
        ))}
      {variant === 'text' &&
        items.map((i) => <Skeleton key={i} height={14} width={i === rows - 1 ? '60%' : '100%'} />)}
    </Stack>
  );
}
