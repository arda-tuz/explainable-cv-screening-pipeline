import { BarChart } from '@mantine/charts';
import { Box } from '@mantine/core';
import type { CriterionContribution } from '@/api/generated/client/model';
import { formatNumber } from '@/app/format';

export interface ContributionChartProps {
  contributions: CriterionContribution[];
  ariaLabel: string;
}

/** Horizontal bars of the server's points per criterion (16.11.3); the table next to it carries the same data. */
export function ContributionChart({ contributions, ariaLabel }: ContributionChartProps) {
  const data = contributions.map((c) => ({ label: c.label, points: c.points }));
  return (
    <Box role="img" aria-label={ariaLabel}>
      <BarChart
        h={Math.max(120, 44 * data.length)}
        data={data}
        dataKey="label"
        orientation="vertical"
        series={[{ name: 'points', color: 'var(--ecsp-chart-1)' }]}
        withBarValueLabel
        valueFormatter={(value) => formatNumber(value, 1)}
        yAxisProps={{ width: 160 }}
        xAxisProps={{ domain: [0, 100] }}
        gridAxis="none"
        barProps={{ radius: 0 }}
      />
    </Box>
  );
}
