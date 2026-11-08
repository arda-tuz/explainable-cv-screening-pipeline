import { Anchor, Button, Group, Loader, Table, Text } from '@mantine/core';
import { IconCircleX } from '@tabler/icons-react';
import { useTranslation } from 'react-i18next';
import { Link } from 'react-router';
import type { ImportItem } from '@/api/generated/client/model';
import { formatBytes, formatConfidence } from '@/app/format';
import { StatusBadge } from '@/components/StatusBadge';

/** One file of the in-memory queue (16.12.3.2); the file name never leaves the browser (R-FE-6). */
export interface QueuedFile {
  localId: string;
  file: File;
  clientRejection: string | null;
  result: ImportItem | null;
}

export interface UploadQueueTableProps {
  rows: QueuedFile[];
  importing: boolean;
  onReview(applicationId: number): void;
}

function ResultCell({ row, importing }: { row: QueuedFile; importing: boolean }) {
  const { t } = useTranslation();
  if (row.clientRejection !== null) {
    return (
      <Group gap={6} wrap="nowrap">
        <IconCircleX size={16} aria-hidden="true" />
        <Text size="sm">{t('pages.upload.notSent')}</Text>
      </Group>
    );
  }
  if (row.result === null) {
    return importing ? (
      <Group gap={6} wrap="nowrap">
        <Loader size="xs" />
        <Text size="sm">{t('pages.upload.waiting')}</Text>
      </Group>
    ) : (
      <Text size="sm" c="dimmed">
        {t('pages.upload.ready')}
      </Text>
    );
  }
  if (!row.result.created || row.result.status === null) {
    return (
      <Group gap={6} wrap="nowrap">
        <IconCircleX size={16} aria-hidden="true" />
        <Text size="sm">{t('pages.upload.notImported')}</Text>
      </Group>
    );
  }
  return (
    <Group gap="sm" wrap="nowrap">
      <StatusBadge status={row.result.status} size="sm" />
      <Text size="sm" fw={600}>
        {row.result.displayId}
      </Text>
    </Group>
  );
}

function MessageCell({ row }: { row: QueuedFile }) {
  const { t } = useTranslation();
  if (row.clientRejection !== null) return <Text size="sm">{row.clientRejection}</Text>;
  const result = row.result;
  if (result === null) return null;
  if (result.message !== null) return <Text size="sm">{result.message}</Text>;
  if (result.reviewReasons.length > 0) {
    return (
      <Text size="sm">{result.reviewReasons.map((r) => t(`reviewReason.${r}`)).join('; ')}</Text>
    );
  }
  return null;
}

function ActionCell({ row, onReview }: { row: QueuedFile; onReview(id: number): void }) {
  const { t } = useTranslation();
  const result = row.result;
  if (result === null) return null;
  if (!result.created) {
    if (result.errorCode === 'ERR-UPLOAD-DUPLICATE' && result.duplicateOfId !== null) {
      return (
        <Anchor
          component={Link}
          to={`/applications/${result.duplicateOfId}`}
          size="sm"
          aria-description={result.duplicateOfDisplayId ?? undefined}
        >
          {t('pages.upload.viewExisting')}
        </Anchor>
      );
    }
    return null;
  }
  const id = result.applicationId;
  if (id === null) return null;
  return (
    <Group gap="sm" wrap="nowrap">
      {result.allowedActions.includes('REVIEW') && (
        <Button size="xs" onClick={() => onReview(id)}>
          {t('pages.upload.review')}
        </Button>
      )}
      {result.allowedActions.includes('EXPLAIN') && (
        <Anchor component={Link} to={`/applications/${id}`} size="sm">
          {t('pages.upload.viewDetails')}
        </Anchor>
      )}
    </Group>
  );
}

/** The queue and the per-file results in part order (16.12.3.3); results are mapped by ImportItem.index. */
export function UploadQueueTable({ rows, importing, onReview }: UploadQueueTableProps) {
  const { t } = useTranslation();
  return (
    <Table.ScrollContainer minWidth={960}>
      <Table>
        <Table.Caption className="ecsp-visually-hidden">
          {t('pages.upload.queueCaption')}
        </Table.Caption>
        <Table.Thead>
          <Table.Tr>
            <Table.Th scope="col" ta="right">
              #
            </Table.Th>
            <Table.Th scope="col">{t('pages.upload.columns.file')}</Table.Th>
            <Table.Th scope="col" ta="right">
              {t('pages.upload.columns.size')}
            </Table.Th>
            <Table.Th scope="col">{t('pages.upload.columns.result')}</Table.Th>
            <Table.Th scope="col">{t('pages.upload.columns.extraction')}</Table.Th>
            <Table.Th scope="col">{t('pages.upload.columns.message')}</Table.Th>
            <Table.Th scope="col">{t('pages.upload.columns.action')}</Table.Th>
          </Table.Tr>
        </Table.Thead>
        <Table.Tbody>
          {rows.map((row, i) => {
            const result = row.result;
            const extraction =
              result?.extractionMethod == null
                ? '-'
                : result.ocrConfidence === null
                  ? t(`extractionMethod.${result.extractionMethod}`)
                  : `${t(`extractionMethod.${result.extractionMethod}`)}, ${t('review.confidence', { value: formatConfidence(result.ocrConfidence) })}`;
            return (
              <Table.Tr
                key={row.localId}
                data-testid={`upload-row-${i + 1}`}
                data-error-code={
                  result !== null && !result.created ? (result.errorCode ?? undefined) : undefined
                }
              >
                <Table.Td ta="right">{i + 1}</Table.Td>
                <Table.Td style={{ overflowWrap: 'anywhere' }}>{row.file.name}</Table.Td>
                <Table.Td ta="right" style={{ whiteSpace: 'nowrap' }}>
                  {formatBytes(row.file.size)}
                </Table.Td>
                <Table.Td>
                  <ResultCell row={row} importing={importing} />
                </Table.Td>
                <Table.Td>
                  <Text size="sm">{extraction}</Text>
                </Table.Td>
                <Table.Td maw={360}>
                  <MessageCell row={row} />
                </Table.Td>
                <Table.Td>
                  <ActionCell row={row} onReview={onReview} />
                </Table.Td>
              </Table.Tr>
            );
          })}
        </Table.Tbody>
      </Table>
    </Table.ScrollContainer>
  );
}
