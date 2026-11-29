import { ActionIcon, Badge, Group, Popover, Skeleton, Stack, Table, Text } from '@mantine/core';
import { IconInfoCircle } from '@tabler/icons-react';
import { useTranslation } from 'react-i18next';
import { useGetSystemInfo } from '@/api/generated/client/ecsp';
import type { SystemInfoView } from '@/api/generated/client/model';
import { formatNumber, formatUsd } from '@/app/format';
import { InfoList } from './InfoList';

/** System facts shared by the header and the NER banner: refetched every 30 s (16.8.2). */
export function useSystemInfo() {
  return useGetSystemInfo({ query: { staleTime: 30_000, refetchInterval: 30_000 } });
}

function SystemDetails({ info }: { info: SystemInfoView }) {
  const { t } = useTranslation();
  const availability = (available: boolean, no: string) =>
    available ? t('header.system.available') : no;
  return (
    <Stack gap="sm" maw={420}>
      <Text size="sm">
        {t('header.system.modelLine', { model: info.model, transport: info.llmTransport })}
      </Text>
      <Table.ScrollContainer minWidth={320}>
        <Table withTableBorder>
          <Table.Caption className="ecsp-visually-hidden">
            {t('header.system.stagesCaption')}
          </Table.Caption>
          <Table.Thead>
            <Table.Tr>
              <Table.Th scope="col">{t('header.system.stage')}</Table.Th>
              <Table.Th scope="col">{t('header.system.prompt')}</Table.Th>
              <Table.Th scope="col">{t('header.system.effort')}</Table.Th>
              <Table.Th scope="col" ta="right">
                {t('header.system.maxTokens')}
              </Table.Th>
            </Table.Tr>
          </Table.Thead>
          <Table.Tbody>
            {info.stages.map((stage) => (
              <Table.Tr key={stage.stage}>
                <Table.Td>{t(`stage.${stage.stage}`)}</Table.Td>
                <Table.Td ff="monospace" fz="0.8125rem">
                  {`${stage.promptId} v${stage.promptVersion}`}
                </Table.Td>
                <Table.Td>{stage.effort}</Table.Td>
                <Table.Td ta="right">{formatNumber(stage.maxTokens)}</Table.Td>
              </Table.Tr>
            ))}
          </Table.Tbody>
        </Table>
      </Table.ScrollContainer>
      <InfoList
        items={[
          {
            label: t('header.system.ocr'),
            value: availability(info.ocrAvailable, t('header.system.notAvailable')),
          },
          {
            label: t('header.system.ner'),
            value: availability(info.nerAvailable, t('header.system.unavailable')),
          },
          {
            label: t('header.system.llm'),
            value: availability(info.llmAvailable, t('header.system.unavailable')),
          },
          { label: t('header.system.appVersion'), value: info.appVersion },
        ]}
      />
    </Stack>
  );
}

/** "System information" button and popover (16.10.2). */
export function SystemInfoButton() {
  const { t } = useTranslation();
  const { data } = useSystemInfo();
  return (
    <Popover position="bottom-end" shadow="md" withArrow width={440}>
      <Popover.Target>
        <ActionIcon aria-label={t('header.systemInfo')} disabled={data === undefined}>
          <IconInfoCircle size={18} aria-hidden="true" />
        </ActionIcon>
      </Popover.Target>
      <Popover.Dropdown>{data !== undefined && <SystemDetails info={data} />}</Popover.Dropdown>
    </Popover>
  );
}

/** Provider badge, model, availability and cost in the header (16.10.2); read-only, never a selector. */
export function SystemInfoBar() {
  const { t } = useTranslation();
  const { data, isPending, isError } = useSystemInfo();
  if (isPending) return <Skeleton width={220} height={20} />;
  if (isError) {
    return (
      <Text size="sm" c="dimmed">
        {t('header.systemInfoUnavailable')}
      </Text>
    );
  }
  const fake = data.provider !== 'anthropic';
  return (
    <Group gap="sm" wrap="nowrap">
      <Badge className="ecsp-status-badge" data-family={fake ? 'warning' : 'neutral'}>
        {fake ? t('header.providerFake') : t('header.providerAnthropic')}
      </Badge>
      <Text size="sm" c="dimmed" visibleFrom="md">
        {data.model}
      </Text>
      {!data.llmAvailable && (
        <Badge className="ecsp-status-badge" data-family="alert">
          {t('header.llmUnavailable')}
        </Badge>
      )}
      <Text size="sm" className="ecsp-tabular" style={{ whiteSpace: 'nowrap' }}>
        {data.budgetLimitUsd == null
          ? t('header.costNoLimit', { total: formatUsd(data.totalCostUsd) })
          : t('header.cost', {
              total: formatUsd(data.totalCostUsd),
              limit: formatUsd(data.budgetLimitUsd),
            })}
      </Text>
    </Group>
  );
}
