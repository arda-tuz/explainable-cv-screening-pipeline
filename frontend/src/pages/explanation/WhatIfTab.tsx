import { Alert, Button, Group, Select, Stack, Text, Title } from '@mantine/core';
import { schemaResolver, useForm } from '@mantine/form';
import { IconInfoCircle } from '@tabler/icons-react';
import { useQueryClient } from '@tanstack/react-query';
import { useRef, useState } from 'react';
import { useTranslation } from 'react-i18next';
import {
  getListStrategiesQueryKey,
  useListStrategies,
  useRunWhatIf,
} from '@/api/generated/client/ecsp';
import type {
  ExplanationReport,
  WhatIfComparison,
  WhatIfRequest,
} from '@/api/generated/client/model';
import { RunWhatIfBody } from '@/api/generated/zod/ecsp.zod';
import { ApiError, type FieldError } from '@/api/http';
import { invalidateApplication, invalidateSystemInfo } from '@/app/invalidate';
import { applyFieldErrors, notifyError, problemMessage } from '@/app/problem';
import { ErrorState } from '@/components/ErrorState';
import { FormErrorAlert } from '@/components/FormErrorAlert';
import { LoadingState } from '@/components/LoadingState';
import { StrategyParametersForm } from '@/components/StrategyParametersForm';
import { WhatIfResult } from './WhatIfResult';

/** Try another strategy on the saved state before Scoring; nothing is saved (16.12.6 Tab 5, FR-04.5). */
export function WhatIfTab({ report }: { report: ExplanationReport }) {
  const { t } = useTranslation();
  const qc = useQueryClient();
  const strategies = useListStrategies({ query: { staleTime: 60_000, refetchOnMount: 'always' } });
  const run = useRunWhatIf({ mutation: { meta: { handlesErrors: true } } });
  const [result, setResult] = useState<WhatIfComparison | null>(null);
  const [formErrors, setFormErrors] = useState<FieldError[]>([]);
  const [conflict, setConflict] = useState<unknown>(null);
  const alertRef = useRef<HTMLDivElement>(null);
  const official = report.officialRun?.strategyConfig ?? null;

  const form = useForm<WhatIfRequest>({
    mode: 'controlled',
    initialValues: {
      strategyConfig: official ?? {
        strategyName: '',
        parameters: { type: 'RUBRIC', criteria: [] },
      },
    },
    validate: schemaResolver(RunWhatIfBody, { sync: true }),
  });

  if (strategies.isPending) return <LoadingState variant="text" rows={6} />;
  if (strategies.isError)
    return <ErrorState error={strategies.error} onRetry={() => void strategies.refetch()} />;

  const values = form.getValues();
  const descriptor = strategies.data.find((d) => d.name === values.strategyConfig.strategyName);

  const choose = (name: string | null) => {
    const next = strategies.data.find((d) => d.name === name);
    if (next === undefined) return;
    form.setFieldValue('strategyConfig.strategyName', next.name);
    form.setFieldValue(
      'strategyConfig.parameters',
      official !== null && official.strategyName === next.name
        ? official.parameters
        : next.defaultParameters,
    );
    form.clearFieldError('strategyConfig.strategyName');
  };

  const submit = form.onSubmit(async (request) => {
    setFormErrors([]);
    setConflict(null);
    try {
      setResult(await run.mutateAsync({ applicationId: report.applicationId, data: request }));
      void invalidateSystemInfo(qc); // cost changed (16.8.2)
    } catch (error) {
      if (!(error instanceof ApiError)) {
        notifyError(error);
        return;
      }
      const code = error.errorCode;
      if (code === 'ERR-LLM-UNAVAILABLE' || code === 'ERR-UNKNOWN-STRATEGY') {
        void qc.invalidateQueries({ queryKey: getListStrategiesQueryKey() });
        if (code === 'ERR-LLM-UNAVAILABLE') void invalidateSystemInfo(qc);
      }
      if (error.status === 422 && error.fieldErrors.length > 0) {
        const rest = applyFieldErrors(form, error);
        setFormErrors(rest);
        if (rest.length > 0) window.setTimeout(() => alertRef.current?.focus(), 0);
      } else if (error.status === 409 || error.status === 422) {
        setConflict(error);
        if (code === 'ERR-SNAPSHOT-MISSING' || code === 'ERR-MEMENTO-CORRUPT') {
          void invalidateApplication(qc, report.applicationId);
        }
      } else {
        notifyError(error);
      }
    }
  });

  return (
    <Stack gap="xl">
      <Stack gap="xs">
        <Title order={2}>{t('explanation.tabs.whatIf')}</Title>
        <Text c="dimmed">{t('whatIf.intro')}</Text>
      </Stack>
      <form onSubmit={submit} noValidate>
        <Stack gap="lg">
          <Select
            label={t('whatIf.strategy')}
            data={strategies.data.map((d) => ({
              value: d.name,
              label: d.available ? d.label : `${d.label} - ${d.unavailableReason ?? ''}`,
              disabled: !d.available,
            }))}
            value={values.strategyConfig.strategyName}
            onChange={choose}
            error={form.errors['strategyConfig.strategyName']}
            allowDeselect={false}
            maw={420}
          />
          {descriptor !== undefined && (
            <StrategyParametersForm
              parametersType={descriptor.parametersType}
              form={form}
              basePath="strategyConfig.parameters"
            />
          )}
          {descriptor !== undefined && (
            <Alert
              color="gray"
              variant="light"
              role="note"
              icon={<IconInfoCircle aria-hidden="true" />}
            >
              {descriptor.requiresLlm ? t('whatIf.costTwo') : t('whatIf.costOne')}
            </Alert>
          )}
          <FormErrorAlert ref={alertRef} errors={formErrors} title={t('whatIf.notRun')} />
          {conflict !== null && (
            <Alert color="orange" variant="light" role="alert">
              {problemMessage(conflict)}
            </Alert>
          )}
          <Group justify="flex-end">
            <Button type="submit" loading={run.isPending}>
              {t('whatIf.run')}
            </Button>
          </Group>
          <Text size="sm" role="status" aria-live="polite" className="ecsp-visually-hidden">
            {run.isPending ? t('whatIf.running') : result !== null ? t('whatIf.ready') : ''}
          </Text>
        </Stack>
      </form>
      {result !== null && <WhatIfResult result={result} />}
    </Stack>
  );
}
