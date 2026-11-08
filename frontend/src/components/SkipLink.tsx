import { Anchor } from '@mantine/core';
import { useTranslation } from 'react-i18next';

/** First focusable element of every page; visible only on focus (16.10.4, WCAG 2.4.1). */
export function SkipLink() {
  const { t } = useTranslation();
  return (
    <Anchor
      href="#main"
      onClick={(event) => {
        event.preventDefault();
        document.getElementById('main')?.focus();
      }}
      style={{ position: 'absolute', left: '-10000px', top: 'auto' }}
      onFocus={(event) => {
        Object.assign(event.currentTarget.style, { left: '8px', top: '8px', zIndex: '1000' });
      }}
      onBlur={(event) => {
        Object.assign(event.currentTarget.style, { left: '-10000px', top: 'auto' });
      }}
      p="sm"
      bg="var(--mantine-color-body)"
      fw={600}
    >
      {t('app.skipToMain')}
    </Anchor>
  );
}
