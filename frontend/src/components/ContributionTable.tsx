import { Table, Text } from '@mantine/core';
import { useTranslation } from 'react-i18next';
import type { CriterionContribution } from '@/api/generated/client/model';
import { formatNumber, formatPercent, formatScore } from '@/app/format';
import { scrollRegionProps } from './scrollRegion';

export interface ContributionTableProps {
  contributions: CriterionContribution[];
  /** The server's Score.value; never a sum computed here (R-FE-1). */
  total: number;
  caption: string;
}

/** Criterion, raw value, weight, points in strategy order; the total row is the server score (16.11.3). */
export function ContributionTable({ contributions, total, caption }: ContributionTableProps) {
  const { t } = useTranslation();
  return (
    <Table.ScrollContainer className="ecsp-fit-wrap" minWidth={420} {...scrollRegionProps(caption)}>
      <Table className="ecsp-fit">
        <Table.Caption className="ecsp-visually-hidden">{caption}</Table.Caption>
        <Table.Thead>
          <Table.Tr>
            <Table.Th scope="col">{t('score.criterion')}</Table.Th>
            <Table.Th scope="col" ta="right">
              {t('score.rawValue')}
            </Table.Th>
            <Table.Th scope="col" ta="right">
              {t('score.weight')}
            </Table.Th>
            <Table.Th scope="col" ta="right">
              {t('score.points')}
            </Table.Th>
          </Table.Tr>
        </Table.Thead>
        <Table.Tbody>
          {contributions.map((c) => (
            <Table.Tr key={c.key}>
              <Table.Td>{c.label}</Table.Td>
              <Table.Td ta="right">{formatNumber(c.rawValue, 2)}</Table.Td>
              <Table.Td ta="right">{formatPercent(c.weight)}</Table.Td>
              <Table.Td ta="right">{formatNumber(c.points, 1)}</Table.Td>
            </Table.Tr>
          ))}
        </Table.Tbody>
        <Table.Tfoot>
          <Table.Tr>
            <Table.Th scope="row" colSpan={3}>
              {t('score.totalScore')}
            </Table.Th>
            <Table.Td ta="right">
              <Text fw={700} span>
                {formatScore(total)}
              </Text>
            </Table.Td>
          </Table.Tr>
        </Table.Tfoot>
      </Table>
    </Table.ScrollContainer>
  );
}
