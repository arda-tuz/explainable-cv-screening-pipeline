import { Badge, Box, CopyButton, Group, Stack, Text, UnstyledButton } from '@mantine/core';
import { useTranslation } from 'react-i18next';
import type { LlmCallMetadata } from '@/api/generated/client/model';
import { formatDuration, formatNumber, formatUsd } from '@/app/format';
import { InfoList } from '@/components/InfoList';
import { JsonPanel } from '@/components/JsonPanel';

export interface LlmCallCardProps {
  call: LlmCallMetadata;
  anchorId: string;
  failedStage?: boolean;
}

/** One paid or cached LLM attempt with its response (16.12.6 Tab 3): a ruled block, not a card. */
export function LlmCallCard({ call, anchorId, failedStage = false }: LlmCallCardProps) {
  const { t } = useTranslation();
  return (
    <Box
      id={anchorId}
      data-testid="llm-call"
      data-cached={String(call.servedFromCache)}
      className="ecsp-call"
    >
      <Stack gap="sm">
        <Group gap="sm" wrap="wrap">
          <Text fw={700}>{`${call.promptId} v${call.promptVersion}`}</Text>
          <Text size="sm" c="dimmed">
            {`${call.model} (${call.provider})`}
          </Text>
          {call.servedFromCache && (
            <Badge className="ecsp-status-badge" data-family="warning" size="sm">
              {t('llm.fromCache')}
            </Badge>
          )}
          {failedStage && (
            <Badge className="ecsp-status-badge" data-family="danger" size="sm">
              {t('llm.failedAttempt')}
            </Badge>
          )}
        </Group>
        <InfoList
          items={[
            {
              label: t('llm.tokens'),
              value: t('llm.tokensValue', {
                input: formatNumber(call.inputTokens),
                output: formatNumber(call.outputTokens),
                cacheRead: formatNumber(call.cacheReadTokens),
                cacheWrite: formatNumber(call.cacheWriteTokens),
              }),
            },
            { label: t('llm.cost'), value: formatUsd(call.costUsd) },
            { label: t('llm.attempts'), value: String(call.attempts) },
            { label: t('llm.latency'), value: formatDuration(call.latencyMs) },
            {
              label: t('llm.requestId'),
              value: (
                <Text span ff="monospace" fz="0.8125rem">
                  {call.providerRequestId ?? '-'}
                </Text>
              ),
            },
            {
              label: t('llm.inputHash'),
              value: (
                <CopyButton value={call.inputHash}>
                  {({ copied, copy }) => (
                    <UnstyledButton onClick={copy} aria-label={t('llm.copyHash')} fz="sm">
                      {copied ? t('llm.copied') : `${call.inputHash.slice(0, 12)}...`}
                    </UnstyledButton>
                  )}
                </CopyButton>
              ),
            },
          ]}
        />
        {call.responseJson === null ? (
          <Text size="sm" c="dimmed">
            {t('llm.noResponse')}
          </Text>
        ) : (
          <JsonPanel
            title={t('llm.responseOf', { prompt: `${call.promptId} v${call.promptVersion}` })}
            value={call.responseJson}
          />
        )}
      </Stack>
    </Box>
  );
}
