import {
  Anchor,
  Button,
  Code,
  Divider,
  Grid,
  Group,
  Paper,
  SimpleGrid,
  Skeleton,
  Stack,
  Text,
  Title,
} from '@mantine/core';
import { schemaResolver, useForm } from '@mantine/form';
import { useQueryClient } from '@tanstack/react-query';
import { useEffect, useRef, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Link, useNavigate, useParams } from 'react-router';
import {
  getListStrategiesQueryKey,
  useGetPosting,
  useGetRanking,
  useListStrategies,
  useSetStrategy,
  useStartRescoring,
} from '@/api/generated/client/ecsp';
import type { PostingView, StrategyConfig } from '@/api/generated/client/model';
import { SetStrategyBody } from '@/api/generated/zod/ecsp.zod';
import { ApiError, type FieldError } from '@/api/http';
import { invalidatePosting } from '@/app/invalidate';
import { applyFieldErrors, notify, notifyError } from '@/app/problem';
import { parseRouteId } from '@/app/routeIds';
import { ConfirmModal } from '@/components/ConfirmModal';
import { ErrorState } from '@/components/ErrorState';
import { FormErrorAlert } from '@/components/FormErrorAlert';
import { PageHeader } from '@/components/PageHeader';
import { RequirementKindBadge } from '@/components/RequirementKindBadge';
import { useDocumentTitle } from '@/components/RouteFocus';
import { StrategyParametersForm } from '@/components/StrategyParametersForm';
import { UnsavedChangesGuard } from '@/components/UnsavedChangesGuard';
import { StrategyPicker } from './StrategyPicker';

function SettingsSkeleton() {
  return (
    <SimpleGrid cols={{ base: 1, md: 2 }} spacing="xl" aria-busy="true">
      <Stack gap="sm">
        <Skeleton height={96} />
        <Skeleton height={96} />
        <Skeleton height={96} />
      </Stack>
      <Stack gap="sm">
        <Skeleton height={24} width="60%" />
        <Skeleton height={36} />
        <Skeleton height={36} />
        <Skeleton height={36} />
      </Stack>
    </SimpleGrid>
  );
}

function RequirementsLine({ posting }: { posting: PostingView }) {
  const { t } = useTranslation();
  return (
    <Group gap="sm" wrap="wrap">
      <Text size="sm">{t('pages.settings.requirementsOfPosting')}</Text>
      {posting.requirements.map((requirement) => (
        <Group key={requirement.id} gap={4} wrap="nowrap">
          <Code>{requirement.id}</Code>
          <RequirementKindBadge kind={requirement.kind} size="sm" />
        </Group>
      ))}
    </Group>
  );
}

