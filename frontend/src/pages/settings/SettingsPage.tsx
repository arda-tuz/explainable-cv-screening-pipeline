import { Text } from '@mantine/core';
import { useTranslation } from 'react-i18next';
import { PageHeader } from '@/components/PageHeader';

/** Placeholder until MU1-FEPAGES delivers this page (16.12); keeps the routes of 16.7 resolvable. */
export function Component() {
  const { t } = useTranslation();
  return (
    <>
      <PageHeader title={t('app.posting.settings')} level={2} />
      <Text>{t('app.pageNotReady')}</Text>
    </>
  );
}
