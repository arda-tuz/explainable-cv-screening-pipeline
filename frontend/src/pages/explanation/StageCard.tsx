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
      className="ecsp-stage"
      data-testid={`stage-${stage.stage}`}
      data-stage-status={status}
      data-kept={record === null || stage.inherited}
      data-last={last}
    >
      <div className="ecsp-stage-rail" aria-hidden="true">
        <span className="ecsp-stage-number">{stage.number}</span>
      </div>
      <Stack gap="sm" pb="2.5rem" style={{ minWidth: 0 }}>
        <Group gap="sm" wrap="wrap" align="center">
          <Title order={3}>
            {/* the number stands large in the rail; here it is kept for the heading's name only */}
            <span className="ecsp-visually-hidden">{`${stage.number}. `}</span>
            {label}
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
        {stage.summary !== null && (
          // the summary of the last stage is the AI's own sentence; the others are written by the server
          <Text className={stage.stage === 'JUSTIFICATION' ? 'ecsp-reading' : undefined}>
            {stage.summary}
          </Text>
        )}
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
            dense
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
