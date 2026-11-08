import {
  Alert,
  Anchor,
  Box,
  Breadcrumbs,
  Button,
  Group,
  List,
  Stack,
  Text,
  Title,
} from '@mantine/core';
import { IconAlertTriangle, IconInfoCircle } from '@tabler/icons-react';
import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Link } from 'react-router';
import { exportExplanationMarkdown } from '@/api/generated/client/ecsp';
import type { ExplanationReport } from '@/api/generated/client/model';
import { downloadText } from '@/app/download';
import { formatDateTime, formatUsd } from '@/app/format';
import { notifyError } from '@/app/problem';
import { InfoList } from '@/components/InfoList';
import { ScoreRing } from '@/components/ScoreRing';
import { StatusBadge } from '@/components/StatusBadge';

/** Breadcrumbs, h1, the justification line, score and run facts, gaps (16.12.6 header). */
export function ExplanationHeader({ report }: { report: ExplanationReport }) {
  const { t } = useTranslation();
  const [exporting, setExporting] = useState(false);
  const run = report.officialRun;
  const totals = report.totals;

  const exportMarkdown = async () => {
    setExporting(true);
    try {
      const text = await exportExplanationMarkdown(report.applicationId);
      downloadText(text, `ecsp-explanation-${report.displayId}.md`);
    } catch (error) {
      notifyError(error);
    } finally {
      setExporting(false);
    }
  };

  const facts = [
    ...(run === null
      ? []
      : [
          { label: t('explanation.strategy'), value: run.strategyLabel },
          { label: t('explanation.run'), value: `${t(`runKind.${run.kind}`)} #${run.runNumber}` },
          ...(run.finishedAt === null
            ? []
            : [{ label: t('explanation.finished'), value: formatDateTime(run.finishedAt) }]),
        ]),
    ...(totals.models.length === 0
      ? []
      : [{ label: t('explanation.models'), value: totals.models.join(', ') }]),
    {
      label: t('explanation.llmTotals'),
      value: t('explanation.llmTotalsValue', {
        calls: totals.calls,
        cached: totals.cachedCalls,
        cost: formatUsd(totals.costUsd),
      }),
    },
  ];

  return (
    <Stack gap="lg">
      <Breadcrumbs separator="/" aria-label={t('app.posting.breadcrumb')} component="nav">
        <Anchor component={Link} to="/postings" size="sm">
          {t('nav.postings')}
        </Anchor>
        <Anchor component={Link} to={`/postings/${report.postingId}/ranking`} size="sm">
          {report.postingTitle}
        </Anchor>
        <Text size="sm" aria-current="page">
          {report.displayId}
        </Text>
      </Breadcrumbs>

      <Group justify="space-between" align="flex-start" wrap="wrap" gap="md">
        <Group gap="md" align="center" wrap="wrap">
          <Title order={1} data-route-heading tabIndex={-1}>
            {t('explanation.title', { id: report.displayId })}
          </Title>
          <StatusBadge status={report.status} withHint={report.score === null} />
        </Group>
        <Button variant="default" onClick={() => void exportMarkdown()} loading={exporting}>
          {t('pages.ranking.export')}
        </Button>
      </Group>

      <Box
        py="lg"
        style={{
          display: 'grid',
          gridTemplateColumns: 'minmax(0, 1fr) auto',
          gap: 'var(--mantine-spacing-xl)',
          borderBottom: '1px solid var(--ecsp-border-subtle)',
        }}
      >
        <Stack gap="md">
          {report.justification !== null && (
            <Text
              component="p"
              m={0}
              ff="var(--ecsp-font-reading)"
              fw={500}
              style={{
                fontSize: 'clamp(1.35rem, 2.2vw, 1.85rem)',
                lineHeight: 1.35,
                maxWidth: '34ch',
              }}
            >
              {report.justification.summary}
            </Text>
          )}
          <InfoList items={facts} />
        </Stack>
        <ScoreRing value={report.score?.value ?? null} />
      </Box>

      {report.score === null && (
        <Alert
          color="gray"
          variant="light"
          role="note"
          icon={<IconInfoCircle aria-hidden="true" />}
        >
          {t('explanation.notScored')}
        </Alert>
      )}
      {report.gaps.length > 0 && (
        <Alert
          color="orange"
          variant="light"
          role="alert"
          icon={<IconAlertTriangle aria-hidden="true" />}
          title={t('explanation.gapsTitle')}
        >
          <Stack gap="xs">
            <Text size="sm">{t('explanation.gapsRepair')}</Text>
            <List size="sm" spacing={4}>
              {report.gaps.map((gap) => (
                <List.Item key={`${gap.stage}-${gap.subject}`}>
                  {t('explanation.gapLine', {
                    stage: t(`stage.${gap.stage}`),
                    subject: t(`gapSubject.${gap.subject}`),
                    message: gap.message,
                    code: gap.errorCode,
                  })}
                </List.Item>
              ))}
            </List>
          </Stack>
        </Alert>
      )}
    </Stack>
  );
}
