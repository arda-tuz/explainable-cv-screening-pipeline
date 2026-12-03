import { Alert, Button, PasswordInput, Stack, Text, Title } from '@mantine/core';
import { useForm } from '@mantine/form';
import { IconAlertCircle } from '@tabler/icons-react';
import { useQueryClient } from '@tanstack/react-query';
import { type CSSProperties, useRef, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useNavigate, useSearchParams } from 'react-router';
import { getSystemInfo } from '@/api/generated/client/ecsp';
import { ApiError } from '@/api/http';
import { clearToken, writeToken } from '@/app/authToken';
import { problemMessage } from '@/app/problem';
import { safeNext } from '@/app/safeNext';
import { useDocumentTitle } from '@/components/RouteFocus';

// The drawing on the sign-in page: lines of a CV. "bar" lines are hidden, "mark" lines are evidence, "gap" is space.
type SheetLine = { kind: 'bar' | 'line' | 'mark' | 'gap' | 'head'; width: string };
const LINES: SheetLine[] = [
  { kind: 'bar', width: '46%' },
  { kind: 'line', width: '30%' },
  { kind: 'gap', width: '0' },
  { kind: 'bar', width: '58%' },
  { kind: 'bar', width: '34%' },
  { kind: 'bar', width: '41%' },
  { kind: 'gap', width: '0' },
  { kind: 'head', width: '18%' },
  { kind: 'line', width: '92%' },
  { kind: 'mark', width: '64%' },
  { kind: 'line', width: '85%' },
  { kind: 'gap', width: '0' },
  { kind: 'head', width: '22%' },
  { kind: 'line', width: '78%' },
  { kind: 'line', width: '88%' },
  { kind: 'mark', width: '47%' },
  { kind: 'line', width: '70%' },
  { kind: 'gap', width: '0' },
  { kind: 'head', width: '14%' },
  { kind: 'mark', width: '36%' },
  { kind: 'line', width: '55%' },
];
const SHEET = LINES.map((line, order) => ({ ...line, order }));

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
    <main id="main" className="ecsp-login">
      {/* A CV as the pipeline leaves it: who it is from is under bars, what counts is marked. No real text. */}
      <div className="ecsp-login-art" aria-hidden="true">
        <div className="ecsp-login-sheet">
          {SHEET.map((line) => (
            <span
              key={line.order}
              data-kind={line.kind}
              style={{ width: line.width, '--ecsp-order': line.order } as CSSProperties}
            />
          ))}
        </div>
      </div>
      <form onSubmit={submit} noValidate className="ecsp-login-form">
        <Stack gap="xl">
          <Stack gap="md">
            <Title order={1} data-route-heading tabIndex={-1} className="ecsp-uncover">
              {t('pages.login.title')}
            </Title>
            <Text c="dimmed" maw="34ch">
              {t('pages.login.intro')}
            </Text>
          </Stack>
          <PasswordInput
            ref={inputRef}
            label={t('pages.login.tokenLabel')}
            autoComplete="current-password"
            required
            size="md"
            visibilityToggleButtonProps={{ 'aria-label': t('pages.login.showToken') }}
            {...form.getInputProps('token')}
          />
          {formError !== null && (
            <Alert color="red" icon={<IconAlertCircle aria-hidden="true" />} role="alert">
              {problemMessage(formError)}
            </Alert>
          )}
          <Button type="submit" size="md" loading={verifying} style={{ alignSelf: 'flex-start' }}>
            {t('pages.login.submit')}
          </Button>
        </Stack>
      </form>
    </main>
  );
}
