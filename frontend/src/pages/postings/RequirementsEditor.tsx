import { ActionIcon, Button, Group, SegmentedControl, Stack, Text, TextInput } from '@mantine/core';
import type { UseFormReturnType } from '@mantine/form';
import { IconPlus, IconTrash } from '@tabler/icons-react';
import { useTranslation } from 'react-i18next';
import type { CreatePostingCommand, RequirementDraft } from '@/api/generated/client/model';

export interface RequirementsEditorProps {
  form: UseFormReturnType<CreatePostingCommand>;
}

const NEW_REQUIREMENT: RequirementDraft = { id: null, text: '', kind: 'REQUIRED' };

/** Requirement rows in entry order: text, Required/Preferred, remove; "Add requirement" appends (no drag, WCAG 2.5.7). */
export function RequirementsEditor({ form }: RequirementsEditorProps) {
  const { t } = useTranslation();
  const rows = form.getValues().requirements;

  const add = () => {
    form.insertListItem('requirements', { ...NEW_REQUIREMENT });
    const path = `requirements.${rows.length}.text`;
    window.setTimeout(() => form.getInputNode(path)?.focus(), 0);
  };

  return (
    <Stack gap="sm">
      {rows.map((_, index) => {
        const n = index + 1;
        const row = `requirements.${index}`;
        return (
          <Group key={form.key(row)} gap="sm" align="flex-start" wrap="nowrap">
            <Text w={24} ta="right" pt={6} c="dimmed" size="sm" aria-hidden="true">
              {n}
            </Text>
            <TextInput
              aria-label={t('pages.postings.form.requirementLabel', { n })}
              style={{ flex: 1, minWidth: 0 }}
              {...form.getInputProps(`${row}.text`)}
            />
            <SegmentedControl
              aria-label={t('pages.postings.form.kindLabel', { n })}
              data={[
                { value: 'REQUIRED', label: t('requirementKind.REQUIRED') },
                { value: 'PREFERRED', label: t('requirementKind.PREFERRED') },
              ]}
              {...form.getInputProps(`${row}.kind`)}
            />
            <ActionIcon
              aria-label={t('pages.postings.form.removeRequirement', { n })}
              color="red"
              mt={2}
              disabled={rows.length <= 1}
              onClick={() => form.removeListItem('requirements', index)}
            >
              <IconTrash size={16} aria-hidden="true" />
            </ActionIcon>
          </Group>
        );
      })}
      <Group>
        <Button
          variant="default"
          leftSection={<IconPlus size={16} aria-hidden="true" />}
          onClick={add}
        >
          {t('pages.postings.form.addRequirement')}
        </Button>
      </Group>
      <Text size="sm" c="dimmed">
        {t('pages.postings.form.requiredHint')}
      </Text>
    </Stack>
  );
}
