import { Anchor, Badge, Box, Button, Group, Stack, Table, Text } from '@mantine/core';
import { useRef } from 'react';
import { useTranslation } from 'react-i18next';
import { Link } from 'react-router';
import type { ApplicationAction, RankingRow } from '@/api/generated/client/model';
import { formatScore } from '@/app/format';
import { useLive, useMoveToNewPlace } from '@/app/motion';
import { StatusBadge } from '@/components/StatusBadge';

export interface RankingTableProps {
  postingTitle: string;
  rows: RankingRow[];
  /** The application whose Screen/Retry request is in flight (button loader until the 202). */
  pendingApplicationId: number | null;
  onReview(applicationId: number): void;
  onScreen(applicationId: number): void;
}

/** Fixed order of the per-row controls (16.12.4 rule 2); RESCORE is posting-level and not offered here. */
type RowAction = Exclude<ApplicationAction, 'RESCORE'>;
const ROW_ACTIONS: RowAction[] = ['REVIEW', 'SCREEN', 'RETRY', 'EXPLAIN', 'WHAT_IF'];

function Actions({
  row,
  pending,
  onReview,
  onScreen,
}: {
  row: RankingRow;
  pending: boolean;
  onReview(id: number): void;
  onScreen(id: number): void;
}) {
  const { t } = useTranslation();
  const id = row.applicationId;
  return (
    <div className="ecsp-row-actions">
      {ROW_ACTIONS.filter((a) => row.allowedActions.includes(a)).map((action) => {
        const label = t(`pages.ranking.actions.${action}`);
        const aria = `${label} ${row.displayId}`;
        switch (action) {
          case 'REVIEW':
            return (
              <Button
                key={action}
                size="xs"
                data-action={action}
                aria-label={aria}
                onClick={() => onReview(id)}
              >
                {label}
              </Button>
            );
          case 'SCREEN':
          case 'RETRY':
            return (
              <Button
                key={action}
                size="xs"
                data-action={action}
                aria-label={aria}
                loading={pending}
                onClick={() => onScreen(id)}
              >
                {label}
              </Button>
            );
          case 'EXPLAIN':
            return (
              <Button
                key={action}
                size="xs"
                data-action={action}
                variant="default"
                component={Link}
                to={`/applications/${id}`}
                viewTransition
                aria-label={aria}
              >
                {label}
              </Button>
            );
          case 'WHAT_IF':
            return (
              <Button
                key={action}
                size="xs"
                data-action={action}
                variant="subtle"
                component={Link}
                to={`/applications/${id}?tab=what-if`}
                aria-label={aria}
              >
                {label}
              </Button>
            );
          default:
            return null;
        }
      })}
    </div>
  );
}

