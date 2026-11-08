import { Box } from '@mantine/core';
import { useTranslation } from 'react-i18next';

export interface EvidenceQuoteProps {
  text: string;
}

/** A line quoted from the CV (16.11.3): reading serif, a rule on the left, plain text (R-FE-7). */
export function EvidenceQuote({ text }: EvidenceQuoteProps) {
  const { t } = useTranslation();
  return (
    <Box
      component="blockquote"
      m={0}
      pl="sm"
      className="ecsp-reading"
      style={{ borderLeft: '3px solid var(--mantine-color-default-border)', fontSize: '1rem' }}
    >
      <span className="ecsp-visually-hidden">{t('evidence.quoteLabel')}</span>
      {text}
    </Box>
  );
}
