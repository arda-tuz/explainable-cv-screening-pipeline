import {
  type Icon,
  IconAlertOctagon,
  IconAlertTriangle,
  IconBan,
  IconCircleCheck,
  IconCircleX,
  IconFileOff,
  IconInbox,
  IconLoader2,
  IconPlugConnectedX,
  IconShieldCheck,
} from '@tabler/icons-react';
import type { ApplicationStatus } from '@/api/generated/client/model';

export type StatusFamily =
  | 'neutral'
  | 'info'
  | 'warning'
  | 'progress'
  | 'success'
  | 'danger'
  | 'alert';
export interface StatusMeta {
  family: StatusFamily;
  icon: Icon;
  labelKey: string;
  hintKey: string;
  animated: boolean;
}

export const STATUS_META = {
  RECEIVED: {
    family: 'neutral',
    icon: IconInbox,
    labelKey: 'status.RECEIVED.label',
    hintKey: 'status.RECEIVED.hint',
    animated: false,
  },
  ANONYMIZED: {
    family: 'info',
    icon: IconShieldCheck,
    labelKey: 'status.ANONYMIZED.label',
    hintKey: 'status.ANONYMIZED.hint',
    animated: false,
  },
  NEEDS_REVIEW: {
    family: 'warning',
    icon: IconAlertTriangle,
    labelKey: 'status.NEEDS_REVIEW.label',
    hintKey: 'status.NEEDS_REVIEW.hint',
    animated: false,
  },
  REJECTED_UNPARSEABLE: {
    family: 'danger',
    icon: IconFileOff,
    labelKey: 'status.REJECTED_UNPARSEABLE.label',
    hintKey: 'status.REJECTED_UNPARSEABLE.hint',
    animated: false,
  },
  REJECTED_BY_REVIEWER: {
    family: 'danger',
    icon: IconBan,
    labelKey: 'status.REJECTED_BY_REVIEWER.label',
    hintKey: 'status.REJECTED_BY_REVIEWER.hint',
    animated: false,
  },
  SCREENING: {
    family: 'progress',
    icon: IconLoader2,
    labelKey: 'status.SCREENING.label',
    hintKey: 'status.SCREENING.hint',
    animated: true,
  },
  SCORED: {
    family: 'success',
    icon: IconCircleCheck,
    labelKey: 'status.SCORED.label',
    hintKey: 'status.SCORED.hint',
    animated: false,
  },
  LLM_UNAVAILABLE: {
    family: 'alert',
    icon: IconPlugConnectedX,
    labelKey: 'status.LLM_UNAVAILABLE.label',
    hintKey: 'status.LLM_UNAVAILABLE.hint',
    animated: false,
  },
  LLM_INVALID_OUTPUT: {
    family: 'alert',
    icon: IconAlertOctagon,
    labelKey: 'status.LLM_INVALID_OUTPUT.label',
    hintKey: 'status.LLM_INVALID_OUTPUT.hint',
    animated: false,
  },
  STAGE_FAILED: {
    family: 'danger',
    icon: IconCircleX,
    labelKey: 'status.STAGE_FAILED.label',
    hintKey: 'status.STAGE_FAILED.hint',
    animated: false,
  },
} as const satisfies Record<ApplicationStatus, StatusMeta>;

/** Statuses that end an application without a score: nothing more will be screened (13.4, bucket FAILED). */
const CLOSED_WITHOUT_SCORE: ReadonlySet<ApplicationStatus> = new Set([
  'REJECTED_UNPARSEABLE',
  'REJECTED_BY_REVIEWER',
  'STAGE_FAILED',
]);

export function closedWithoutScore(status: ApplicationStatus): boolean {
  return CLOSED_WITHOUT_SCORE.has(status);
}
