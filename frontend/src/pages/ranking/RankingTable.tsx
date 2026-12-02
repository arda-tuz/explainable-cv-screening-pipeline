import { Anchor, Badge, Box, Button, Group, Stack, Table, Text } from '@mantine/core';
import { useTranslation } from 'react-i18next';
import { Link } from 'react-router';
import type { ApplicationAction, RankingRow } from '@/api/generated/client/model';
import { formatScore } from '@/app/format';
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
    <Group gap="xs" wrap="nowrap">
      {ROW_ACTIONS.filter((a) => row.allowedActions.includes(a)).map((action) => {
        const label = t(`pages.ranking.actions.${action}`);
        const aria = `${label} ${row.displayId}`;
        switch (action) {
          case 'REVIEW':
            return (
              <Button key={action} size="xs" aria-label={aria} onClick={() => onReview(id)}>
                {label}
              </Button>
            );
          case 'SCREEN':
          case 'RETRY':
            return (
              <Button
                key={action}
                size="xs"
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
                variant="default"
                component={Link}
                to={`/applications/${id}`}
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
    </Group>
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
  return (
    <Table.ScrollContainer minWidth={1000}>
      <Table verticalSpacing="sm">
        <Table.Caption className="ecsp-visually-hidden">
          {t('pages.ranking.caption', { title: postingTitle })}
        </Table.Caption>
        <Table.Thead>
          <Table.Tr>
            <Table.Th scope="col" ta="right">
              {t('pages.ranking.columns.rank')}
            </Table.Th>
            <Table.Th scope="col">{t('pages.ranking.columns.candidate')}</Table.Th>
            <Table.Th scope="col" ta="right">
              {t('pages.ranking.columns.score')}
            </Table.Th>
            <Table.Th scope="col">{t('pages.ranking.columns.status')}</Table.Th>
            <Table.Th scope="col">{t('pages.ranking.columns.justification')}</Table.Th>
            <Table.Th scope="col">{t('pages.ranking.columns.scoredWith')}</Table.Th>
            <Table.Th scope="col">{t('pages.ranking.columns.actions')}</Table.Th>
          </Table.Tr>
        </Table.Thead>
        <Table.Tbody>
          {rows.map((row) => (
            <Table.Tr key={row.applicationId} data-testid={`ranking-row-${row.displayId}`}>
              <Table.Td ta="right">
                <Text ff="var(--ecsp-font-reading)" fz="lg" fw={600} c="dimmed" span>
                  {row.rank ?? '-'}
                </Text>
              </Table.Td>
              <Table.Td style={{ whiteSpace: 'nowrap' }}>
                <Anchor component={Link} to={`/applications/${row.applicationId}`} fw={600}>
                  {row.displayId}
                </Anchor>
              </Table.Td>
              <Table.Td ta="right" w={96}>
                <Stack gap={4} align="flex-end">
                  <Text fw={700} className="ecsp-tabular">
                    {formatScore(row.score)}
                  </Text>
                  {row.score !== null && (
                    <Box aria-hidden="true" w={64} h={3} bg="var(--ecsp-bg-subtle)">
                      <Box h={3} w={`${row.score}%`} bg="var(--mantine-primary-color-filled)" />
                    </Box>
                  )}
                </Stack>
              </Table.Td>
              <Table.Td>
                <Box w="max-content">
                  <StatusBadge status={row.status} size="sm" />
                </Box>
              </Table.Td>
              <Table.Td maw={420}>
                {row.summary === null ? (
                  <Text c="dimmed">-</Text>
                ) : (
                  <Text lineClamp={2} ff="var(--ecsp-font-reading)" fz="md">
                    {row.summary}
                  </Text>
                )}
              </Table.Td>
              <Table.Td>
                {row.scoredWithStrategyLabel === null ? (
                  <Text c="dimmed">-</Text>
                ) : (
                  <Group gap={6} wrap="wrap">
                    <Text size="sm">{row.scoredWithStrategyLabel}</Text>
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
              <Table.Td>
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
