import { BarChart } from '@mantine/charts';
import {
  Accordion,
  Alert,
  Box,
  Button,
  Grid,
  Group,
  Loader,
  Stack,
  Table,
  Text,
  Title,
} from '@mantine/core';
import { IconAlertTriangle, IconFlask } from '@tabler/icons-react';
import { lazy, Suspense, useState } from 'react';
import { useTranslation } from 'react-i18next';
import type { WhatIfComparison, WhatIfSide } from '@/api/generated/client/model';
import { formatNumber, formatScore, formatUsd } from '@/app/format';
import { keyed } from '@/components/keyed';
import { ScoreRing } from '@/components/ScoreRing';
import { StatusBadge } from '@/components/StatusBadge';
import { scrollRegionProps } from '@/components/scrollRegion';
import { useThemeChoice } from '@/theme/ThemeChoice';
import { LlmCallCard } from './LlmCallCard';
import { JustificationView, ScoreBreakdown } from './ScoreTab';

const DiffViewer = lazy(() => import('react-diff-viewer-continued'));

/** "+12.5", "-24.5", "0.0": the server's delta with an explicit sign (P2). */
function signed(value: number): string {
  const text = formatScore(Math.abs(value));
  return value > 0 ? `+${text}` : value < 0 ? `-${text}` : text;
}

function Side({
  id,
  title,
  side,
  delta,
}: {
  id: string;
  title: string;
  side: WhatIfSide;
  delta?: number | null;
}) {
  const { t } = useTranslation();
  return (
    <Box component="section" aria-labelledby={id} p="lg" bg="var(--ecsp-bg-panel)" h="100%">
      <Stack gap="md">
        <Title order={3} id={id}>
          {title}
        </Title>
        <Group gap="lg" align="flex-end" wrap="wrap">
          <ScoreRing value={side.score.value} size={96} />
          <Stack gap={2}>
            <Text fw={600}>{side.score.strategyLabel}</Text>
            {delta !== undefined && delta !== null && (
              <Text size="sm" className="ecsp-tabular">
                {t('whatIf.change', { delta: signed(delta) })}
              </Text>
            )}
          </Stack>
        </Group>
        <ScoreBreakdown score={side.score} withChart={false} />
        <JustificationView justification={side.justification} />
      </Stack>
    </Box>
  );
}

