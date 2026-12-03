import {
  Alert,
  Button,
  Code,
  Drawer,
  Group,
  List,
  Stack,
  TagsInput,
  Text,
  Title,
} from '@mantine/core';
import { useForm } from '@mantine/form';
import { useMediaQuery } from '@mantine/hooks';
import { IconAlertTriangle } from '@tabler/icons-react';
import { useQueryClient } from '@tanstack/react-query';
import { useEffect, useId, useRef, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useGetApplication, useReviewApplication } from '@/api/generated/client/ecsp';
import type { ApplicationView, ReviewDecision } from '@/api/generated/client/model';
import { ApiError, type FieldError } from '@/api/http';
import { formatConfidence } from '@/app/format';
import { invalidateApplication, invalidatePosting } from '@/app/invalidate';
import { applyFieldErrors, notify, notifyError } from '@/app/problem';
import en from '@/i18n/en.json';
import { ConfirmModal } from './ConfirmModal';
import { CvText } from './CvText';
import { DetectorChip } from './DetectorChip';
import { ErrorState } from './ErrorState';
import { FormErrorAlert } from './FormErrorAlert';
import { LoadingState } from './LoadingState';
import { StatusBadge } from './StatusBadge';

export interface ReviewDrawerProps {
  applicationId: number | null;
  onClose(): void;
  /** Called with the server's answer after CONFIRM or REJECT (an Upload queue row replaces its result fields). */
  onReviewed?(view: ApplicationView): void;
}

const LEGEND_DETECTORS = ['RULES', 'SEED', 'NER', 'GAZETTEER', 'PROPAGATION'] as const;
const DETAIL_CODES = new Set(Object.keys(en.reviewDetail));

interface TermsForm {
  extraTermsToRedact: string[];
}

/** Why the application waits for a human (16.12.3.4): server detail codes, a fixed text lookup per code. */
function ReviewReasons({ view }: { view: ApplicationView }) {
  const { t } = useTranslation();
  if (view.reviewDetails.length === 0) {
    return (
      <List size="sm" spacing={4}>
        {view.reviewReasons.map((reason) => (
          <List.Item key={reason}>{t(`reviewReason.${reason}`)}</List.Item>
        ))}
      </List>
    );
  }
  return (
    <List size="sm" spacing={4}>
      {view.reviewDetails.map((code) => (
        <List.Item key={code}>
          {DETAIL_CODES.has(code) ? (
            t(`reviewDetail.${code as keyof typeof en.reviewDetail}`)
          ) : (
            <Code>{code}</Code>
          )}
        </List.Item>
      ))}
    </List>
  );
}

