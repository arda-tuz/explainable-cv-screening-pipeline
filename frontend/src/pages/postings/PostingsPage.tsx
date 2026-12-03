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
    <Table.Tr role="row">
      <Table.Td role="cell" data-lead>
        <Anchor
          component={Link}
          to={`${base}/ranking`}
          className="ecsp-posting-title"
          viewTransition
        >
          {posting.title}
        </Anchor>
        {/* how the posting's applications divide; the widths are the server counts (flex-grow) */}
        <div className="ecsp-summary-bar ecsp-posting-bar" aria-hidden="true">
          <span
            data-kind="scored"
            data-empty={posting.scoredCount === 0}
            style={{ flexGrow: posting.scoredCount }}
          />
          <span
            data-kind="pending"
            data-empty={posting.pendingCount === 0}
            style={{ flexGrow: posting.pendingCount }}
          />
          <span
            data-kind="review"
            data-empty={posting.needsReviewCount === 0}
            style={{ flexGrow: posting.needsReviewCount }}
          />
          <span
            data-kind="failed"
            data-empty={posting.failedCount === 0}
            style={{ flexGrow: posting.failedCount }}
          />
        </div>
      </Table.Td>
      <Table.Td role="cell" data-label={t('pages.postings.columns.requirements')}>
        {t('pages.postings.requirementCounts', {
          total: posting.requirementCount,
          required: posting.requiredCount,
          preferred: posting.preferredCount,
        })}
      </Table.Td>
      <Table.Td role="cell" data-label={t('pages.postings.columns.strategy')}>
        {posting.strategyLabel}
      </Table.Td>
      <Table.Td role="cell" data-label={t('pages.postings.columns.applications')} ta="right">
        {formatNumber(posting.applicationCount)}
      </Table.Td>
      <Table.Td role="cell" data-label={t('pages.postings.columns.scored')} ta="right">
        {formatNumber(posting.scoredCount)}
      </Table.Td>
      <Table.Td role="cell" data-label={t('pages.postings.columns.needsReview')} ta="right">
        {formatNumber(posting.needsReviewCount)}
      </Table.Td>
      <Table.Td
        role="cell"
        data-label={t('pages.postings.columns.updated')}
        style={{ whiteSpace: 'nowrap' }}
      >
        <span aria-hidden="true">{formatRelative(posting.updatedAt)}</span>
        <span className="ecsp-visually-hidden">{formatDateTime(posting.updatedAt)}</span>
      </Table.Td>
      <Table.Td role="cell" data-corner>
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
        <Table.ScrollContainer className="ecsp-stack-wrap" minWidth={900}>
          <Table verticalSpacing="lg" className="ecsp-stack ecsp-board" role="table">
            <Table.Caption className="ecsp-visually-hidden">
              {t('pages.postings.caption')}
            </Table.Caption>
            <Table.Thead role="rowgroup">
              <Table.Tr role="row">
                <Table.Th role="columnheader" scope="col">
                  {t('pages.postings.columns.title')}
                </Table.Th>
                <Table.Th role="columnheader" scope="col">
                  {t('pages.postings.columns.requirements')}
                </Table.Th>
                <Table.Th role="columnheader" scope="col">
                  {t('pages.postings.columns.strategy')}
                </Table.Th>
                <Table.Th role="columnheader" scope="col" ta="right">
                  {t('pages.postings.columns.applications')}
                </Table.Th>
                <Table.Th role="columnheader" scope="col" ta="right">
                  {t('pages.postings.columns.scored')}
                </Table.Th>
                <Table.Th role="columnheader" scope="col" ta="right">
                  {t('pages.postings.columns.needsReview')}
                </Table.Th>
                <Table.Th role="columnheader" scope="col">
                  {t('pages.postings.columns.updated')}
                </Table.Th>
                <Table.Th role="columnheader" scope="col">
                  <span className="ecsp-visually-hidden">
                    {t('pages.postings.columns.actions')}
                  </span>
                </Table.Th>
              </Table.Tr>
            </Table.Thead>
            <Table.Tbody role="rowgroup">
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
