import { Group, Stack, Text, Title } from '@mantine/core';
import { useTranslation } from 'react-i18next';
import type { ExplanationReport, Stage } from '@/api/generated/client/model';
import { formatNumber, formatUsd } from '@/app/format';
import { keyed } from '@/components/keyed';
import { LlmCallCard } from './LlmCallCard';

const LLM_STAGES: Stage[] = ['SKILL_EXTRACTION', 'MATCHING', 'SCORING', 'JUSTIFICATION'];

/** Every LLM attempt of the official trail, per stage in server order (16.12.6 Tab 3, FR-04.3). */
export function LlmCallsTab({ report }: { report: ExplanationReport }) {
  const { t } = useTranslation();
  const { totals } = report;
  return (
    <Stack gap="xl">
      <Group justify="space-between" wrap="wrap" align="baseline">
        <Title order={2}>{t('explanation.tabs.llm')}</Title>
        <Text size="sm" c="dimmed" className="ecsp-tabular">
          {t('llm.totals', {
            calls: totals.calls,
            cached: totals.cachedCalls,
            input: formatNumber(totals.inputTokens),
            output: formatNumber(totals.outputTokens),
            cost: formatUsd(totals.costUsd),
          })}
        </Text>
      </Group>
      {report.stages
        .filter((s) => LLM_STAGES.includes(s.stage))
        .map((s) => {
          const record = s.record;
          return (
            <Stack key={s.stage} gap={0} className="ecsp-hang">
              <Group gap="sm" wrap="wrap" mb="xs">
                <Title order={3}>{t(`stage.${s.stage}`)}</Title>
                {s.inherited && s.inheritedFromRunNumber !== null && (
                  <Text size="sm" c="dimmed">
                    {t('timeline.inherited', { run: s.inheritedFromRunNumber })}
                  </Text>
                )}
              </Group>
              {record === null ? (
                <Text c="dimmed">{t('stageStatus.NOT_RUN')}</Text>
              ) : record.llmCalls.length === 0 ? (
                <Text c="dimmed">
                  {t('llm.deterministic', { strategy: report.score?.strategyLabel ?? '' })}
                </Text>
              ) : (
                keyed(record.llmCalls, (c) => c.inputHash).map(({ key, item: call, position }) => (
                  <LlmCallCard
                    key={key}
                    call={call}
                    anchorId={`llm-${s.stage}-${position}`}
                    failedStage={record.status === 'FAILED'}
                  />
                ))
              )}
            </Stack>
          );
        })}
    </Stack>
  );
}