function ReviewBody({
  view,
  onClose,
  onReviewed,
}: {
  view: ApplicationView;
  onClose(): void;
  onReviewed?(view: ApplicationView): void;
}) {
  const { t } = useTranslation();
  const formId = useId();
  const qc = useQueryClient();
  const review = useReviewApplication({ mutation: { meta: { handlesErrors: true } } });
  const [formErrors, setFormErrors] = useState<FieldError[]>([]);
  const [stillPresent, setStillPresent] = useState(false);
  const [confirmReject, setConfirmReject] = useState(false);
  const alertRef = useRef<HTMLDivElement>(null);
  const form = useForm<TermsForm>({
    mode: 'controlled',
    initialValues: { extraTermsToRedact: [] },
  });
  const canReview = view.allowedActions.includes('REVIEW');

  const send = async (decision: ReviewDecision) => {
    setFormErrors([]);
    try {
      const answer = await review.mutateAsync({ applicationId: view.id, data: decision });
      await Promise.all([
        invalidateApplication(qc, view.id),
        invalidatePosting(qc, view.postingId),
      ]);
      onReviewed?.(answer);
      if (decision.kind === 'REJECT') {
        notify('success', t('review.rejected', { id: view.displayId }), null);
        onClose();
      } else if (answer.status === 'NEEDS_REVIEW') {
        form.setValues({ extraTermsToRedact: [] });
        setStillPresent(true);
      } else {
        notify('success', t('review.confirmed', { id: view.displayId }), null);
        onClose();
      }
    } catch (error) {
      if (error instanceof ApiError && error.status === 422) {
        const rest = applyFieldErrors(form, error);
        setFormErrors(rest);
        if (error.fieldErrors.some((f) => f.errorCode === 'ERR-REVIEW-FINDING-UNKNOWN')) {
          void invalidateApplication(qc, view.id);
        }
        if (rest.length > 0) window.setTimeout(() => alertRef.current?.focus(), 0);
      } else {
        if (error instanceof ApiError && error.status === 409) {
          void invalidateApplication(qc, view.id);
          void invalidatePosting(qc, view.postingId);
        }
        notifyError(error);
      }
    }
  };

  const confirm = form.onSubmit((values) =>
    send({
      kind: 'CONFIRM',
      extraTermsToRedact: values.extraTermsToRedact,
      acknowledgedFindingKeys: view.piiFindings.map((f) => f.key),
    }),
  );

  const method =
    view.extractionMethod === null
      ? null
      : view.ocrConfidence === null
        ? t(`extractionMethod.${view.extractionMethod}`)
        : `${t(`extractionMethod.${view.extractionMethod}`)}, ${t('review.confidence', { value: formatConfidence(view.ocrConfidence) })}`;

  return (
    <Stack gap="lg">
      <Group gap="md" align="flex-start" wrap="wrap">
        <StatusBadge status={view.status} withHint={!canReview} />
        {method !== null && (
          <Text size="sm" c="dimmed">
            {t('review.textExtraction', { method })}
          </Text>
        )}
      </Group>

      {view.reviewDetails.includes('DETECTOR_UNAVAILABLE') && (
        <Alert
          color="orange"
          variant="light"
          role="alert"
          icon={<IconAlertTriangle aria-hidden="true" />}
          title={t('header.nerBannerTitle')}
        >
          {t('review.nerUnavailable')}
        </Alert>
      )}

      {canReview ? (
        <>
          <Stack gap="xs">
            <Title order={3}>{t('review.why')}</Title>
            <ReviewReasons view={view} />
          </Stack>
          {view.piiFindings.length > 0 && (
            <Stack gap="xs">
              <Title order={3}>{t('review.found')}</Title>
              <List size="sm" spacing={6}>
                {view.piiFindings.map((finding) => (
                  <List.Item key={finding.key}>
                    <Group gap={6} wrap="wrap">
                      <span>{t(`tokenType.${finding.type}`)}</span>
                      <Text span size="xs" c="dimmed">
                        {t('review.rule', { rule: finding.ruleId })}
                      </Text>
                      {finding.detectors.map((d) => (
                        <DetectorChip key={`${d.detector}-${d.score}`} provenance={d} />
                      ))}
                    </Group>
                  </List.Item>
                ))}
              </List>
            </Stack>
          )}
        </>
      ) : (
        <Text>{t('review.notWaiting')}</Text>
      )}

      <Stack gap="xs">
        <Title order={3}>{t('review.textHeading')}</Title>
        {canReview && (
          <Group gap={6} wrap="wrap">
            <Text size="sm" c="dimmed" className="ecsp-tabular">
              {t('review.redactions', { count: view.redactions.length })}
            </Text>
            {LEGEND_DETECTORS.map((detector) => (
              <DetectorChip key={detector} provenance={{ detector, score: null }} />
            ))}
          </Group>
        )}
        {view.anonymizedText === null ? (
          <Text c="dimmed">{t('review.noText')}</Text>
        ) : (
          <CvText
            text={view.anonymizedText}
            findings={view.piiFindings}
            redactions={view.redactions}
          />
        )}
      </Stack>

      {canReview ? (
        <form id={formId} onSubmit={confirm} noValidate>
          <Stack gap="md">
            <TagsInput
              label={t('review.extraTerms')}
              description={t('review.extraTermsHint')}
              splitChars={['Enter', ',']}
              allowDuplicates={false}
              {...form.getInputProps('extraTermsToRedact')}
            />
            {stillPresent && (
              <Alert
                color="orange"
                variant="light"
                role="alert"
                icon={<IconAlertTriangle aria-hidden="true" />}
              >
                {t('review.stillPresent')}
              </Alert>
            )}
            <FormErrorAlert ref={alertRef} errors={formErrors} />
          </Stack>
        </form>
      ) : null}
      {/* Outside the form's box, so the decision stays in view while the text scrolls; `form` ties the submit to it. */}
      <Group justify="flex-end" gap="sm" className="ecsp-drawer-actions">
        {canReview ? (
          <>
            <Button
              variant="default"
              color="red"
              onClick={() => setConfirmReject(true)}
              disabled={review.isPending}
            >
              {t('review.reject')}
            </Button>
            <Button type="submit" form={formId} loading={review.isPending}>
              {t('review.confirm')}
            </Button>
          </>
        ) : (
          <Button variant="default" onClick={onClose}>
            {t('app.close')}
          </Button>
        )}
      </Group>

      <ConfirmModal
        opened={confirmReject}
        title={t('review.rejectTitle', { id: view.displayId })}
        body={t('review.rejectBody')}
        confirmLabel={t('review.reject')}
        danger
        loading={review.isPending}
        onConfirm={() => {
          setConfirmReject(false);
          void send({ kind: 'REJECT', extraTermsToRedact: [], acknowledgedFindingKeys: [] });
        }}
        onCancel={() => setConfirmReject(false)}
      />
    </Stack>
  );
}

/** Confirm or reject an application that needs review (16.12.3.4); also opened from Ranking via ?review=. */
export function ReviewDrawer({ applicationId, onClose, onReviewed }: ReviewDrawerProps) {
  const { t } = useTranslation();
  const narrow = useMediaQuery('(max-width: 48em)');
  const application = useGetApplication(applicationId ?? 0, {
    query: { enabled: applicationId !== null },
  });
  const view = application.data;
  const titleRef = useRef<HTMLHeadingElement>(null);

  useEffect(() => {
    if (view !== undefined) titleRef.current?.focus();
  }, [view]);

  return (
    <Drawer
      opened={applicationId !== null}
      onClose={onClose}
      position="right"
      size={narrow ? '100%' : 720}
      title={
        <span ref={titleRef} tabIndex={-1}>
          {t('review.title', { id: view?.displayId ?? '' })}
        </span>
      }
      closeButtonProps={{ 'aria-label': t('app.close') }}
    >
      {application.isPending && applicationId !== null && <LoadingState variant="text" rows={10} />}
      {application.isError && (
        <ErrorState error={application.error} onRetry={() => void application.refetch()} />
      )}
      {view !== undefined && <ReviewBody view={view} onClose={onClose} onReviewed={onReviewed} />}
    </Drawer>
  );
}
