import { Alert, Button, Center, Paper, PasswordInput, Stack, Text, Title } from '@mantine/core';
import { useForm } from '@mantine/form';
import { IconAlertCircle } from '@tabler/icons-react';
import { useQueryClient } from '@tanstack/react-query';
import { useRef, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useNavigate, useSearchParams } from 'react-router';
import { getSystemInfo } from '@/api/generated/client/ecsp';
import { ApiError } from '@/api/http';
import { clearToken, writeToken } from '@/app/authToken';
import { problemMessage } from '@/app/problem';
import { safeNext } from '@/app/safeNext';
import { useDocumentTitle } from '@/components/RouteFocus';

/** Token entry (16.12.1): stores the candidate token, verifies it with GET /api/system/info (200 valid, 401 invalid). */
export function Component() {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const [params] = useSearchParams();
  const [formError, setFormError] = useState<unknown>(null);
  const [verifying, setVerifying] = useState(false);
  const inputRef = useRef<HTMLInputElement>(null);
  useDocumentTitle(t('app.title.login'));

  const form = useForm({
    mode: 'controlled',
    initialValues: { token: '' },
    validate: { token: (value) => (value.trim() === '' ? t('pages.login.required') : null) },
  });

  const submit = form.onSubmit(async ({ token }) => {
    setFormError(null);
    setVerifying(true);
    writeToken(token.trim());
    try {
      await getSystemInfo();
      queryClient.clear();
      void navigate(safeNext(params.get('next')), { replace: true });
    } catch (error) {
      clearToken();
      if (error instanceof ApiError && error.status === 401) {
        form.setFieldError('token', t('pages.login.rejected'));
        inputRef.current?.focus();
      } else {
        setFormError(error);
      }
    } finally {
      setVerifying(false);
    }
  });

  return (
    <Center mih="100vh" p="lg" component="main" id="main">
      <Paper withBorder p="xl" maw={420} w="100%">
        <form onSubmit={submit} noValidate>
          <Stack gap="lg">
            <Stack gap="xs">
              <Title order={1} data-route-heading tabIndex={-1}>
                {t('pages.login.title')}
              </Title>
              <Text c="dimmed">{t('pages.login.intro')}</Text>
            </Stack>
            <PasswordInput
              ref={inputRef}
              label={t('pages.login.tokenLabel')}
              autoComplete="current-password"
              required
              visibilityToggleButtonProps={{ 'aria-label': t('pages.login.showToken') }}
              {...form.getInputProps('token')}
            />
            {formError !== null && (
              <Alert color="red" icon={<IconAlertCircle aria-hidden="true" />} role="alert">
                {problemMessage(formError)}
              </Alert>
            )}
            <Button type="submit" loading={verifying} style={{ alignSelf: 'flex-end' }}>
              {t('pages.login.submit')}
            </Button>
          </Stack>
        </form>
      </Paper>
    </Center>
  );
}
