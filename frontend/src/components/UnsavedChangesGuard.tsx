import { useEffect, useRef } from 'react';
import { useTranslation } from 'react-i18next';
import { useBlocker } from 'react-router';
import { ConfirmModal } from './ConfirmModal';

export interface UnsavedChangesGuardProps {
  /** True while the guarded form is dirty. */
  when: boolean;
}

/**
 * Unsaved-changes guard of 16.7 (Settings page, posting form dialog): a navigation to another path while the form is
 * dirty opens "Discard unsaved changes?" with "Keep editing" / "Discard". Search-parameter changes are not blocked.
 */
export function UnsavedChangesGuard({ when }: UnsavedChangesGuardProps) {
  const { t } = useTranslation();
  // A ref, so a navigation right after a successful save (form just reset) is not blocked by a stale render.
  const dirty = useRef(when);
  useEffect(() => {
    dirty.current = when;
  }, [when]);
  const blocker = useBlocker(
    ({ currentLocation, nextLocation }) =>
      dirty.current && currentLocation.pathname !== nextLocation.pathname,
  );
  return (
    <ConfirmModal
      opened={blocker.state === 'blocked'}
      title={t('app.unsaved.title')}
      body={t('app.unsaved.body')}
      confirmLabel={t('app.unsaved.discard')}
      cancelLabel={t('app.unsaved.keep')}
      danger
      onConfirm={() => blocker.proceed?.()}
      onCancel={() => blocker.reset?.()}
    />
  );
}
