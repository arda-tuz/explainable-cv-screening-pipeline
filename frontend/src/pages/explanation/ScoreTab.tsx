import { Alert, Grid, Group, List, Stack, Table, Text, Title } from '@mantine/core';
import { IconAlertTriangle } from '@tabler/icons-react';
import { useTranslation } from 'react-i18next';
import type { Justification, Score, StrategyParameters } from '@/api/generated/client/model';
import { formatNumber } from '@/app/format';
import { ContributionChart } from '@/components/ContributionChart';
import { ContributionTable } from '@/components/ContributionTable';
import { InfoList } from '@/components/InfoList';
import { keyed } from '@/components/keyed';
import { ScoreRing } from '@/components/ScoreRing';
import { scrollRegionProps } from '@/components/scrollRegion';

export function ParametersView({ parameters }: { parameters: StrategyParameters }) {
  const { t } = useTranslation();
  switch (parameters.type) {
    case 'WEIGHTED':
      return (
        <InfoList
          items={[
            { label: t('weights.required'), value: `${parameters.requiredWeightPct} %` },
            { label: t('weights.preferred'), value: `${parameters.preferredWeightPct} %` },
            { label: t('weights.experience'), value: `${parameters.experienceWeightPct} %` },
          ]}
        />
      );
    case 'RUBRIC':
      return (
        <Table.ScrollContainer
          className="ecsp-fit-wrap"
          minWidth={420}
          {...scrollRegionProps(t('rubric.caption'))}
        >
          <Table className="ecsp-fit">
            <Table.Caption className="ecsp-visually-hidden">{t('rubric.caption')}</Table.Caption>
            <Table.Thead>
              <Table.Tr>
                <Table.Th scope="col">{t('rubric.key')}</Table.Th>
                <Table.Th scope="col">{t('rubric.label')}</Table.Th>
                <Table.Th scope="col" ta="right">
                  {t('rubric.weight')}
                </Table.Th>
              </Table.Tr>
            </Table.Thead>
            <Table.Tbody>
              {parameters.criteria.map((c) => (
                <Table.Tr key={c.key}>
                  <Table.Td ff="monospace" fz="0.8125rem">
                    {c.key}
                  </Table.Td>
                  <Table.Td>{c.label}</Table.Td>
                  <Table.Td ta="right">{`${c.weightPct} %`}</Table.Td>
                </Table.Tr>
              ))}
            </Table.Tbody>
          </Table>
        </Table.ScrollContainer>
      );
  }
}

/** Score composition of one side (official or what-if): knock-out alert, or chart + table with the server total. */
export function ScoreBreakdown({ score, withChart = true }: { score: Score; withChart?: boolean }) {
  const { t } = useTranslation();
  if (score.reason !== null) {
    return (
      <Stack gap="sm">
        <Alert
          color="orange"
          variant="light"
          icon={<IconAlertTriangle aria-hidden="true" />}
          title={t('score.knockOut')}
        >
          {score.reason}
        </Alert>
        {score.contributions.length === 0 && <Text>{t('score.noBreakdown')}</Text>}
      </Stack>
    );
  }
  const ariaLabel = t('score.chartLabel', {
    items: score.contributions.map((c) => `${c.label} ${formatNumber(c.points, 1)}`).join(', '),
  });
  return (
    <Stack gap="sm">
      {withChart && <ContributionChart contributions={score.contributions} ariaLabel={ariaLabel} />}
      <ContributionTable
        contributions={score.contributions}
        total={score.value}
        caption={t('score.tableCaption')}
      />
      <Text size="sm" c="dimmed">
        {t('score.rawValueNote')}
      </Text>
      <Text size="sm" c="dimmed">
        {t('score.roundingNote')}
      </Text>
    </Stack>
  );
}

export function JustificationView({ justification }: { justification: Justification }) {
  const { t } = useTranslation();
  const paragraphs = justification.text.split(/\n\s*\n/);
  return (
    <Stack gap="md">
      <Text fw={700} className="ecsp-reading">
        {justification.summary}
      </Text>
      {keyed(paragraphs, (p) => p).map(({ key, item: p }) => (
        <Text key={key} className="ecsp-reading">
          {p}
        </Text>
      ))}
      <Grid gap="xl">
        <Grid.Col span={{ base: 12, sm: 6 }}>
          <Title order={4}>{t('score.strengths')}</Title>
          <List className="ecsp-reading" spacing={4}>
            {justification.strengths.map((s) => (
              <List.Item key={s}>{s}</List.Item>
            ))}
          </List>
        </Grid.Col>
        <Grid.Col span={{ base: 12, sm: 6 }}>
          <Title order={4}>{t('score.gaps')}</Title>
          <List className="ecsp-reading" spacing={4}>
            {justification.gaps.map((g) => (
              <List.Item key={g}>{g}</List.Item>
            ))}
          </List>
        </Grid.Col>
      </Grid>
    </Stack>
  );
}

/** Score, criteria, parameters and the justification of the official run (16.12.6 Tab 4). */
export function ScoreTab({
  score,
  justification,
}: {
  score: Score | null;
  justification: Justification | null;
}) {
  const { t } = useTranslation();
  if (score === null) return null;
  return (
    <Stack gap="xl">
      <Title order={2}>{t('explanation.tabs.score')}</Title>
      <Group gap="xl" align="flex-end">
        <ScoreRing value={score.value} size={72} />
        <Text fw={600}>{score.strategyLabel}</Text>
      </Group>
      <Stack gap="sm" className="ecsp-hang">
        <Title order={3}>{t('score.byCriterion')}</Title>
        <ScoreBreakdown score={score} />
      </Stack>
      <Stack gap="sm" className="ecsp-hang">
        <Title order={3}>{t('score.parameters')}</Title>
        <ParametersView parameters={score.parameters} />
      </Stack>
      {justification !== null && (
        <Stack gap="sm" className="ecsp-hang">
          <Title order={3}>{t('score.justification')}</Title>
          <JustificationView justification={justification} />
        </Stack>
      )}
    </Stack>
  );
}
