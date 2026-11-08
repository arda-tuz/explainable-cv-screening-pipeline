import {
  Button,
  Group,
  Modal,
  NumberInput,
  Stack,
  Textarea,
  TextInput,
  Title,
} from '@mantine/core';
import { schemaResolver, useForm } from '@mantine/form';
import { useQueryClient } from '@tanstack/react-query';
import { useEffect, useRef, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useNavigate } from 'react-router';
import { useCreatePosting, useGetPosting, useUpdatePosting } from '@/api/generated/client/ecsp';
import type { CreatePostingCommand } from '@/api/generated/client/model';
import { CreatePostingBody } from '@/api/generated/zod/ecsp.zod';
import { ApiError, type FieldError } from '@/api/http';
import { invalidatePosting } from '@/app/invalidate';
import { applyFieldErrors, notify, notifyError } from '@/app/problem';
import { ConfirmModal } from '@/components/ConfirmModal';
import { ErrorState } from '@/components/ErrorState';
import { FormErrorAlert } from '@/components/FormErrorAlert';
import { LoadingState } from '@/components/LoadingState';
import { UnsavedChangesGuard } from '@/components/UnsavedChangesGuard';
import { RequirementsEditor } from './RequirementsEditor';

const EMPTY: CreatePostingCommand = {
  title: '',
  description: '',
  minYearsExperience: 0,
  requirements: [{ id: null, text: '', kind: 'REQUIRED' }],
};

export interface PostingFormModalProps {
  /** `'new'` = create mode, a posting id = edit mode, null = closed. */
  target: 'new' | number | null;
  onClose(): void;
}

/** Create / edit dialog of a posting (16.12.2); the strategy is not part of it (Java default on create). */
export function PostingFormModal({ target, onClose }: PostingFormModalProps) {
  const { t } = useTranslation();
  const qc = useQueryClient();
  const navigate = useNavigate();
  const editId = typeof target === 'number' ? target : null;
  const [formErrors, setFormErrors] = useState<FieldError[]>([]);
  const [confirmDiscard, setConfirmDiscard] = useState(false);
  const alertRef = useRef<HTMLDivElement>(null);

  const posting = useGetPosting(editId ?? 0, { query: { enabled: editId !== null } });
  const create = useCreatePosting({ mutation: { meta: { handlesErrors: true } } });
  const update = useUpdatePosting({ mutation: { meta: { handlesErrors: true } } });

  const form = useForm<CreatePostingCommand>({
    mode: 'controlled',
    initialValues: EMPTY,
    validate: schemaResolver(CreatePostingBody, { sync: true }),
  });

  // biome-ignore lint/correctness/useExhaustiveDependencies: reinitialise only when the dialog target or server data changes
  useEffect(() => {
    setFormErrors([]);
    if (target === 'new') {
      form.setValues(EMPTY);
      form.resetDirty(EMPTY);
    } else if (editId !== null && posting.data !== undefined) {
      const values: CreatePostingCommand = {
        title: posting.data.title,
        description: posting.data.description,
        minYearsExperience: posting.data.minYearsExperience,
        requirements: posting.data.requirements.map((r) => ({
          id: r.id,
          text: r.text,
          kind: r.kind,
        })),
      };
      form.setValues(values);
      form.resetDirty(values);
    }
    form.clearErrors();
  }, [target, posting.data]);

  const dirty = target !== null && form.isDirty();

  const requestClose = () => {
    if (dirty) setConfirmDiscard(true);
    else onClose();
  };

  const submit = form.onSubmit(async (values) => {
    setFormErrors([]);
    try {
      if (editId === null) {
        const created = await create.mutateAsync({ data: values });
        form.resetDirty(values);
        await invalidatePosting(qc, created.id);
        void navigate(`/postings/${created.id}/upload`);
      } else {
        await update.mutateAsync({ postingId: editId, data: values });
        form.resetDirty(values);
        await invalidatePosting(qc, editId);
        notify('success', t('pages.postings.saved'), null);
        onClose();
      }
    } catch (error) {
      if (error instanceof ApiError && error.status === 422) {
        const rest = applyFieldErrors(form, error);
        setFormErrors(rest);
        if (rest.length > 0 && error.fieldErrors.length === rest.length) {
          window.setTimeout(() => alertRef.current?.focus(), 0);
        }
      } else {
        notifyError(error);
      }
    }
  });

  const loadingEdit = editId !== null && posting.isPending;

  return (
    <>
      <Modal
        opened={target !== null}
        onClose={requestClose}
        size="xl"
        closeOnClickOutside={!dirty}
        title={
          editId === null
            ? t('pages.postings.form.createTitle')
            : t('pages.postings.form.editTitle')
        }
        closeButtonProps={{ 'aria-label': t('app.close') }}
      >
        {loadingEdit && <LoadingState variant="text" rows={6} />}
        {editId !== null && posting.isError && (
          <ErrorState error={posting.error} onRetry={() => void posting.refetch()} />
        )}
        {!loadingEdit && !(editId !== null && posting.isError) && (
          <form onSubmit={submit} noValidate>
            <Stack gap="lg">
              <TextInput
                label={t('pages.postings.form.title')}
                required
                {...form.getInputProps('title')}
              />
              <Textarea
                label={t('pages.postings.form.description')}
                autosize
                minRows={3}
                maxRows={10}
                {...form.getInputProps('description')}
              />
              <NumberInput
                label={t('pages.postings.form.minYears')}
                description={t('pages.postings.form.minYearsHint')}
                min={0}
                max={50}
                step={0.5}
                decimalScale={1}
                allowNegative={false}
                maw={260}
                {...form.getInputProps('minYearsExperience')}
              />
              <Stack gap="sm">
                <Title order={3}>{t('pages.postings.form.requirementsHeading')}</Title>
                <RequirementsEditor form={form} />
              </Stack>
              <FormErrorAlert ref={alertRef} errors={formErrors} />
              <Group justify="flex-end" gap="sm">
                <Button variant="default" onClick={requestClose}>
                  {t('app.cancel')}
                </Button>
                <Button type="submit" loading={create.isPending || update.isPending}>
                  {editId === null
                    ? t('pages.postings.form.create')
                    : t('pages.postings.form.save')}
                </Button>
              </Group>
            </Stack>
          </form>
        )}
      </Modal>
      <ConfirmModal
        opened={confirmDiscard}
        title={t('app.unsaved.title')}
        body={t('app.unsaved.body')}
        confirmLabel={t('app.unsaved.discard')}
        cancelLabel={t('app.unsaved.keep')}
        danger
        onConfirm={() => {
          setConfirmDiscard(false);
          form.resetDirty();
          onClose();
        }}
        onCancel={() => setConfirmDiscard(false)}
      />
      <UnsavedChangesGuard when={dirty} />
    </>
  );
}
