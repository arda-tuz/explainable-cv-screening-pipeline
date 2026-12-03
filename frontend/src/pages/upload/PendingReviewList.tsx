import { Button, Stack, Table, Text, Title } from '@mantine/core';
import { useTranslation } from 'react-i18next';
import { useListApplications } from '@/api/generated/client/ecsp';
import { ErrorState } from '@/components/ErrorState';
import { LoadingState } from '@/components/LoadingState';
import { StatusBadge } from '@/components/StatusBadge';

export interface PendingReviewListProps {
  postingId: number;
  onReview(applicationId: number): void;
}

/** Applications of the posting that wait for a reviewer (status filter done by the server, 15.5.6). */
export function PendingReviewList({ postingId, onReview }: PendingReviewListProps) {
  const { t } = useTranslation();
  const list = useListApplications(postingId, { status: ['NEEDS_REVIEW'] });
  if (list.isPending) return <LoadingState variant="table" rows={2} />;
  if (list.isError) return <ErrorState error={list.error} onRetry={() => void list.refetch()} />;
  const rows = list.data;
  return (
    <Stack gap="sm" className="ecsp-hang">
      <Title order={3}>{t('pages.upload.waitingForReview', { count: rows.length })}</Title>
      {rows.length === 0 ? (
        <Text c="dimmed">{t('pages.upload.noneWaiting')}</Text>
      ) : (
        <Table.ScrollContainer className="ecsp-stack-wrap" minWidth={640}>
          <Table className="ecsp-stack" role="table">
            <Table.Caption className="ecsp-visually-hidden">
              {t('pages.upload.waitingCaption')}
            </Table.Caption>
            <Table.Thead role="rowgroup">
              <Table.Tr role="row">
                <Table.Th role="columnheader" scope="col">
                  {t('pages.upload.columns.candidate')}
                </Table.Th>
                <Table.Th role="columnheader" scope="col">
                  {t('pages.upload.columns.result')}
                </Table.Th>
                <Table.Th role="columnheader" scope="col">
                  {t('pages.upload.columns.reason')}
                </Table.Th>
                <Table.Th role="columnheader" scope="col" ta="right">
                  {t('pages.upload.columns.action')}
                </Table.Th>
              </Table.Tr>
            </Table.Thead>
            <Table.Tbody role="rowgroup">
              {rows.map((row) => (
                <Table.Tr role="row" key={row.id}>
                  <Table.Td role="cell" data-lead>
                    <span className="ecsp-plate">{row.displayId}</span>
                  </Table.Td>
                  <Table.Td role="cell" data-label={t('pages.upload.columns.result')}>
                    <StatusBadge status={row.status} size="sm" />
                  </Table.Td>
                  <Table.Td role="cell" data-label={t('pages.upload.columns.reason')} data-wide>
                    {row.reviewReasons.map((r) => t(`reviewReason.${r}`)).join('; ')}
                  </Table.Td>
                  <Table.Td role="cell" ta="right">
                    {row.allowedActions.includes('REVIEW') && (
                      <Button size="xs" onClick={() => onReview(row.id)}>
                        {t('pages.upload.review')}
                      </Button>
                    )}
                  </Table.Td>
                </Table.Tr>
              ))}
            </Table.Tbody>
          </Table>
        </Table.ScrollContainer>
      )}
    </Stack>
  );
}
