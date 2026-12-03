import { Box } from '@mantine/core';
import { useTranslation } from 'react-i18next';

export interface EvidenceQuoteProps {
  text: string;
}

/** A line quoted from the CV (16.11.3): reading serif under the mark, plain text (R-FE-7). */
export function EvidenceQuote({ text }: EvidenceQuoteProps) {
  const { t } = useTranslation();
  return (
    <Box component="blockquote" m={0} className="ecsp-reading ecsp-evidence">
      <span className="ecsp-visually-hidden">{t('evidence.quoteLabel')}</span>
      <span className="ecsp-mark">{text}</span>
    </Box>
  );
}
