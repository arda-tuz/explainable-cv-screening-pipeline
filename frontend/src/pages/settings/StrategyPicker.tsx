import { Badge, Group, Radio, Stack, Text } from '@mantine/core';
import { IconAlertTriangle } from '@tabler/icons-react';
import { useTranslation } from 'react-i18next';
import type { StrategyDescriptor } from '@/api/generated/client/model';

export interface StrategyPickerProps {
  strategies: StrategyDescriptor[];
  value: string;
  error?: string | null;
  onChange(name: string): void;
}

/**
 * "Scoring strategy" radio group, one card per descriptor in registry order (16.12.5 rule 2). An unavailable strategy
 * stays selectable (the setting only affects future screenings) and shows the server's reason.
 */
export function StrategyPicker({ strategies, value, error, onChange }: StrategyPickerProps) {
  const { t } = useTranslation();
  return (
    <Radio.Group
      label={t('pages.settings.strategyGroup')}
      value={value}
      onChange={onChange}
      error={error ?? undefined}
    >
      <Stack gap={0} mt="sm" style={{ borderBottom: '1px solid var(--ecsp-border-subtle)' }}>
        {strategies.map((strategy) => {
          const descriptionId = `strategy-${strategy.name}-description`;
          const selected = strategy.name === value;
          return (
            <Radio.Card
              key={strategy.name}
              value={strategy.name}
              aria-label={strategy.label}
              aria-describedby={descriptionId}
              p="md"
              radius={0}
              withBorder={false}
              style={{
                borderTop: '1px solid var(--ecsp-border-subtle)',
                background: selected ? 'var(--ecsp-bg-panel)' : 'transparent',
                boxShadow: selected ? 'inset 3px 0 0 var(--mantine-primary-color-filled)' : 'none',
              }}
            >
              <Group wrap="nowrap" align="flex-start" gap="md">
                <Radio.Indicator mt={2} />
                <Stack gap={4} style={{ minWidth: 0 }}>
                  <Group gap="sm" wrap="wrap">
                    <Text fw={600}>{strategy.label}</Text>
                    <Badge
                      className="ecsp-status-badge"
                      data-family={strategy.requiresLlm ? 'info' : 'neutral'}
                    >
                      {strategy.requiresLlm
                        ? t('pages.settings.usesAi')
                        : t('pages.settings.deterministic')}
                    </Badge>
                  </Group>
                  <Text size="sm" c="dimmed" id={descriptionId}>
                    {strategy.description}
                  </Text>
                  {!strategy.available && strategy.unavailableReason !== null && (
                    <Group gap={6} wrap="nowrap">
                      <IconAlertTriangle
                        size={16}
                        aria-hidden="true"
                        color="var(--ecsp-status-warning-fg)"
                      />
                      <Text size="sm">{strategy.unavailableReason}</Text>
                    </Group>
                  )}
                </Stack>
              </Group>
            </Radio.Card>
          );
        })}
      </Stack>
    </Radio.Group>
  );
}
