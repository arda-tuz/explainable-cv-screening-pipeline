import { Box, Button, Stack, Text, Title } from '@mantine/core';
import { useId, useState } from 'react';
import { useTranslation } from 'react-i18next';
import type { SnapshotView as Snapshot } from '@/api/generated/client/model';
import { formatConfidence } from '@/app/format';
import { InfoList } from '@/components/InfoList';
import { JsonPanel } from '@/components/JsonPanel';

export interface SnapshotViewProps {
  snapshot: Snapshot;
  label: string;
}

/** A memento before a stage, collapsed by default (16.12.6): redacted summaries never show text (FR-04.4). */
export function SnapshotView({ snapshot, label }: SnapshotViewProps) {
  const { t } = useTranslation();
  const [open, setOpen] = useState(false);
  const regionId = useId();
  const summary = snapshot.redactedSummary;
  return (
    <Stack
      gap="xs"
      data-testid={`snapshot-${snapshot.before}`}
      data-redacted={String(snapshot.redacted)}
    >
      <Box>
        <Button
          variant="subtle"
          size="compact-sm"
          // the label starts on the left edge of the stage, not one padding inside it
          style={{ marginInlineStart: 'calc(var(--button-padding-x) * -1)' }}
          aria-expanded={open}
          aria-controls={regionId}
          onClick={() => setOpen((o) => !o)}
        >
          {open ? t('snapshot.hide', { label }) : t('snapshot.show', { label })}
        </Button>
      </Box>
      {open && (
        <Box id={regionId} pl="md" style={{ borderLeft: '2px solid var(--ecsp-border-subtle)' }}>
          {snapshot.redacted ? (
            <Stack gap="xs">
              <Title order={4}>{t('snapshot.redactedTitle')}</Title>
              {summary === null ||
              (summary.method === null && summary.presentSections.length === 0) ? (
                <Text size="sm">{t('snapshot.noTextYet')}</Text>
              ) : (
                <InfoList
                  items={[
                    {
                      label: t('snapshot.sections'),
                      value:
                        summary.presentSections.length === 0
                          ? t('snapshot.none')
                          : summary.presentSections.map((s) => t(`sectionType.${s}`)).join(', '),
                    },
                    {
                      label: t('snapshot.extraction'),
                      value:
                        summary.method === null ? '-' : t(`extractionMethod.${summary.method}`),
                    },
                    {
                      label: t('snapshot.ocrConfidence'),
                      value: formatConfidence(summary.ocrConfidence),
                    },
                    { label: t('snapshot.pages'), value: String(summary.pageCount) },
                    { label: t('snapshot.images'), value: String(summary.imageCount) },
                    {
                      label: t('snapshot.fingerprint'),
                      value:
                        summary.rawTextHmac === null
                          ? '-'
                          : `${summary.rawTextHmac.slice(0, 12)}... ${t('snapshot.fingerprintHint')}`,
                    },
                  ]}
                />
              )}
            </Stack>
          ) : (
            <JsonPanel title={t('snapshot.jsonTitle', { label })} value={snapshot.state} />
          )}
        </Box>
      )}
    </Stack>
  );
}
