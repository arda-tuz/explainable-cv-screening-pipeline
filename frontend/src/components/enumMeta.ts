import {
  type Icon,
  IconAlertTriangle,
  IconAsterisk,
  IconCheck,
  IconCircleCheck,
  IconCircleHalf2,
  IconCircleX,
  IconClock,
  IconLoader2,
  IconMinus,
  IconStar,
  IconX,
} from '@tabler/icons-react';
import type {
  JobStatus,
  RequirementKind,
  StageStatus,
  Verdict,
} from '@/api/generated/client/model';
import type { StatusFamily } from './statusMeta';

export interface EnumMeta {
  family: StatusFamily;
  icon: Icon;
  labelKey: string;
}

export const JOB_STATUS_META = {
  QUEUED: { family: 'neutral', icon: IconClock, labelKey: 'jobStatus.QUEUED' },
  RUNNING: { family: 'progress', icon: IconLoader2, labelKey: 'jobStatus.RUNNING' },
  COMPLETED: { family: 'success', icon: IconCircleCheck, labelKey: 'jobStatus.COMPLETED' },
  COMPLETED_WITH_FAILURES: {
    family: 'warning',
    icon: IconAlertTriangle,
    labelKey: 'jobStatus.COMPLETED_WITH_FAILURES',
  },
  FAILED: { family: 'danger', icon: IconCircleX, labelKey: 'jobStatus.FAILED' },
} as const satisfies Record<JobStatus, EnumMeta>;

/** `NOT_RUN` is the UI-only value of a stage whose record is null (16.11.2). */
export type StageDisplayStatus = StageStatus | 'NOT_RUN';

export const STAGE_STATUS_META = {
  COMPLETED: { family: 'success', icon: IconCheck, labelKey: 'stageStatus.COMPLETED' },
  FAILED: { family: 'danger', icon: IconX, labelKey: 'stageStatus.FAILED' },
  NOT_RUN: { family: 'neutral', icon: IconMinus, labelKey: 'stageStatus.NOT_RUN' },
} as const satisfies Record<StageDisplayStatus, EnumMeta>;

export const VERDICT_META = {
  MET: { family: 'success', icon: IconCheck, labelKey: 'verdict.MET' },
  PARTIAL: { family: 'warning', icon: IconCircleHalf2, labelKey: 'verdict.PARTIAL' },
  NOT_MET: { family: 'danger', icon: IconX, labelKey: 'verdict.NOT_MET' },
} as const satisfies Record<Verdict, EnumMeta>;

export const REQUIREMENT_KIND_META = {
  REQUIRED: { family: 'info', icon: IconAsterisk, labelKey: 'requirementKind.REQUIRED' },
  PREFERRED: { family: 'neutral', icon: IconStar, labelKey: 'requirementKind.PREFERRED' },
} as const satisfies Record<RequirementKind, EnumMeta>;
