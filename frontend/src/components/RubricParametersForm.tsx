import {
  ActionIcon,
  Alert,
  Button,
  Group,
  NumberInput,
  Stack,
  Table,
  Textarea,
  TextInput,
} from '@mantine/core';
import { IconInfoCircle, IconPlus, IconTrash } from '@tabler/icons-react';
import { useTranslation } from 'react-i18next';
import type { RubricCriterion } from '@/api/generated/client/model';
import type { ParametersFormProps } from './WeightedParametersForm';
import { WeightTotal } from './WeightTotal';

const NEW_CRITERION: RubricCriterion = { key: '', label: '', description: '', weightPct: 0 };

/** LLM_RUBRIC parameters: an editable criteria table, add/remove rows (no drag), live total (16.12.5 rule 4). */
export function RubricParametersForm<V>({
  form,
  basePath,
  disabled = false,
  noPreferredRequirements = false,
}: ParametersFormProps<V>) {
  const { t } = useTranslation();
  const listPath = `${basePath}.criteria`;
  const raw: unknown = form.getInputProps(listPath).value;
  const criteria = Array.isArray(raw) ? (raw as RubricCriterion[]) : [];

  const add = () => {
    // The form value type V is generic (StrategyConfig or WhatIfRequest); the item shape is RubricCriterion in both.
    form.insertListItem(listPath, { ...NEW_CRITERION } as Parameters<
      typeof form.insertListItem
    >[1]);
    const path = `${listPath}.${criteria.length}.key`;
    window.setTimeout(() => form.getInputNode(path)?.focus(), 0);
  };

  return (
    <Stack gap="md">
      {noPreferredRequirements && (
        <Alert
          color="blue"
          variant="light"
          role="note"
          icon={<IconInfoCircle aria-hidden="true" />}
        >
          {t('rubric.noPreferred')}
        </Alert>
      )}
      <Table.ScrollContainer minWidth={720}>
        <Table verticalSpacing="xs">
          <Table.Caption className="ecsp-visually-hidden">{t('rubric.caption')}</Table.Caption>
          <Table.Thead>
            <Table.Tr>
              <Table.Th scope="col">{t('rubric.key')}</Table.Th>
              <Table.Th scope="col">{t('rubric.label')}</Table.Th>
              <Table.Th scope="col">{t('rubric.description')}</Table.Th>
              <Table.Th scope="col">{t('rubric.weight')}</Table.Th>
              <Table.Th scope="col">
                <span className="ecsp-visually-hidden">{t('rubric.actions')}</span>
              </Table.Th>
            </Table.Tr>
          </Table.Thead>
          <Table.Tbody>
            {criteria.map((_, index) => {
              const n = index + 1;
              const row = `${listPath}.${index}`;
              return (
                <Table.Tr key={form.key(row)}>
                  <Table.Td miw={150}>
                    <TextInput
                      aria-label={t('rubric.keyOf', { n })}
                      ff="monospace"
                      disabled={disabled}
                      {...form.getInputProps(`${row}.key`)}
                    />
                  </Table.Td>
                  <Table.Td miw={150}>
                    <TextInput
                      aria-label={t('rubric.labelOf', { n })}
                      disabled={disabled}
                      {...form.getInputProps(`${row}.label`)}
                    />
                  </Table.Td>
                  <Table.Td miw={220}>
                    <Textarea
                      aria-label={t('rubric.descriptionOf', { n })}
                      autosize
                      minRows={1}
                      maxRows={4}
                      disabled={disabled}
                      {...form.getInputProps(`${row}.description`)}
                    />
                  </Table.Td>
                  <Table.Td miw={110}>
                    <NumberInput
                      aria-label={t('rubric.weightOf', { n })}
                      min={0}
                      max={100}
                      step={1}
                      allowDecimal={false}
                      allowNegative={false}
                      suffix=" %"
                      disabled={disabled}
                      {...form.getInputProps(`${row}.weightPct`)}
                    />
                  </Table.Td>
                  <Table.Td>
                    <ActionIcon
                      aria-label={t('rubric.remove', { n })}
                      color="red"
                      disabled={disabled}
                      onClick={() => form.removeListItem(listPath, index)}
                    >
                      <IconTrash size={16} aria-hidden="true" />
                    </ActionIcon>
                  </Table.Td>
                </Table.Tr>
              );
            })}
          </Table.Tbody>
        </Table>
      </Table.ScrollContainer>
      <Group justify="space-between" wrap="wrap">
        <Button
          variant="default"
          leftSection={<IconPlus size={16} aria-hidden="true" />}
          onClick={add}
          disabled={disabled}
        >
          {t('rubric.add')}
        </Button>
        <WeightTotal values={criteria.map((criterion) => criterion.weightPct)} />
      </Group>
    </Stack>
  );
}
