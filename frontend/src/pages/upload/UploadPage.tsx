import { Alert, Anchor, Box, Button, Group, Stack, Text, Title } from '@mantine/core';
import { Dropzone, type FileRejection } from '@mantine/dropzone';
import { IconAlertCircle, IconUpload } from '@tabler/icons-react';
import { useQueryClient } from '@tanstack/react-query';
import { useRef, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Link, useNavigate, useParams, useSearchParams } from 'react-router';
import { useGetPosting, useStartScreening } from '@/api/generated/client/ecsp';
import type { ApplicationView } from '@/api/generated/client/model';
import { ApiError } from '@/api/http';
import { importApplicationsNeutral, UPLOAD_ACCEPT } from '@/api/upload';
import { formatBytes } from '@/app/format';
import { invalidatePosting } from '@/app/invalidate';
import { UPLOAD_MAX_REQUEST_BYTES } from '@/app/limits';
import { notifyError, problemMessage } from '@/app/problem';
import { parseRouteId } from '@/app/routeIds';
import { PageHeader } from '@/components/PageHeader';
import { ReviewDrawer } from '@/components/ReviewDrawer';
import { useDocumentTitle } from '@/components/RouteFocus';
import { useSystemInfo } from '@/components/SystemInfoBar';
import { PendingReviewList } from './PendingReviewList';
import { type QueuedFile, UploadQueueTable } from './UploadQueueTable';

const DEFAULT_MAX_FILE_BYTES = 10485760; // ecsp.upload.max-file-bytes default while system info loads
const DEFAULT_MAX_FILES = 60; // SystemInfoView.maxFilesPerUpload fallback (16.0 P8)
const UPLOAD_ERRORS = new Set([
  'ERR-UPLOAD-NO-FILES',
  'ERR-UPLOAD-TOO-MANY-FILES',
  'ERR-UPLOAD-MALFORMED',
  'ERR-UPLOAD-REQUEST-TOO-LARGE',
]);

let nextLocalId = 0;
const localId = () => {
  nextLocalId += 1;
  return `q${nextLocalId}`;
};

/** The files of the input change or drop event, in the order the user chose them. */
function pickedFiles(event: unknown): File[] {
  const e = event as { target?: unknown; dataTransfer?: DataTransfer | null } | undefined;
  if (e?.target instanceof HTMLInputElement && e.target.files !== null)
    return Array.from(e.target.files);
  if (e?.dataTransfer) return Array.from(e.dataTransfer.files);
  return [];
}

function sameFile(a: File, b: File): boolean {
  return a === b || (a.name === b.name && a.size === b.size && a.lastModified === b.lastModified);
}

