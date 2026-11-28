import { Anchor, Box, Code, Group, Stack, Text, Title } from '@mantine/core';
import { useTranslation } from 'react-i18next';
import { Link } from 'react-router';
import type { StageExplanation } from '@/api/generated/client/model';
import { formatDuration, formatNumber, formatUsd } from '@/app/format';
import { InfoList } from '@/components/InfoList';
import { keyed } from '@/components/keyed';
import { StageStatusBadge } from '@/components/StageStatusBadge';
import { SnapshotView } from './SnapshotView';
import { StageChangeView } from './StageChangeView';

/** One step of the six-stage journey (16.12.6 Tab 1): a dotted rail marks a stage kept from an earlier run. */
export function StageCard({ stage, last }: { stage: StageExplanation; last: boolean }) {
  const { t } = useTranslation();
  const record = stage.record;
  const label = t(`stage.${stage.stage}`);
  const status = record?.status ?? 'NOT_RUN';
  return (
    <Box
      component="li"
      data-testid={`stage-${stage.stage}`}
      data-stage-status={status}
      style={{
        display: 'grid',
        gridTemplateColumns: '2rem minmax(0, 1fr)',
        gap: 'var(--mantine-spacing-md)',
      }}
    >
      <Stack gap={0} align="center">
        <Box
          w={28}
          h={28}
          aria-hidden="true"
          style={{
            display: 'grid',
            placeItems: 'center',
            borderRadius: '50%',
            fontWeight: 700,
            fontSize: '0.8rem',
            background:
              record === null || stage.inherited
                ? 'var(--ecsp-bg-page)'
                : 'var(--mantine-primary-color-filled)',
            color:
              record === null || stage.inherited
                ? 'var(--mantine-primary-color-filled)'
                : 'var(--mantine-primary-color-contrast)',
            boxShadow: 'inset 0 0 0 2px var(--mantine-primary-color-filled)',
          }}
        >
          {stage.number}
        </Box>
        {!last && (
          <Box
            aria-hidden="true"
            style={{
              flex: 1,
              minHeight: 24,
              borderLeft: `2px ${stage.inherited || record === null ? 'dotted' : 'solid'} ${
                record?.status === 'FAILED'
                  ? 'var(--ecsp-danger-text)'
                  : 'var(--mantine-primary-color-filled)'
              }`,
            }}
          />
        )}
      </Stack>
      <Stack gap="xs" pb="xl" style={{ minWidth: 0 }}>
        <Group gap="sm" wrap="wrap" align="center">
          <Title order={3} fz="h4">
            {`${stage.number}. ${label}`}
          </Title>
          <StageStatusBadge status={record?.status ?? null} size="sm" />
          {record !== null && (
            <Text size="sm" c="dimmed" className="ecsp-tabular">
              {formatDuration(record.durationMs)}
            </Text>
          )}
          {stage.inherited && stage.inheritedFromRunNumber !== null && (
            <Text size="sm" c="dimmed">
              {t('timeline.inherited', { run: stage.inheritedFromRunNumber })}
            </Text>
          )}
        </Group>
        {stage.summary !== null && <Text>{stage.summary}</Text>}
        {stage.change !== null && <StageChangeView change={stage.change} />}
        {record?.status === 'FAILED' && (
          <Stack gap={4}>
            <Group gap="xs">
              {record.failureStatus !== null && (
                <Text fw={600}>{t(`status.${record.failureStatus}.label`)}</Text>
              )}
              {record.errorCode !== null && <Code>{record.errorCode}</Code>}
            </Group>
            {record.errorMessage !== null && <Text size="sm">{record.errorMessage}</Text>}
          </Stack>
        )}
        {keyed(record?.llmCalls ?? [], (c) => c.inputHash).map(({ key, item: call, position }) => (
          <Text key={key} size="sm" c="dimmed" className="ecsp-tabular">
            {t('timeline.llmCall', {
              prompt: `${call.promptId} v${call.promptVersion}`,
              model: call.model,
              input: formatNumber(call.inputTokens),
              output: formatNumber(call.outputTokens),
              cost: formatUsd(call.costUsd),
            })}
            {call.servedFromCache && ` ${t('timeline.fromCache')}`}{' '}
            <Anchor
              component={Link}
              to={`?tab=llm#llm-${stage.stage}-${position}`}
              size="sm"
              underline="always"
            >
              {t('timeline.seeCall')}
            </Anchor>
          </Text>
        ))}
        {record !== null && Object.keys(record.facts).length > 0 && (
          <InfoList
            items={Object.entries(record.facts).map(([key, value]) => ({ label: key, value }))}
          />
        )}
        {stage.snapshotBefore !== null && (
          <SnapshotView
            snapshot={stage.snapshotBefore}
            label={t('snapshot.before', { stage: label })}
          />
        )}
      </Stack>
    </Box>
  );
}
