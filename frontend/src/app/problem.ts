import type { UseFormReturnType } from '@mantine/form';
import { notifications } from '@mantine/notifications';
import { createElement, type ReactNode } from 'react';
import { ApiError, type FieldError } from '@/api/http';
import i18n from '@/i18n';
import { type FieldPathOptions, toFormPath } from './fieldErrors';

/** Notification colours and durations of 16.9. */
const COLOR = { success: 'green', info: 'blue', warning: 'orange', error: 'red' } as const;
const AUTO_CLOSE = { success: 5000, info: 6000, warning: 8000, error: 10000 } as const;

type Tone = keyof typeof COLOR;

export function notify(tone: Tone, title: ReactNode, message: ReactNode): void {
  notifications.show({
    color: COLOR[tone],
    autoClose: AUTO_CLOSE[tone],
    withCloseButton: true,
    closeButtonProps: { 'aria-label': i18n.t('errors.closeNotification') },
    title,
    message,
  });
}

function mono(text: string): ReactNode {
  return createElement(
    'span',
    { style: { fontFamily: 'var(--mantine-font-family-monospace)', fontSize: '0.8125rem' } },
    text,
  );
}

/** `detail` followed by the error code (and the request id for a 5xx) in mono font, as 16.9 prescribes. */
export function problemMessage(error: unknown): ReactNode {
  if (!(error instanceof ApiError)) return i18n.t('app.unexpectedErrorText');
  if (error.status === 0) return i18n.t('errors.transport.network');
  if (error.problem === null) {
    if (error.status === 413) return i18n.t('errors.transport.tooLarge');
    if (error.status >= 500) return i18n.t('errors.transport.server');
    return error.message;
  }
  const lines: ReactNode[] = [error.problem.detail];
  const codes = [error.problem.errorCode];
  if (error.status >= 500) {
    codes.push(i18n.t('app.requestId', { requestId: error.problem.requestId }));
  }
  lines.push(mono(codes.join(' · ')));
  return createElement(
    'span',
    { style: { display: 'flex', flexDirection: 'column', gap: '0.25rem' } },
    ...lines.map((line, index) => createElement('span', { key: index }, line)),
  );
}

/** Title of an error for notifications and ErrorState. */
export function problemTitle(error: unknown): string {
  if (!(error instanceof ApiError)) return i18n.t('app.unexpectedError');
  if (error.status === 0) return i18n.t('errors.transport.networkTitle');
  if (error.status === 409) return i18n.t('errors.actionNotPossible');
  if (error.problem !== null) return error.problem.title;
  if (error.status >= 500) return i18n.t('errors.transport.serverTitle');
  return i18n.t('errors.requestFailed');
}

/** Mutation error fallback (16.9); 401 is answered by the redirect of 16.6 and shows nothing. */
export function notifyError(error: unknown): void {
  if (error instanceof ApiError && error.status === 401) return;
  const warning =
    error instanceof ApiError &&
    (error.status === 409 || (error.status === 503 && error.errorCode === 'ERR-SERVER-STOPPING'));
  notify(warning ? 'warning' : 'error', problemTitle(error), problemMessage(error));
}

function valueAt(values: unknown, path: string): unknown {
  let current: unknown = values;
  for (const segment of path.split('.')) {
    if (current === null || typeof current !== 'object') return undefined;
    current = (current as Record<string, unknown>)[segment];
  }
  return current;
}

function isFieldValue(value: unknown): boolean {
  return (
    typeof value === 'string' ||
    typeof value === 'number' ||
    typeof value === 'boolean' ||
    (Array.isArray(value) && value.every((item) => typeof item === 'string'))
  );
}

/**
 * Maps `fieldErrors` into a Mantine form (16.9 algorithm, steps 1-6). Returns the entries that belong to the form-level
 * alert (whole-object rules and unknown paths), in server order. Focus goes to the first field that received an error;
 * when none did, the caller focuses its form-level alert (step 6).
 */
// biome-ignore lint/suspicious/noExplicitAny: Mantine forms of any value shape (posting, strategy, review, what-if)
export function applyFieldErrors<V extends Record<string, any>>(
  form: UseFormReturnType<V>,
  error: unknown,
  options: FieldPathOptions = {},
): FieldError[] {
  if (!(error instanceof ApiError)) return [];
  const values = form.getValues();
  const formLevel: FieldError[] = [];
  let firstField: string | null = null;
  for (const entry of error.fieldErrors) {
    let path = toFormPath(entry.field, options);
    const lastDot = path.lastIndexOf('.');
    if (lastDot > 0 && /^\d+$/.test(path.slice(lastDot + 1))) {
      const parent = valueAt(values, path.slice(0, lastDot));
      if (Array.isArray(parent) && parent.every((item) => typeof item === 'string')) {
        path = path.slice(0, lastDot);
      }
    }
    if (isFieldValue(valueAt(values, path))) {
      form.setFieldError(path, entry.message);
      firstField ??= path;
    } else {
      formLevel.push(entry);
    }
  }
  if (firstField !== null) form.getInputNode(firstField)?.focus();
  return formLevel;
}
