import { Alert, Code, List } from '@mantine/core';
import { IconAlertCircle } from '@tabler/icons-react';
import { forwardRef } from 'react';
import { useTranslation } from 'react-i18next';
import type { FieldError } from '@/api/http';

export interface FormErrorAlertProps {
  errors: FieldError[];
  /** Heading of the alert; the default suits a form that saves. */
  title?: string;
}

/**
 * Form-level alert of the applyFieldErrors algorithm (16.9 step 5): one bullet per whole-object violation, the server's
 * `message` followed by its code in mono. Focusable so a failed save can move focus here (step 6).
 */
export const FormErrorAlert = forwardRef<HTMLDivElement, FormErrorAlertProps>(
  function FormErrorAlert({ errors, title }, ref) {
    const { t } = useTranslation();
    if (errors.length === 0) return null;
    return (
      <Alert
        ref={ref}
        tabIndex={-1}
        color="red"
        role="alert"
        icon={<IconAlertCircle aria-hidden="true" />}
        title={title ?? t('errors.formTitle')}
      >
        <List size="sm" spacing={4}>
          {errors.map((error) => (
            <List.Item key={`${error.field}:${error.errorCode}:${error.message}`}>
              {error.message} <Code>{error.errorCode}</Code>
            </List.Item>
          ))}
        </List>
      </Alert>
    );
  },
);