/** Upload CVs, see the per-file result and review flagged applications (16.12.3, UC-01). */
export function Component() {
  const { t } = useTranslation();
  const qc = useQueryClient();
  const navigate = useNavigate();
  const [params, setParams] = useSearchParams();
  const postingId = parseRouteId(useParams().postingId) ?? 0;
  const posting = useGetPosting(postingId);
  const system = useSystemInfo().data;
  const screening = useStartScreening();
  const openRef = useRef<() => void>(null);
  const [queue, setQueue] = useState<QueuedFile[]>([]);
  const [importing, setImporting] = useState(false);
  const [requestError, setRequestError] = useState<unknown>(null);
  const [liveLine, setLiveLine] = useState('');

  useDocumentTitle(
    posting.data === undefined
      ? null
      : t('pages.upload.documentTitle', { title: posting.data.title }),
  );

  const maxFileBytes = system?.uploadMaxFileBytes ?? DEFAULT_MAX_FILE_BYTES;
  const maxFiles = system?.maxFilesPerUpload ?? DEFAULT_MAX_FILES;
  const sendable = queue.filter((row) => row.clientRejection === null && row.result === null);
  const sendableBytes = sendable.reduce((sum, row) => sum + row.file.size, 0);
  const overLimit = sendable.length > maxFiles || sendableBytes > UPLOAD_MAX_REQUEST_BYTES;
  const reviewId = parseRouteId(params.get('review') ?? undefined);

  // react-dropzone reports the rejected files before the accepted ones, so the rows are put back into the
  // order in which the user picked or dropped the files (the n-th row is the n-th file, 16.12.3.2).
  const add = (files: File[], rejections: FileRejection[], event?: unknown) => {
    const picked = pickedFiles(event);
    const rows: QueuedFile[] = [
      ...files.map((file) => ({ localId: localId(), file, clientRejection: null, result: null })),
      ...rejections.map(({ file, errors }) => ({
        localId: localId(),
        file,
        clientRejection: errors.some((e) => e.code === 'file-too-large')
          ? t('pages.upload.tooLarge', { size: formatBytes(maxFileBytes) })
          : t('pages.upload.wrongType'),
        result: null,
      })),
    ];
    const ordered: QueuedFile[] = [];
    for (const file of picked) {
      const i = rows.findIndex((row) => sameFile(row.file, file));
      if (i >= 0) ordered.push(...rows.splice(i, 1));
    }
    setQueue((queued) => [...queued, ...ordered, ...rows]);
  };

  const openReview = (applicationId: number) =>
    setParams((p) => {
      p.set('review', String(applicationId));
      return p;
    });
  const closeReview = () =>
    setParams(
      (p) => {
        p.delete('review');
        return p;
      },
      { replace: true },
    );
  const reviewed = (view: ApplicationView) =>
    setQueue((rows) =>
      rows.map((row) =>
        row.result?.applicationId === view.id
          ? {
              ...row,
              result: {
                ...row.result,
                status: view.status,
                reviewReasons: view.reviewReasons,
                allowedActions: view.allowedActions,
              },
            }
          : row,
      ),
    );

  const runImport = async () => {
    const sent = sendable;
    setRequestError(null);
    setImporting(true);
    setLiveLine(t('pages.upload.importing', { count: sent.length }));
    try {
      const result = await importApplicationsNeutral(
        postingId,
        sent.map((row) => row.file),
      );
      const byLocalId = new Map(
        result.items.map((item) => [sent[item.index]?.localId, item] as const),
      );
      setQueue((rows) =>
        rows.map((row) => {
          const item = byLocalId.get(row.localId);
          return item === undefined ? row : { ...row, result: item };
        }),
      );
      setLiveLine(
        t('pages.upload.imported', {
          created: result.createdCount,
          rejected: result.rejectedCount,
        }),
      );
      await invalidatePosting(qc, postingId);
    } catch (error) {
      setLiveLine('');
      if (
        error instanceof ApiError &&
        (UPLOAD_ERRORS.has(error.errorCode ?? '') || error.status === 413)
      ) {
        setRequestError(error);
      } else {
        notifyError(error);
      }
    } finally {
      setImporting(false);
    }
  };

  const screenAll = async () => {
    try {
      const job = await screening.mutateAsync({ postingId, data: { applicationIds: null } });
      await invalidatePosting(qc, postingId);
      void navigate(`/postings/${postingId}/ranking?job=${job.jobId}`);
    } catch {
      // the MutationCache shows the problem (16.9)
    }
  };

  const pending = posting.data?.pendingCount ?? 0;

  return (
    <Stack gap="xl">
      <PageHeader title={t('pages.upload.title')} level={2} />

      <Dropzone
        onDropAny={add}
        onDrop={() => {}} // rows are added by onDropAny, which sees accepted and rejected files together
        maxSize={maxFileBytes}
        multiple
        activateOnClick={false}
        openRef={openRef}
        disabled={importing}
        accept={{
          'application/pdf': ['.pdf'],
          'application/vnd.openxmlformats-officedocument.wordprocessingml.document': ['.docx'],
          'application/vnd.oasis.opendocument.text': ['.odt'],
        }}
        inputProps={
          { 'data-testid': 'upload-input', accept: UPLOAD_ACCEPT } as Record<string, string>
        }
        aria-label={t('pages.upload.dropzoneLabel')}
        radius={0}
        bg="var(--ecsp-bg-panel)"
        p="xl"
      >
        <Group justify="space-between" wrap="wrap" gap="lg" style={{ pointerEvents: 'none' }}>
          <Group gap="md" wrap="nowrap" align="flex-start">
            <IconUpload size={28} aria-hidden="true" />
            <Stack gap={4}>
              <Text fw={600}>{t('pages.upload.dropHere')}</Text>
              <Text size="sm" c="dimmed">
                {t('help.uploadFormats')}
              </Text>
              <Text size="sm" c="dimmed" className="ecsp-tabular">
                {t('pages.upload.limits', {
                  size: formatBytes(maxFileBytes),
                  pages: system?.uploadMaxPages ?? 10,
                  files: maxFiles,
                })}
              </Text>
            </Stack>
          </Group>
          <Button
            variant="default"
            onClick={() => openRef.current?.()}
            disabled={importing}
            style={{ pointerEvents: 'all' }}
          >
            {t('pages.upload.browse')}
          </Button>
        </Group>
      </Dropzone>
      <Text size="sm" c="dimmed">
        {t('pages.upload.namesStayLocal')}
      </Text>

      {requestError !== null && (
        <Alert color="red" role="alert" icon={<IconAlertCircle aria-hidden="true" />}>
          {problemMessage(requestError)}
        </Alert>
      )}

      {/* always rendered, so "Import 0 files" stays visible and disabled after "Clear list" (16.12.3.2, E2E-97) */}
      <Stack gap="sm">
        <Group justify="space-between" wrap="wrap">
          <Title order={3}>{t('pages.upload.files', { count: queue.length })}</Title>
          <Group gap="sm">
            <Button
              variant="default"
              onClick={() => setQueue([])}
              disabled={importing || queue.length === 0}
            >
              {t('pages.upload.clear')}
            </Button>
            <Button
              onClick={() => void runImport()}
              loading={importing}
              disabled={sendable.length === 0 || overLimit}
            >
              {t('pages.upload.import', { count: sendable.length })}
            </Button>
          </Group>
        </Group>
        {overLimit && (
          <Text size="sm" c="var(--ecsp-danger-text)">
            {t('pages.upload.overLimit', { files: maxFiles })}
          </Text>
        )}
        {queue.length > 0 && (
          <UploadQueueTable rows={queue} importing={importing} onReview={openReview} />
        )}
      </Stack>
      <Text size="sm" role="status" aria-live="polite">
        {liveLine}
      </Text>

      <Box pt="lg" style={{ borderTop: '1px solid var(--ecsp-border-subtle)' }}>
        <PendingReviewList postingId={postingId} onReview={openReview} />
      </Box>

      <Group
        justify="flex-end"
        gap="md"
        pt="md"
        style={{ borderTop: '1px solid var(--ecsp-border-subtle)' }}
      >
        <Anchor component={Link} to={`/postings/${postingId}/ranking`}>
          {t('pages.upload.goToRanking')}
        </Anchor>
        {pending > 0 && (
          <Button onClick={() => void screenAll()} loading={screening.isPending}>
            {t('pages.ranking.screenAll', { count: pending })}
          </Button>
        )}
      </Group>

      <ReviewDrawer applicationId={reviewId} onClose={closeReview} onReviewed={reviewed} />
    </Stack>
  );
}
