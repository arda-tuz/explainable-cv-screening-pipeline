import { useTranslation } from 'react-i18next';
import type { RankingView } from '@/api/generated/client/model';
import { formatUsd } from '@/app/format';

export interface RankingSummaryProps {
  ranking: RankingView;
}

/**
 * The server counts and the posting's LLM cost (16.12.4 rule 1), read as a list, under one bar that shows how the
 * applications divide. The widths come straight from the counts (flex-grow); nothing is computed here.
 */
export function RankingSummary({ ranking }: RankingSummaryProps) {
  const { t } = useTranslation();
  const { counts } = ranking;
  const parts = [
    {
      kind: 'scored',
      count: counts.scored,
      text: t('pages.ranking.summary.scored', { count: counts.scored }),
    },
    {
      kind: 'pending',
      count: counts.pending,
      text: t('pages.ranking.summary.pending', { count: counts.pending }),
    },
    {
      kind: 'review',
      count: counts.needsReview,
      text: t('pages.ranking.summary.needsReview', { count: counts.needsReview }),
    },
    {
      kind: 'failed',
      count: counts.failed,
      text: t('pages.ranking.summary.failed', { count: counts.failed }),
    },
  ];
  return (
    <div className="ecsp-summary">
      <div className="ecsp-summary-bar" aria-hidden="true">
        {parts.map((part) => (
          <span
            key={part.kind}
            data-kind={part.kind}
            data-empty={part.count === 0}
            style={{ flexGrow: part.count }}
          />
        ))}
      </div>
      <ul className="ecsp-summary-list ecsp-tabular">
        <li>{t('pages.ranking.summary.total', { count: counts.total })}</li>
        {parts.map((part) => (
          <li key={part.kind} data-kind={part.kind}>
            {part.text}
          </li>
        ))}
        <li>{t('pages.ranking.summary.cost', { cost: formatUsd(ranking.postingCostUsd) })}</li>
      </ul>
    </div>
  );
}
