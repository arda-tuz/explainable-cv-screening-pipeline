import { Anchor, Box, Button, Group, List, Progress, Stack, Text, Title } from '@mantine/core';
import { type CSSProperties, useEffect, useRef, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Link } from 'react-router';
import { ApiError } from '@/api/http';
import { notify, problemMessage } from '@/app/problem';
import { isActiveJob, useJobPolling } from '@/app/useJobPolling';
import { JobStatusBadge } from './JobStatusBadge';
import { LoadingState } from './LoadingState';

export interface JobProgressPanelProps {
  postingId: number;
  jobId: string;
  onDismiss(): void;
}

/** Progress of a screening or re-scoring job from the server counters (16.12.4 rule 5); polled every 1.5 s. */
export function JobProgressPanel({ postingId, jobId, onDismiss }: JobProgressPanelProps) {
  const { t } = useTranslation();
  const { data: job, error } = useJobPolling(postingId, jobId);
  const [announcement, setAnnouncement] = useState('');
  const announced = useRef<string>('');

  // 16.8.3 rule 3: an unknown job (404 ERR-JOB-NOT-FOUND) is reported once and the panel goes away.
  // biome-ignore lint/correctness/useExhaustiveDependencies: react to a new error only
  useEffect(() => {
    if (error instanceof ApiError && error.status === 404) {
      notify('info', t('jobs.unknownJob'), problemMessage(error));
      onDismiss();
    }
  }, [error]);

  // Announce only when completedItems changes or the job ends, never per stage (rule 5).
  useEffect(() => {
    if (job === undefined) return;
    const key = `${job.completedItems}:${isActiveJob(job.status)}`;
    if (key !== announced.current) {
      announced.current = key;
      setAnnouncement(t('jobs.done', { completed: job.completedItems, total: job.totalItems }));
    }
  }, [job, t]);

  if (job === undefined) {
    return (
      <Box className="ecsp-job" data-testid="job-progress">
        <LoadingState variant="text" rows={2} />
      </Box>
    );
  }
  const active = isActiveJob(job.status);
  const rescore = job.type === 'RESCORING';
  const title = active
    ? t(rescore ? 'jobs.rescoringInProgress' : 'jobs.screeningInProgress')
    : t(rescore ? 'jobs.finishedRescoring' : 'jobs.finishedScreening');

  return (
    <Box
      component="section"
      aria-labelledby="job-title"
      className={active ? 'ecsp-job ecsp-band' : 'ecsp-job'}
      data-testid="job-progress"
      data-job-status={job.status}
    >
      <Stack gap="sm">
        <Group justify="space-between" wrap="wrap">
          <Title order={3} id="job-title">
            {title}
          </Title>
          <JobStatusBadge status={job.status} />
        </Group>
        {/* The ARIA of the bar sits on the section (role progressbar); the root has no role to carry it. */}
        <Progress.Root size={8} transitionDuration={400}>
          <Progress.Section
            value={job.progressPercent}
            withAria={false}
            role="progressbar"
            aria-label={t('jobs.progressLabel')}
            aria-valuemin={0}
            aria-valuemax={100}
            aria-valuenow={job.progressPercent}
            aria-valuetext={t('jobs.done', {
              completed: job.completedItems,
              total: job.totalItems,
            })}
          />
        </Progress.Root>
        <Text size="sm" className="ecsp-tabular">
          {t('jobs.done', { completed: job.completedItems, total: job.totalItems })}
        </Text>
        {job.current !== null && (
          <Group gap="md" wrap="wrap" align="center">
            <Text size="sm">
              {t('jobs.now', {
                id: job.current.displayId,
                stage: t(`stage.${job.current.stage}`),
                number: job.current.stageNumber,
                count: job.current.stageCount,
              })}
            </Text>
            {/* One tick per stage of the pipeline, filled up to the stage the server names. */}
            <span
              className="ecsp-stage-ticks"
              aria-hidden="true"
              style={
                {
                  '--ecsp-ticks': job.current.stageCount,
                  '--ecsp-ticks-done': job.current.stageNumber,
                } as CSSProperties
              }
            />
          </Group>
        )}
        <Text size="sm" className="ecsp-tabular">
          {t('jobs.finishedCounts', {
            succeeded: job.succeededItems,
            failed: job.failedItems,
            skipped: job.skippedItems,
          })}
        </Text>
        {job.failures.length > 0 && (
          <List size="sm" spacing={4}>
            {job.failures.map((failure) => (
              <List.Item key={failure.applicationId}>
                <Anchor
                  component={Link}
                  to={`/applications/${failure.applicationId}`}
                  underline="always"
                >
                  {failure.displayId}
                </Anchor>{' '}
                {failure.message}
              </List.Item>
            ))}
          </List>
        )}
        {!active && (
          <Group>
            <Button variant="default" onClick={onDismiss}>
              {t('jobs.dismiss')}
            </Button>
          </Group>
        )}
      </Stack>
      <span className="ecsp-visually-hidden" aria-live="polite">
        {announcement}
      </span>
    </Box>
  );
}
