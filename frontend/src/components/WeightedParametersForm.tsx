import { Alert, NumberInput, Stack } from '@mantine/core';
import type { UseFormReturnType } from '@mantine/form';
import { IconInfoCircle } from '@tabler/icons-react';
import { useTranslation } from 'react-i18next';
import { WeightTotal } from './WeightTotal';

export interface ParametersFormProps<V> {
  form: UseFormReturnType<V>;
  basePath: 'parameters' | 'strategyConfig.parameters';
  disabled?: boolean;
  /** Server fact for the info note: the posting has no PREFERRED requirement (never computed from a rule in TS). */
  noPreferredRequirements?: boolean;
}

const FIELDS = [
  { name: 'requiredWeightPct', labelKey: 'weights.required', hintKey: 'weights.requiredHint' },
  { name: 'preferredWeightPct', labelKey: 'weights.preferred', hintKey: 'weights.preferredHint' },
  {
    name: 'experienceWeightPct',
    labelKey: 'weights.experience',
    hintKey: 'weights.experienceHint',
  },
] as const;

/** WEIGHTED parameters (WEIGHTED_SKILL_MATCH, MUST_HAVE_FIRST): three integer percentages and the live total (16.12.5). */
export function WeightedParametersForm<V>({
  form,
  basePath,
  disabled = false,
  noPreferredRequirements = false,
}: ParametersFormProps<V>) {
  const { t } = useTranslation();
  const values = FIELDS.map((field) => form.getInputProps(`${basePath}.${field.name}`).value);
  return (
    <Stack gap="md">
      {FIELDS.map((field) => (
        <NumberInput
          key={field.name}
          label={t(field.labelKey)}
          description={t(field.hintKey)}
          min={0}
          max={100}
          step={1}
          allowDecimal={false}
          allowNegative={false}
          suffix=" %"
          disabled={disabled}
          maw={260}
          {...form.getInputProps(`${basePath}.${field.name}`)}
        />
      ))}
      <WeightTotal values={values} />
      {noPreferredRequirements && (
        <Alert
          color="blue"
          variant="light"
          role="note"
          icon={<IconInfoCircle aria-hidden="true" />}
        >
          {t('weights.noPreferred')}
        </Alert>
      )}
    </Stack>
  );
}
