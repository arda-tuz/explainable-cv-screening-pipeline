import { BarChart } from '@mantine/charts';
import { Box } from '@mantine/core';
import type { CriterionContribution } from '@/api/generated/client/model';
import { formatNumber } from '@/app/format';
import { useThemeChoice } from '@/theme/ThemeChoice';

export interface ContributionChartProps {
  contributions: CriterionContribution[];
  ariaLabel: string;
}

/** Horizontal bars of the server's points per criterion (16.11.3); the table next to it carries the same data. */
export function ContributionChart({ contributions, ariaLabel }: ContributionChartProps) {
  const { name: theme } = useThemeChoice();
  const data = contributions.map((c) => ({ label: c.label, points: c.points }));
  // the scale ends at the most points any criterion can give (its weight), rounded up to a ten
  const most = Math.max(...contributions.map((c) => c.weight * 100), 10);
  const end = Math.ceil(most / 10) * 10;
  return (
    <Box role="img" aria-label={ariaLabel}>
      <BarChart
        h={Math.max(96, 40 * data.length)}
        data={data}
        dataKey="label"
        orientation="vertical"
        series={[{ name: 'points', color: 'var(--ecsp-chart-1)' }]}
        withBarValueLabel
        valueFormatter={(value) => formatNumber(value, 1)}
        yAxisProps={{ width: 160 }}
        xAxisProps={{ domain: [0, end] }}
        withXAxis={false}
        gridAxis="none"
        // the value label stands after the bar: a full bar needs room for it inside the chart
        barChartProps={{ margin: { right: 44 } }}
        tickLine="none"
        barProps={{
          radius: theme === 'lumen' ? 4 : 0,
          barSize: 18,
          background: { fill: 'var(--ecsp-bg-subtle)', radius: theme === 'lumen' ? 4 : 0 },
        }}
      />
    </Box>
  );
}
