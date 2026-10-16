import { ActionIcon, Anchor, Button, Menu, Table } from '@mantine/core';
import { IconDots, IconPlus } from '@tabler/icons-react';
import { useTranslation } from 'react-i18next';
import { Link, useSearchParams } from 'react-router';
import { useListPostings } from '@/api/generated/client/ecsp';
import type { PostingSummary } from '@/api/generated/client/model';
import { formatDateTime, formatNumber, formatRelative } from '@/app/format';
import { parseRouteId } from '@/app/routeIds';
import { EmptyState } from '@/components/EmptyState';
import { ErrorState } from '@/components/ErrorState';
import { LoadingState } from '@/components/LoadingState';
import { PageHeader } from '@/components/PageHeader';
import { useDocumentTitle } from '@/components/RouteFocus';
import { PostingFormModal } from './PostingFormModal';

function PostingRow({ posting, onEdit }: { posting: PostingSummary; onEdit(): void }) {
  const { t } = useTranslation();
  const base = `/postings/${posting.id}`;
  return (
    <Table.Tr>
      <Table.Td>
        <Anchor component={Link} to={`${base}/ranking`} fw={600}>
          {posting.title}
        </Anchor>
      </Table.Td>
      <Table.Td>
        {t('pages.postings.requirementCounts', {
          total: posting.requirementCount,
          required: posting.requiredCount,
          preferred: posting.preferredCount,
        })}
      </Table.Td>
      <Table.Td>{posting.strategyLabel}</Table.Td>
      <Table.Td ta="right">{formatNumber(posting.applicationCount)}</Table.Td>
      <Table.Td ta="right">{formatNumber(posting.scoredCount)}</Table.Td>
      <Table.Td ta="right">{formatNumber(posting.needsReviewCount)}</Table.Td>
      <Table.Td style={{ whiteSpace: 'nowrap' }}>
        <span aria-hidden="true">{formatRelative(posting.updatedAt)}</span>
        <span className="ecsp-visually-hidden">{formatDateTime(posting.updatedAt)}</span>
      </Table.Td>
      <Table.Td>
        <Menu position="bottom-end" withinPortal>
          <Menu.Target>
            <ActionIcon aria-label={t('pages.postings.actionsFor', { title: posting.title })}>
              <IconDots size={18} aria-hidden="true" />
            </ActionIcon>
          </Menu.Target>
          <Menu.Dropdown>
            <Menu.Item component={Link} to={`${base}/ranking`}>
              {t('pages.postings.menu.ranking')}
            </Menu.Item>
            <Menu.Item component={Link} to={`${base}/upload`}>
              {t('pages.postings.menu.upload')}
            </Menu.Item>
            <Menu.Item component={Link} to={`${base}/settings`}>
              {t('pages.postings.menu.settings')}
            </Menu.Item>
            <Menu.Item onClick={onEdit}>{t('pages.postings.menu.edit')}</Menu.Item>
          </Menu.Dropdown>
        </Menu>
      </Table.Td>
    </Table.Tr>
  );
}

/** Job postings with server-computed counts in server order (16.12.2, R-FE-2); create and edit through the dialog. */
export function Component() {
  const { t } = useTranslation();
  const [params, setParams] = useSearchParams();
  const postings = useListPostings();
  useDocumentTitle(t('pages.postings.documentTitle'));

  const editId = parseRouteId(params.get('edit') ?? undefined);
  const target = params.get('new') === '1' ? 'new' : editId;

  const open = (value: 'new' | number) =>
    setParams(value === 'new' ? { new: '1' } : { edit: String(value) });
  const close = () => setParams({}, { replace: true });

  const newButton = (
    <Button leftSection={<IconPlus size={16} aria-hidden="true" />} onClick={() => open('new')}>
      {t('pages.postings.newPosting')}
    </Button>
  );

  return (
    <>
      <PageHeader title={t('pages.postings.title')} actions={newButton} />
      {postings.isPending && <LoadingState variant="table" rows={5} />}
      {postings.isError && (
        <ErrorState error={postings.error} onRetry={() => void postings.refetch()} />
      )}
      {postings.data !== undefined && postings.data.length === 0 && (
        <EmptyState
          title={t('pages.postings.empty.title')}
          text={t('pages.postings.empty.text')}
          action={{ label: t('pages.postings.newPosting'), onClick: () => open('new') }}
        />
      )}
      {postings.data !== undefined && postings.data.length > 0 && (
        <Table.ScrollContainer minWidth={900}>
          <Table stickyHeader>
            <Table.Caption className="ecsp-visually-hidden">
              {t('pages.postings.caption')}
            </Table.Caption>
            <Table.Thead>
              <Table.Tr>
                <Table.Th scope="col">{t('pages.postings.columns.title')}</Table.Th>
                <Table.Th scope="col">{t('pages.postings.columns.requirements')}</Table.Th>
                <Table.Th scope="col">{t('pages.postings.columns.strategy')}</Table.Th>
                <Table.Th scope="col" ta="right">
                  {t('pages.postings.columns.applications')}
                </Table.Th>
                <Table.Th scope="col" ta="right">
                  {t('pages.postings.columns.scored')}
                </Table.Th>
                <Table.Th scope="col" ta="right">
                  {t('pages.postings.columns.needsReview')}
                </Table.Th>
                <Table.Th scope="col">{t('pages.postings.columns.updated')}</Table.Th>
                <Table.Th scope="col">
                  <span className="ecsp-visually-hidden">
                    {t('pages.postings.columns.actions')}
                  </span>
                </Table.Th>
              </Table.Tr>
            </Table.Thead>
            <Table.Tbody>
              {postings.data.map((posting) => (
                <PostingRow key={posting.id} posting={posting} onEdit={() => open(posting.id)} />
              ))}
            </Table.Tbody>
          </Table>
        </Table.ScrollContainer>
      )}
      <PostingFormModal target={target} onClose={close} />
    </>
  );
}
