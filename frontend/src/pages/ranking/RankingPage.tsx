import { Button, Stack, Text } from '@mantine/core';
import { useQueryClient } from '@tanstack/react-query';
import { useEffect, useRef, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useParams, useSearchParams } from 'react-router';
import {
  exportRankingMarkdown,
  useGetPosting,
  useGetRanking,
  useStartScreening,
} from '@/api/generated/client/ecsp';
import { downloadText } from '@/app/download';
import { invalidatePosting } from '@/app/invalidate';
import { notifyError } from '@/app/problem';
import { parseRouteId } from '@/app/routeIds';
import { EmptyState } from '@/components/EmptyState';
import { ErrorState } from '@/components/ErrorState';
import { JobProgressPanel } from '@/components/JobProgressPanel';
import { LoadingState } from '@/components/LoadingState';
import { MarkdownPreviewDrawer } from '@/components/MarkdownPreviewDrawer';
import { PageHeader } from '@/components/PageHeader';
import { ReviewDrawer } from '@/components/ReviewDrawer';
import { useDocumentTitle } from '@/components/RouteFocus';
import { RankingSummary } from './RankingSummary';
import { RankingTable } from './RankingTable';

const EXPORT_CACHE_MS = 60_000;

/** Ranked candidates, screening and job progress, Markdown export (16.12.4, UC-02). */
export function Component() {
  const { t } = useTranslation();
  const qc = useQueryClient();
  const [params, setParams] = useSearchParams();
  const postingId = parseRouteId(useParams().postingId) ?? 0;
  const posting = useGetPosting(postingId);
  const ranking = useGetRanking(postingId);
  const screening = useStartScreening();
  const [screeningId, setScreeningId] = useState<number | null>(null);
  const [preview, setPreview] = useState(false);
  const [exported, setExported] = useState<{ text: string; at: number } | null>(null);
  const [exporting, setExporting] = useState(false);
  const headingRef = useRef<HTMLDivElement>(null);
  const jobId = params.get('job');
  const reviewId = parseRouteId(params.get('review') ?? undefined);

  useDocumentTitle(
    posting.data === undefined
      ? null
      : t('pages.ranking.documentTitle', { title: posting.data.title }),
  );

  // 16.8.3 rule 2: a reload resumes polling through the server's activeJobId.
  const activeJobId = ranking.data?.activeJobId ?? null;
  useEffect(() => {
    if (activeJobId !== null && jobId === null) {
      setParams(
        (p) => {
          p.set('job', activeJobId);
          return p;
        },
        { replace: true },
      );
    }
  }, [activeJobId, jobId, setParams]);

  const setParam = (key: string, value: string | null) =>
    setParams(
      (p) => {
        if (value === null) p.delete(key);
        else p.set(key, value);
        return p;
      },
      { replace: value === null },
    );

  const screen = async (applicationIds: number[] | null) => {
    setScreeningId(applicationIds?.[0] ?? null);
    try {
      const job = await screening.mutateAsync({ postingId, data: { applicationIds } });
      await invalidatePosting(qc, postingId);
      setParam('job', job.jobId);
    } catch {
      // the MutationCache shows the problem (16.9)
    } finally {
      setScreeningId(null);
    }
  };

  const fetchExport = async (): Promise<string | null> => {
    if (exported !== null && Date.now() - exported.at < EXPORT_CACHE_MS) return exported.text;
    setExporting(true);
    try {
      const text = await exportRankingMarkdown(postingId);
      setExported({ text, at: Date.now() });
      return text;
    } catch (error) {
      notifyError(error);
      return null;
    } finally {
      setExporting(false);
    }
  };
  const fileName = `ecsp-ranking-posting-${postingId}.md`;
  const download = async () => {
    const text = await fetchExport();
    if (text !== null) downloadText(text, fileName);
  };

  const data = ranking.data;
  const pending = data?.counts.pending ?? 0;
  const nothingScored = (data?.counts.scored ?? 0) === 0;

  return (
    <Stack gap="xl">
      <div ref={headingRef}>
        <PageHeader
          title={t('pages.ranking.title')}
          level={2}
          actions={
            data !== undefined &&
            data.rows.length > 0 && (
              <>
                <Button
                  variant="subtle"
                  disabled={nothingScored}
                  onClick={() => {
                    setPreview(true);
                    void fetchExport();
                  }}
                >
                  {t('pages.ranking.previewExport')}
                </Button>
                <Button
                  variant="default"
                  onClick={() => void download()}
                  loading={exporting}
                  disabled={nothingScored}
                >
                  {t('pages.ranking.export')}
                </Button>
                {pending > 0 && (
                  <Button
                    onClick={() => void screen(null)}
                    loading={screening.isPending && screeningId === null}
                    disabled={activeJobId !== null}
                  >
                    {t('pages.ranking.screenAll', { count: pending })}
                  </Button>
                )}
              </>
            )
          }
          description={data === undefined ? undefined : <RankingSummary ranking={data} />}
        />
        {data !== undefined && data.rows.length > 0 && (
          <Stack gap={4}>
            {pending > 0 && activeJobId !== null && (
              <Text size="sm" c="dimmed">
                {t('pages.settings.rescore.jobRunning')}
              </Text>
            )}
            {nothingScored && (
              <Text size="sm" c="dimmed">
                {t('pages.ranking.nothingScored')}
              </Text>
            )}
          </Stack>
        )}
      </div>

      {jobId !== null && (
        <JobProgressPanel
          postingId={postingId}
          jobId={jobId}
          onDismiss={() => {
            setParam('job', null);
            headingRef.current?.querySelector<HTMLElement>('[data-route-heading]')?.focus();
          }}
        />
      )}

      {ranking.isPending && <LoadingState variant="table" rows={6} />}
      {ranking.isError && (
        <ErrorState error={ranking.error} onRetry={() => void ranking.refetch()} />
      )}
      {data !== undefined && data.rows.length === 0 && (
        <EmptyState
          title={t('pages.ranking.empty.title')}
          text={t('pages.ranking.empty.text')}
          action={{ label: t('app.posting.upload'), to: `/postings/${postingId}/upload` }}
        />
      )}
      {data !== undefined && data.rows.length > 0 && (
        <RankingTable
          postingTitle={data.postingTitle}
          rows={data.rows}
          pendingApplicationId={screeningId}
          onReview={(id) => setParam('review', String(id))}
          onScreen={(id) => void screen([id])}
        />
      )}

      <MarkdownPreviewDrawer
        opened={preview}
        title={t('pages.ranking.previewTitle')}
        markdown={exported?.text ?? null}
        loading={exporting}
        onClose={() => setPreview(false)}
        onDownload={() => void download()}
      />
      <ReviewDrawer applicationId={reviewId} onClose={() => setParam('review', null)} />
    </Stack>
  );
}
