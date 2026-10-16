import type { QueryClient } from '@tanstack/react-query';
import {
  getGetApplicationQueryKey,
  getGetExplanationQueryKey,
  getGetPostingQueryKey,
  getGetRankingQueryKey,
  getGetSystemInfoQueryKey,
  getListApplicationsQueryKey,
  getListPostingsQueryKey,
} from '@/api/generated/client/ecsp';

/** Invalidation helpers of the matrix in 16.8.2; keys are the Orval-generated ones only. */
export const invalidatePosting = (qc: QueryClient, postingId: number) =>
  Promise.all([
    qc.invalidateQueries({ queryKey: getListPostingsQueryKey() }),
    qc.invalidateQueries({ queryKey: getGetPostingQueryKey(postingId) }),
    qc.invalidateQueries({ queryKey: getGetRankingQueryKey(postingId) }),
    qc.invalidateQueries({ queryKey: getListApplicationsQueryKey(postingId) }), // prefix match covers ?status=
  ]);

export const invalidateApplication = (qc: QueryClient, applicationId: number) =>
  Promise.all([
    qc.invalidateQueries({ queryKey: getGetApplicationQueryKey(applicationId) }),
    qc.invalidateQueries({ queryKey: getGetExplanationQueryKey(applicationId) }),
  ]);

export const invalidateAllApplications = (qc: QueryClient) =>
  qc.invalidateQueries({
    predicate: (q) =>
      typeof q.queryKey[0] === 'string' && q.queryKey[0].startsWith('/api/applications/'),
  });

export const invalidateSystemInfo = (qc: QueryClient) =>
  qc.invalidateQueries({ queryKey: getGetSystemInfoQueryKey() });
