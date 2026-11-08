import { Group, Text } from '@mantine/core';
import { useTranslation } from 'react-i18next';
import type { RankingView } from '@/api/generated/client/model';
import { formatUsd } from '@/app/format';

export interface RankingSummaryProps {
  ranking: RankingView;
}

/** One line of server counts and the posting's LLM cost (16.12.4 rule 1), read as a list. */
export function RankingSummary({ ranking }: RankingSummaryProps) {
  const { t } = useTranslation();
  const { counts } = ranking;
  const items = [
    t('pages.ranking.summary.total', { count: counts.total }),
    t('pages.ranking.summary.scored', { count: counts.scored }),
    t('pages.ranking.summary.pending', { count: counts.pending }),
    t('pages.ranking.summary.needsReview', { count: counts.needsReview }),
    t('pages.ranking.summary.failed', { count: counts.failed }),
    t('pages.ranking.summary.cost', { cost: formatUsd(ranking.postingCostUsd) }),
  ];
  return (
    <Group component="ul" gap={0} m={0} p={0} style={{ listStyle: 'none' }} wrap="wrap">
      {items.map((item, i) => (
        <Text component="li" key={item} size="sm" c="dimmed" className="ecsp-tabular">
          {i > 0 && (
            <Text span aria-hidden="true" mx="sm">
              |
            </Text>
          )}
          {item}
        </Text>
      ))}
    </Group>
  );
}
