import { Box, Tooltip } from '@mantine/core';
import type { TFunction } from 'i18next';
import { type ReactNode, useId } from 'react';
import { useTranslation } from 'react-i18next';
import type { PiiFinding, RedactionSpan, TokenType } from '@/api/generated/client/model';
import { formatNumber } from '@/app/format';
import { piiDetectorLabel } from './DetectorChip';

export interface CvTextProps {
  text: string;
  findings?: PiiFinding[];
  redactions?: RedactionSpan[];
}

type Span =
  | { kind: 'finding'; end: number; finding: PiiFinding }
  | { kind: 'redaction'; end: number; redaction: RedactionSpan; index: number };

function provenanceText(t: TFunction, redaction: RedactionSpan): string {
  const detectors = redaction.detectors.map((d) =>
    d.score === null
      ? piiDetectorLabel(t, d.detector)
      : `${piiDetectorLabel(t, d.detector)} ${formatNumber(d.score, 2)}`,
  );
  return detectors.length === 0
    ? t('cvText.redactedByReviewer')
    : t('cvText.redactedBy', { detectors: detectors.join(', ') });
}

function RedactionMark({
  redaction,
  index,
  children,
}: {
  redaction: RedactionSpan;
  index: number;
  children: ReactNode;
}) {
  const { t } = useTranslation();
  const id = useId();
  const label = provenanceText(t, redaction);
  return (
    <Tooltip
      label={label}
      withArrow
      openDelay={150}
      events={{ hover: true, focus: true, touch: true }}
    >
      <Box
        component="span"
        tabIndex={0}
        data-testid="redaction"
        data-redaction-index={index}
        data-detectors={redaction.detectors.map((d) => d.detector).join(',')}
        aria-describedby={id}
        style={{
          background: 'var(--ecsp-bg-subtle)',
          borderBottom: '1px dotted var(--mantine-color-dimmed)',
          padding: '0 2px',
        }}
      >
        {children}
        <span id={id} className="ecsp-visually-hidden">
          {label}
        </span>
      </Box>
    </Tooltip>
  );
}

/**
 * The anonymized CV text (16.11.3). Spans are placed at the server's UTF-16 offsets (P6) in one left-to-right pass; the
 * UI never computes or re-orders them. A finding wins over an overlapping redaction (the server never sends both).
 */
export function CvText({ text, findings = [], redactions = [] }: CvTextProps) {
  const { t } = useTranslation();
  const starts = new Map<number, Span>();
  redactions.forEach((redaction, index) => {
    starts.set(redaction.start, { kind: 'redaction', end: redaction.end, redaction, index });
  });
  for (const finding of findings) {
    starts.set(finding.start, { kind: 'finding', end: finding.end, finding });
  }

  const parts: ReactNode[] = [];
  let plainFrom = 0;
  let i = 0;
  while (i < text.length) {
    const span = starts.get(i);
    if (span === undefined || span.end <= i || span.end > text.length) {
      i += 1;
      continue;
    }
    if (plainFrom < i) parts.push(text.slice(plainFrom, i));
    const slice = text.slice(i, span.end);
    if (span.kind === 'finding') {
      parts.push(
        <mark
          key={`f-${i}`}
          data-finding-key={span.finding.key}
          style={{
            background: 'var(--ecsp-status-warning-bg)',
            color: 'inherit',
            boxShadow: 'inset 0 -2px 0 var(--ecsp-status-warning-fg)',
          }}
        >
          {slice}
          <span className="ecsp-visually-hidden">
            {t('cvText.personalData', { type: t(`tokenType.${span.finding.type as TokenType}`) })}
          </span>
        </mark>,
      );
    } else {
      parts.push(
        <RedactionMark key={`r-${i}`} redaction={span.redaction} index={span.index}>
          {slice}
        </RedactionMark>,
      );
    }
    i = span.end;
    plainFrom = i;
  }
  if (plainFrom < text.length) parts.push(text.slice(plainFrom));

  return (
    <Box
      role="region"
      aria-label={t('cvText.region')}
      tabIndex={0}
      className="ecsp-reading"
      mah="60vh"
      p="md"
      style={{
        overflowY: 'auto',
        whiteSpace: 'pre-wrap',
        maxWidth: 'none',
        background: 'var(--ecsp-bg-page)',
        borderTop: '1px solid var(--ecsp-border-subtle)',
        borderBottom: '1px solid var(--ecsp-border-subtle)',
      }}
    >
      {parts}
    </Box>
  );
}
