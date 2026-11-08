import { useQueryClient } from '@tanstack/react-query';
import { useEffect, useRef } from 'react';
import { getGetRankingQueryKey, useGetJob } from '@/api/generated/client/ecsp';
import type { JobStatus, JobView } from '@/api/generated/client/model';
import i18n from '@/i18n';
import { invalidateAllApplications, invalidatePosting, invalidateSystemInfo } from './invalidate';
import { notify } from './problem';

const ACTIVE: ReadonlySet<JobStatus> = new Set(['QUEUED', 'RUNNING']);

/** P4 of 16.0: the only status test in TypeScript is "still polling?". */
export function isActiveJob(status: JobStatus | undefined): boolean {
  return status !== undefined && ACTIVE.has(status);
}

/** Rule 4 of 16.8.3: one summary notification, coloured by the terminal JobStatus. */
function notifyJobFinished(job: JobView): void {
  const title =
    job.type === 'RESCORING' ? i18n.t('jobs.finishedRescoring') : i18n.t('jobs.finishedScreening');
  const message = i18n.t('jobs.finishedCounts', {
    succeeded: job.succeededItems,
    failed: job.failedItems,
    skipped: job.skippedItems,
  });
  const tone =
    job.status === 'COMPLETED' ? 'success' : job.status === 'FAILED' ? 'error' : 'warning';
  notify(tone, title, message);
}

/** Polls GET /api/jobs/{jobId} every 1.5 s while QUEUED or RUNNING (16.8.3, 15.7 P-2). */
export function useJobPolling(postingId: number, jobId: string | null) {
  const qc = useQueryClient();
  const job = useGetJob(jobId ?? '', {
    query: {
      enabled: jobId !== null,
      staleTime: 0,
      refetchInterval: (q) => (q.state.data && ACTIVE.has(q.state.data.status) ? 1500 : false),
      refetchIntervalInBackground: false, // pause while the tab is hidden
      refetchOnWindowFocus: true, // resume immediately when the tab is visible again
      // retry: default predicate of 16.8.1 (status 0 and >= 500 only), so a 404 ERR-JOB-NOT-FOUND is requested once
    },
  });
  const progressKey = `${job.data?.completedItems ?? -1}:${job.data?.current?.applicationId ?? 0}`;
  // biome-ignore lint/correctness/useExhaustiveDependencies: the progress key alone drives the ranking refresh
  useEffect(() => {
    if (progressKey !== '-1:0') {
      void qc.invalidateQueries({ queryKey: getGetRankingQueryKey(postingId) });
    }
  }, [progressKey]);
  const previous = useRef<JobStatus | undefined>(undefined);
  // biome-ignore lint/correctness/useExhaustiveDependencies: react only to status transitions
  useEffect(() => {
    const now = job.data?.status;
    if (previous.current && ACTIVE.has(previous.current) && now && !ACTIVE.has(now) && job.data) {
      void invalidatePosting(qc, postingId);
      void invalidateAllApplications(qc);
      void invalidateSystemInfo(qc);
      notifyJobFinished(job.data); // only on a transition observed in this tab
    }
    previous.current = now;
  }, [job.data?.status]);
  return job;
}
