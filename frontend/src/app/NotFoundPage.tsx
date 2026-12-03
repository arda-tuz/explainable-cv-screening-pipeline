import { Anchor, Stack, Text } from '@mantine/core';
import { useTranslation } from 'react-i18next';
import { Link } from 'react-router';
import { PageHeader } from '@/components/PageHeader';
import { useDocumentTitle } from '@/components/RouteFocus';

export interface NotFoundViewProps {
  /** e.g. "Posting 7 does not exist." for a 404 problem of a page query (16.7). */
  text?: string;
}

/** "Page not found" view: unknown routes, malformed route ids and 404 problems of page queries (16.7, 16.9). */
export function NotFoundView({ text }: NotFoundViewProps) {
  const { t } = useTranslation();
  useDocumentTitle(t('app.title.notFound'));
  return (
    <Stack gap="xl">
      <PageHeader title={t('app.notFound.title')} />
      <Stack gap="lg" align="flex-start" className="ecsp-empty">
        <Text>{text ?? t('app.notFound.text')}</Text>
        <Anchor component={Link} to="/postings" viewTransition>
          {t('app.notFound.back')}
        </Anchor>
      </Stack>
    </Stack>
  );
}

export function Component() {
  return <NotFoundView />;
}