function SettingsForm({ postingId, posting }: { postingId: number; posting: PostingView }) {
  const { t } = useTranslation();
  const qc = useQueryClient();
  const navigate = useNavigate();
  const strategies = useListStrategies({ query: { staleTime: 60_000, refetchOnMount: 'always' } });
  const activeJobId =
    useGetRanking(postingId, {
      query: {
        select: (ranking) => ranking.activeJobId,
        refetchInterval: (q) => (q.state.data?.activeJobId ? 5000 : false),
      },
    }).data ?? null; // a ranking read error counts as "no active job" (16.12.5)
  const setStrategy = useSetStrategy({ mutation: { meta: { handlesErrors: true } } });
  const rescoring = useStartRescoring();
  const [formErrors, setFormErrors] = useState<FieldError[]>([]);
  const [confirmOpen, setConfirmOpen] = useState(false);
  const alertRef = useRef<HTMLDivElement>(null);
  const saved = posting.strategyConfig;

  const form = useForm<StrategyConfig>({
    mode: 'controlled',
    initialValues: saved,
    validate: schemaResolver(SetStrategyBody, { sync: true }),
  });

  // biome-ignore lint/correctness/useExhaustiveDependencies: follow the stored configuration while nothing is edited
  useEffect(() => {
    if (!form.isDirty()) {
      form.setValues(saved);
      form.resetDirty(saved);
    }
  }, [saved]);

  const values = form.getValues();
  const dirty = form.isDirty();
  const descriptor = strategies.data?.find((d) => d.name === values.strategyName);
  const noPreferred = !posting.requirements.some((r) => r.kind === 'PREFERRED');

  const selectStrategy = (name: string) => {
    const next = strategies.data?.find((d) => d.name === name);
    form.setFieldValue('strategyName', name);
    if (next !== undefined) {
      form.setFieldValue(
        'parameters',
        name === saved.strategyName ? saved.parameters : next.defaultParameters,
      );
    }
    form.clearFieldError('strategyName');
  };

  const save = form.onSubmit(async (config) => {
    setFormErrors([]);
    try {
      const updated = await setStrategy.mutateAsync({ postingId, data: config });
      form.setValues(updated.strategyConfig);
      form.resetDirty(updated.strategyConfig);
      await invalidatePosting(qc, postingId);
      notify('success', t('pages.settings.saved', { label: updated.strategyLabel }), null);
      if (updated.scoredCount > 0) setConfirmOpen(true);
    } catch (error) {
      if (error instanceof ApiError && error.status === 422) {
        const rest = applyFieldErrors(form, error, { stripPrefix: 'strategyConfig.' });
        setFormErrors(rest);
        if (error.errorCode === 'ERR-UNKNOWN-STRATEGY') {
          void qc.invalidateQueries({ queryKey: getListStrategiesQueryKey() });
        }
        if (rest.length > 0) window.setTimeout(() => alertRef.current?.focus(), 0);
      } else {
        notifyError(error);
      }
    }
  });

  const confirmRescore = async () => {
    if (activeJobId !== null) {
      setConfirmOpen(false);
      void navigate(`/postings/${postingId}/ranking?job=${activeJobId}`);
      return;
    }
    try {
      const job = await rescoring.mutateAsync({ postingId });
      setConfirmOpen(false);
      await invalidatePosting(qc, postingId);
      void navigate(`/postings/${postingId}/ranking?job=${job.jobId}`);
    } catch {
      setConfirmOpen(false); // the MutationCache shows the problem (16.9)
    }
  };

  if (strategies.isError) {
    return <ErrorState error={strategies.error} onRetry={() => void strategies.refetch()} />;
  }
  if (strategies.data === undefined) return <SettingsSkeleton />;

  const scored = posting.scoredCount;
  return (
    <Stack gap="xl">
      <form onSubmit={save} noValidate>
        <Stack gap="lg">
          <Grid gap="xl">
            <Grid.Col span={{ base: 12, lg: 5 }}>
              <StrategyPicker
                strategies={strategies.data}
                value={values.strategyName}
                error={form.errors.strategyName as string | undefined}
                onChange={selectStrategy}
              />
            </Grid.Col>
            <Grid.Col span={{ base: 12, lg: 7 }}>
              <Paper p="lg" bg="var(--ecsp-bg-panel)">
                {descriptor === undefined ? (
                  <Text c="dimmed">{t('pages.settings.noStrategySelected')}</Text>
                ) : (
                  <Stack gap="md">
                    <Title order={3}>
                      {t('pages.settings.parametersHeading', { label: descriptor.label })}
                    </Title>
                    {descriptor.parametersType === 'RUBRIC' && (
                      <RequirementsLine posting={posting} />
                    )}
                    <StrategyParametersForm
                      parametersType={descriptor.parametersType}
                      form={form}
                      basePath="parameters"
                      noPreferredRequirements={noPreferred}
                    />
                    <Group>
                      <Button
                        variant="default"
                        onClick={() =>
                          form.setFieldValue('parameters', descriptor.defaultParameters)
                        }
                      >
                        {t('pages.settings.resetDefaults')}
                      </Button>
                    </Group>
                  </Stack>
                )}
              </Paper>
            </Grid.Col>
          </Grid>
          <FormErrorAlert ref={alertRef} errors={formErrors} />
          <Group justify="flex-end" gap="sm">
            <Button
              variant="default"
              disabled={!dirty}
              onClick={() => {
                form.setValues(saved);
                form.resetDirty(saved);
                form.clearErrors();
                setFormErrors([]);
              }}
            >
              {t('pages.settings.discard')}
            </Button>
            <Button type="submit" disabled={!dirty} loading={setStrategy.isPending}>
              {t('pages.settings.save')}
            </Button>
          </Group>
        </Stack>
      </form>

      {scored > 0 && (
        <Stack gap="sm" component="section" aria-labelledby="rescore-heading">
          <Divider />
          <Title order={3} id="rescore-heading">
            {t('pages.settings.rescore.heading')}
          </Title>
          <Text>{t('pages.settings.rescore.text', { count: scored })}</Text>
          <Group justify="space-between" wrap="wrap" gap="sm">
            <Stack gap={2}>
              {dirty && (
                <Text size="sm" c="dimmed">
                  {t('pages.settings.rescore.dirtyHelper')}
                </Text>
              )}
              {activeJobId !== null && (
                <Text size="sm" c="dimmed">
                  {t('pages.settings.rescore.jobRunning')}{' '}
                  <Anchor
                    component={Link}
                    to={`/postings/${postingId}/ranking?job=${activeJobId}`}
                    size="sm"
                  >
                    {t('pages.settings.rescore.showJob')}
                  </Anchor>
                </Text>
              )}
            </Stack>
            <Button disabled={dirty || activeJobId !== null} onClick={() => setConfirmOpen(true)}>
              {t('pages.settings.rescore.button', { count: scored })}
            </Button>
          </Group>
        </Stack>
      )}

      <ConfirmModal
        opened={confirmOpen}
        title={t('pages.settings.rescore.dialogTitle')}
        body={t('pages.settings.rescore.dialogBody', { count: scored })}
        confirmLabel={
          activeJobId !== null
            ? t('pages.settings.rescore.showJob')
            : t('pages.settings.rescore.button', { count: scored })
        }
        cancelLabel={t('pages.settings.rescore.notNow')}
        loading={rescoring.isPending}
        onConfirm={() => void confirmRescore()}
        onCancel={() => setConfirmOpen(false)}
      />
      <UnsavedChangesGuard when={dirty} />
    </Stack>
  );
}

/** Posting settings: scoring strategy and parameters, then optional re-scoring (16.12.5, UC-03). */
export function Component() {
  const { t } = useTranslation();
  const postingId = parseRouteId(useParams().postingId);
  const posting = useGetPosting(postingId ?? 0, { query: { enabled: postingId !== null } });
  useDocumentTitle(
    posting.data === undefined
      ? null
      : t('pages.settings.documentTitle', { title: posting.data.title }),
  );

  return (
    <>
      <PageHeader title={t('pages.settings.title')} level={2} />
      {posting.isError && (
        <ErrorState error={posting.error} onRetry={() => void posting.refetch()} />
      )}
      {posting.isPending && <SettingsSkeleton />}
      {postingId !== null && posting.data !== undefined && (
        <SettingsForm postingId={postingId} posting={posting.data} />
      )}
    </>
  );
}