/** Ranked rows in server order (R-FE-2): no client sort, header cells are plain column headers. */
export function RankingTable({
  postingTitle,
  rows,
  pendingApplicationId,
  onReview,
  onScreen,
}: RankingTableProps) {
  const { t } = useTranslation();
  const board = useRef<HTMLDivElement>(null);
  const live = useLive();
  useMoveToNewPlace(board, rows.map((row) => row.applicationId).join(','));
  return (
    <Table.ScrollContainer
      minWidth={1000}
      ref={board}
      data-live={live}
      className="ecsp-ranking-wrap"
    >
      <Table verticalSpacing="lg" className="ecsp-board ecsp-ranking" role="table">
        <Table.Caption className="ecsp-visually-hidden">
          {t('pages.ranking.caption', { title: postingTitle })}
        </Table.Caption>
        <Table.Thead role="rowgroup">
          <Table.Tr role="row">
            <Table.Th role="columnheader" scope="col" ta="right">
              {t('pages.ranking.columns.rank')}
            </Table.Th>
            <Table.Th role="columnheader" scope="col">
              {t('pages.ranking.columns.candidate')}
            </Table.Th>
            <Table.Th role="columnheader" scope="col" ta="right">
              {t('pages.ranking.columns.score')}
            </Table.Th>
            <Table.Th role="columnheader" scope="col">
              {t('pages.ranking.columns.status')}
            </Table.Th>
            <Table.Th role="columnheader" scope="col">
              {t('pages.ranking.columns.justification')}
            </Table.Th>
            <Table.Th role="columnheader" scope="col">
              {t('pages.ranking.columns.scoredWith')}
            </Table.Th>
            <Table.Th role="columnheader" scope="col" ta="right">
              {t('pages.ranking.columns.actions')}
            </Table.Th>
          </Table.Tr>
        </Table.Thead>
        <Table.Tbody role="rowgroup">
          {rows.map((row) => (
            <Table.Tr
              role="row"
              key={row.applicationId}
              data-testid={`ranking-row-${row.displayId}`}
              data-move-key={row.applicationId}
            >
              <Table.Td
                role="cell"
                data-area="rank"
                ta="right"
                className="ecsp-rank"
                data-ranked={row.rank !== null}
              >
                {row.rank ?? '-'}
              </Table.Td>
              <Table.Td role="cell" data-area="plate" style={{ whiteSpace: 'nowrap' }}>
                <Anchor
                  component={Link}
                  to={`/applications/${row.applicationId}`}
                  className="ecsp-plate"
                  underline="never"
                  viewTransition
                  style={{ viewTransitionName: `plate-${row.applicationId}` }}
                >
                  {row.displayId}
                </Anchor>
              </Table.Td>
              <Table.Td role="cell" data-area="score" ta="right" w={120}>
                <Stack gap={6} align="flex-end">
                  <Text className="ecsp-score ecsp-tabular" data-scored={row.score !== null}>
                    <span key={formatScore(row.score)} className="ecsp-roll">
                      {formatScore(row.score)}
                    </span>
                  </Text>
                  {row.score !== null && (
                    <Box aria-hidden="true" className="ecsp-meter" w={88}>
                      <span style={{ width: `${row.score}%` }} />
                    </Box>
                  )}
                </Stack>
              </Table.Td>
              <Table.Td role="cell" data-area="status">
                <Box w="max-content" key={row.status} className="ecsp-roll">
                  <StatusBadge status={row.status} size="sm" />
                </Box>
              </Table.Td>
              <Table.Td role="cell" data-area="text" data-empty={row.summary === null} maw={420}>
                {row.summary === null ? (
                  <Text c="dimmed">-</Text>
                ) : (
                  <Text lineClamp={2} ff="var(--ecsp-font-reading)" fz="md" lh={1.45}>
                    {row.summary}
                  </Text>
                )}
              </Table.Td>
              <Table.Td
                role="cell"
                data-area="with"
                data-empty={row.scoredWithStrategyLabel === null}
              >
                {row.scoredWithStrategyLabel === null ? (
                  <Text c="dimmed">-</Text>
                ) : (
                  <Group gap={6} wrap="wrap">
                    <Text size="sm" style={{ whiteSpace: 'nowrap' }}>
                      {row.scoredWithStrategyLabel}
                    </Text>
                    {row.strategyOutdated && (
                      <Badge className="ecsp-status-badge" data-family="neutral" size="sm">
                        {t('pages.ranking.previousStrategy')}
                        <span className="ecsp-visually-hidden">
                          {' '}
                          {t('pages.ranking.previousStrategyHint')}
                        </span>
                      </Badge>
                    )}
                  </Group>
                )}
              </Table.Td>
              <Table.Td role="cell" data-area="actions">
                <Actions
                  row={row}
                  pending={pendingApplicationId === row.applicationId}
                  onReview={onReview}
                  onScreen={onScreen}
                />
              </Table.Td>
            </Table.Tr>
          ))}
        </Table.Tbody>
      </Table>
    </Table.ScrollContainer>
  );
}
