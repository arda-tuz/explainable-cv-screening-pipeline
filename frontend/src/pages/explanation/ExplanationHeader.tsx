import { Alert, Anchor, Breadcrumbs, Button, List, Stack, Text, Title } from '@mantine/core';
import { IconAlertTriangle, IconInfoCircle } from '@tabler/icons-react';
import { type CSSProperties, useState } from 'react';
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
import { closedWithoutScore } from '@/components/statusMeta';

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
        <Anchor component={Link} to="/postings" size="sm" viewTransition>
          {t('nav.postings')}
        </Anchor>
        <Anchor
          component={Link}
          to={`/postings/${report.postingId}/ranking`}
          size="sm"
          viewTransition
        >
          {report.postingTitle}
        </Anchor>
        <Text size="sm" aria-current="page">
          {report.displayId}
        </Text>
      </Breadcrumbs>

      <div className="ecsp-candidate-head">
        {/* The candidate has no name here: the bar stands where it would be and carries the application number. */}
        <Title
          order={1}
          data-route-heading
          tabIndex={-1}
          className="ecsp-plate ecsp-plate-display ecsp-draw"
          style={{ viewTransitionName: `plate-${report.applicationId}` }}
        >
          {t('explanation.title', { id: report.displayId })}
        </Title>
        <StatusBadge status={report.status} withHint={report.score === null} />
        <Button variant="default" onClick={() => void exportMarkdown()} loading={exporting}>
          {t('pages.ranking.export')}
        </Button>
      </div>

      <div className="ecsp-lead">
        <Stack gap="xl">
          {report.justification !== null && (
            <Text
              component="p"
              m={0}
              className="ecsp-lead-text ecsp-uncover"
              style={{ '--ecsp-order': 1 } as CSSProperties}
            >
              {report.justification.summary}
            </Text>
          )}
          <InfoList items={facts} />
        </Stack>
        <ScoreRing value={report.score?.value ?? null} />
      </div>

      {report.score === null && (
        <Alert
          color="gray"
          variant="light"
          role="note"
          icon={<IconInfoCircle aria-hidden="true" />}
        >
          {closedWithoutScore(report.status)
            ? t('explanation.neverScored')
            : t('explanation.notScored')}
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
