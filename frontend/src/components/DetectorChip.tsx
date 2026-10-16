import { Badge } from '@mantine/core';
import type { TFunction } from 'i18next';
import { useTranslation } from 'react-i18next';
import type { DetectorProvenance } from '@/api/generated/client/model';
import { formatNumber } from '@/app/format';

const PII_DETECTORS = ['RULES', 'SEED', 'NER', 'GAZETTEER', 'PROPAGATION'] as const;
type PiiDetectorId = (typeof PII_DETECTORS)[number];

/** `PiiDetectorId` label (16.11.2); the wire carries the id as a plain string, so an unknown id is shown as sent. */
export function piiDetectorLabel(t: TFunction, id: string): string {
  return (PII_DETECTORS as readonly string[]).includes(id)
    ? t(`piiDetector.${id as PiiDetectorId}`)
    : id;
}

export interface DetectorChipProps {
  provenance: DetectorProvenance;
}

/** One anonymization detector of a span (16.11.3): label plus the NER score with two decimals; no colour meaning. */
export function DetectorChip({ provenance }: DetectorChipProps) {
  const { t } = useTranslation();
  const label = piiDetectorLabel(t, provenance.detector);
  return (
    <Badge variant="outline" color="gray" size="xs" radius="sm" tt="none">
      {provenance.score === null ? label : `${label} ${formatNumber(provenance.score, 2)}`}
    </Badge>
  );
}
