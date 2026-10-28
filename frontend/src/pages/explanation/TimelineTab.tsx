import { Box, Group, Stack, Text, Title } from '@mantine/core';
import { useTranslation } from 'react-i18next';
import type { ExplanationReport } from '@/api/generated/client/model';
import { formatDateTime } from '@/app/format';
import { SnapshotView } from './SnapshotView';
import { StageCard } from './StageCard';

/** The six stages in server order, then the final snapshot (16.12.6 Tab 1, FR-04.1, FR-04.2). */
export function TimelineTab({ report }: { report: ExplanationReport }) {
  const { t } = useTranslation();
  return (
    <Stack gap="lg" maw="72rem">
      <Group justify="space-between" wrap="wrap" align="baseline">
        <Title order={2}>{t('explanation.tabs.timeline')}</Title>
        <Group gap="lg" aria-hidden="true">
          <Text size="sm" c="dimmed">
            {t('timeline.legendRun')}
          </Text>
          <Text size="sm" c="dimmed">
            {t('timeline.legendKept')}
          </Text>
        </Group>
      </Group>
      <Box component="ol" m={0} p={0} style={{ listStyle: 'none' }}>
        {report.stages.map((stage, i) => (
          <StageCard
            key={stage.stage}
            stage={stage}
            last={i === report.stages.length - 1 && report.finalSnapshot === null}
          />
        ))}
      </Box>
      {report.finalSnapshot !== null && (
        <Stack gap="xs" pl="calc(2rem + var(--mantine-spacing-md))">
          <Group gap="sm">
            <Title order={3} fz="h4">
              {t('stage.COMPLETED')}
            </Title>
            <Text size="sm" c="dimmed">
              {formatDateTime(report.finalSnapshot.createdAt)}
            </Text>
          </Group>
          <SnapshotView snapshot={report.finalSnapshot} label={t('stage.COMPLETED')} />
        </Stack>
      )}
    </Stack>
  );
}
