import { Stack, Tabs, Text } from '@mantine/core';
import { useEffect, useRef } from 'react';
import { useTranslation } from 'react-i18next';
import { useParams, useSearchParams } from 'react-router';
import { useGetExplanation } from '@/api/generated/client/ecsp';
import { ApiError } from '@/api/http';
import { NotFoundView } from '@/app/NotFoundPage';
import { parseRouteId } from '@/app/routeIds';
import { ErrorState } from '@/components/ErrorState';
import { LoadingState } from '@/components/LoadingState';
import { useDocumentTitle } from '@/components/RouteFocus';
import { closedWithoutScore } from '@/components/statusMeta';
import { EvidenceTab } from './EvidenceTab';
import { ExplanationHeader } from './ExplanationHeader';
import { LlmCallsTab } from './LlmCallsTab';
import { ScoreTab } from './ScoreTab';
import { TimelineTab } from './TimelineTab';
import { WhatIfTab } from './WhatIfTab';

const TABS = ['timeline', 'evidence', 'llm', 'score', 'what-if'] as const;
type Tab = (typeof TABS)[number];

/** "Why did this candidate receive this score?" (16.12.6, UC-04): one aggregated read, no LLM call. */
export function Component() {
  const { t } = useTranslation();
  const [params, setParams] = useSearchParams();
  const applicationId = parseRouteId(useParams().applicationId);
  const report = useGetExplanation(applicationId ?? 0, {
    query: { enabled: applicationId !== null, staleTime: 60_000 },
  });
  const data = report.data;
  useDocumentTitle(
    data === undefined ? null : t('explanation.documentTitle', { id: data.displayId }),
  );
  const tabsRef = useRef<HTMLDivElement>(null);
  const shown = data === undefined ? null : (params.get('tab') ?? 'timeline');
  // The row of tabs can be wider than a phone: the chosen tab is brought into view (a deep link to ?tab=what-if).
  useEffect(() => {
    if (shown === null) return;
    const list = tabsRef.current?.querySelector<HTMLElement>('[role="tablist"]');
    const chosen = list?.querySelector<HTMLElement>('[role="tab"][aria-selected="true"]');
    if (list == null || chosen == null) return;
    const left = chosen.offsetLeft;
    const right = left + chosen.offsetWidth;
    if (left < list.scrollLeft) list.scrollLeft = left;
    else if (right > list.scrollLeft + list.clientWidth) list.scrollLeft = right - list.clientWidth;
  }, [shown]);

  if (applicationId === null) return <NotFoundView />;
  if (report.isError) {
    if (report.error instanceof ApiError && report.error.status === 404) {
      return <NotFoundView text={t('app.notFound.application', { id: applicationId })} />;
    }
    return <ErrorState error={report.error} onRetry={() => void report.refetch()} />;
  }
  if (data === undefined) return <LoadingState variant="cards" rows={4} />;

  const requested = params.get('tab');
  const disabled: Record<Tab, boolean> = {
    timeline: false,
    evidence: data.evidence === null,
    llm: false,
    score: data.score === null,
    'what-if': !data.allowedActions.includes('WHAT_IF'),
  };
  const tab: Tab =
    TABS.includes(requested as Tab) && !disabled[requested as Tab]
      ? (requested as Tab)
      : 'timeline';

  return (
    <Stack gap="lg">
      <ExplanationHeader report={data} />
      <Tabs
        ref={tabsRef}
        value={tab}
        keepMounted={false}
        activateTabWithKeyboard
        onChange={(value) =>
          setParams(
            (p) => {
              p.set('tab', value ?? 'timeline');
              return p;
            },
            { replace: true },
          )
        }
      >
        <Tabs.List>
          <Tabs.Tab value="timeline">{t('explanation.tabs.timeline')}</Tabs.Tab>
          <Tabs.Tab value="evidence" disabled={disabled.evidence}>
            {t('explanation.tabs.evidence')}
          </Tabs.Tab>
          <Tabs.Tab value="llm">{t('explanation.tabs.llm')}</Tabs.Tab>
          <Tabs.Tab value="score" disabled={disabled.score}>
            {t('explanation.tabs.score')}
          </Tabs.Tab>
          <Tabs.Tab value="what-if" disabled={disabled['what-if']}>
            {t('explanation.tabs.whatIf')}
          </Tabs.Tab>
        </Tabs.List>
        {(disabled.evidence || disabled.score) && (
          <Text size="sm" c="dimmed" mt="xs">
            {closedWithoutScore(data.status)
              ? t('explanation.onlyScored')
              : t('explanation.afterScoring')}
          </Text>
        )}
        <Tabs.Panel value="timeline" pt="xl">
          <TimelineTab report={data} />
        </Tabs.Panel>
        <Tabs.Panel value="evidence" pt="xl">
          <EvidenceTab report={data} />
        </Tabs.Panel>
        <Tabs.Panel value="llm" pt="xl">
          <LlmCallsTab report={data} />
        </Tabs.Panel>
        <Tabs.Panel value="score" pt="xl">
          <ScoreTab score={data.score} justification={data.justification} />
        </Tabs.Panel>
        <Tabs.Panel value="what-if" pt="xl">
          <WhatIfTab report={data} />
        </Tabs.Panel>
      </Tabs>
    </Stack>
  );
}