/** The what-if answer, component state only (R-FE-8); the banner is static UI shown with every result (16.12.6). */
export function WhatIfResult({ result }: { result: WhatIfComparison }) {
  const { t } = useTranslation();
  const { name: theme } = useThemeChoice();
  const [showDiff, setShowDiff] = useState(false);
  const variant = result.variant;
  const chartData = result.rows.map((r) => ({
    label: r.label,
    official: r.officialPoints ?? 0,
    whatIf: r.variantPoints ?? 0,
  }));
  return (
    <Stack gap="lg" data-testid="what-if-result">
      <Alert
        color="gray"
        variant="outline"
        role="status"
        icon={<IconFlask aria-hidden="true" />}
        title={t('whatIf.bannerTitle')}
      >
        {t('whatIf.bannerText')}
      </Alert>

      {result.failure !== null && (
        <Alert color="orange" variant="light" icon={<IconAlertTriangle aria-hidden="true" />}>
          <Stack gap="xs">
            <Text size="sm">
              {t('whatIf.failed', {
                stage: t(`stage.${result.failure.stage}`),
                message: result.failure.message,
                code: result.failure.errorCode,
              })}
            </Text>
            <StatusBadge status={result.failure.status} size="sm" />
          </Stack>
        </Alert>
      )}

      <Grid gap="lg">
        <Grid.Col span={{ base: 12, md: variant === null ? 12 : 6 }}>
          <Side id="what-if-official" title={t('whatIf.official')} side={result.official} />
        </Grid.Col>
        {variant !== null && (
          <Grid.Col span={{ base: 12, md: 6 }}>
            <Side
              id="what-if-variant"
              title={t('whatIf.variant')}
              side={variant}
              delta={result.scoreDelta}
            />
          </Grid.Col>
        )}
      </Grid>

      {variant !== null && (
        <Stack gap="sm" className="ecsp-hang">
          <Title order={3}>{t('whatIf.comparison')}</Title>
          <Box role="img" aria-label={t('whatIf.chartLabel')}>
            <BarChart
              h={Math.max(160, 56 * chartData.length)}
              data={chartData}
              dataKey="label"
              orientation="vertical"
              withLegend
              withBarValueLabel
              valueFormatter={(value) => formatNumber(value, 1)}
              yAxisProps={{ width: 160 }}
              withXAxis={false}
              gridAxis="none"
              barChartProps={{ margin: { right: 44 } }}
              tickLine="none"
              barProps={{ radius: theme === 'lumen' ? 3 : 0, barSize: 14 }}
              series={[
                { name: 'official', label: t('whatIf.official'), color: 'var(--ecsp-chart-1)' },
                { name: 'whatIf', label: t('whatIf.variantShort'), color: 'var(--ecsp-chart-2)' },
              ]}
            />
          </Box>
          <Table.ScrollContainer
            className="ecsp-fit-wrap"
            minWidth={560}
            {...scrollRegionProps(t('whatIf.comparison'))}
          >
            <Table className="ecsp-fit">
              <Table.Caption className="ecsp-visually-hidden">
                {t('whatIf.comparison')}
              </Table.Caption>
              <Table.Thead>
                <Table.Tr>
                  <Table.Th scope="col">{t('score.criterion')}</Table.Th>
                  <Table.Th scope="col" ta="right">
                    {t('whatIf.official')}
                  </Table.Th>
                  <Table.Th scope="col" ta="right">
                    {t('whatIf.variantShort')}
                  </Table.Th>
                  <Table.Th scope="col" ta="right">
                    {t('whatIf.changeColumn')}
                  </Table.Th>
                </Table.Tr>
              </Table.Thead>
              <Table.Tbody>
                {result.rows.map((r) => (
                  <Table.Tr key={r.key}>
                    <Table.Td>{r.label}</Table.Td>
                    <Table.Td ta="right">
                      {r.officialPoints === null ? '-' : formatNumber(r.officialPoints, 1)}
                    </Table.Td>
                    <Table.Td ta="right">
                      {r.variantPoints === null ? '-' : formatNumber(r.variantPoints, 1)}
                    </Table.Td>
                    <Table.Td ta="right">
                      {r.deltaPoints === null ? '-' : signed(r.deltaPoints)}
                    </Table.Td>
                  </Table.Tr>
                ))}
              </Table.Tbody>
            </Table>
          </Table.ScrollContainer>
          <Group>
            <Button
              variant="subtle"
              aria-expanded={showDiff}
              onClick={() => setShowDiff((s) => !s)}
            >
              {showDiff ? t('whatIf.hideDiff') : t('whatIf.showDiff')}
            </Button>
          </Group>
          {showDiff && (
            <Suspense fallback={<Loader size="sm" />}>
              <DiffViewer
                oldValue={result.official.justification.text}
                newValue={variant.justification.text}
                splitView
                hideLineNumbers
              />
            </Suspense>
          )}
        </Stack>
      )}

      {result.llmCalls.length > 0 && (
        <Accordion variant="default">
          <Accordion.Item value="calls">
            <Accordion.Control>
              {t('whatIf.calls', {
                count: result.llmCalls.length,
                cost: formatUsd(result.costUsd),
              })}
            </Accordion.Control>
            <Accordion.Panel>
              {keyed(result.llmCalls, (c) => c.inputHash).map(({ key, item: call, position }) => (
                <LlmCallCard key={key} call={call} anchorId={`what-if-call-${position}`} />
              ))}
            </Accordion.Panel>
          </Accordion.Item>
        </Accordion>
      )}
    </Stack>
  );
}
