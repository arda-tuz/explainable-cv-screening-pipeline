import { JsonViewer } from '@mantine/code-highlight';
import { Code, Stack, Text } from '@mantine/core';
import { useTranslation } from 'react-i18next';

export interface JsonPanelProps {
  title: string;
  /** A parsed value, or a JSON string from the server (P5: parsed for display, raw text on failure). */
  value: unknown;
  defaultExpandDepth?: number;
}

// Token colours instead of the stock rainbow palette, which misses 4.5:1 on the viewer background (tokens.css).
const jsonClassNames = {
  root: 'ecsp-json',
  key: 'ecsp-json-key',
  value: 'ecsp-json-value',
  bracket: 'ecsp-json-bracket',
  type: 'ecsp-json-type',
  size: 'ecsp-json-muted',
  ellipsis: 'ecsp-json-muted',
  toggle: 'ecsp-json-muted',
  copyButton: 'ecsp-json-muted',
  lineNumbers: 'ecsp-json-muted',
  control: 'ecsp-json-control',
};

function parse(value: unknown): { ok: true; data: unknown } | { ok: false; raw: string } {
  if (typeof value !== 'string') return { ok: true, data: value };
  try {
    return { ok: true, data: JSON.parse(value) };
  } catch {
    return { ok: false, raw: value };
  }
}

/** Read-only JSON tree of a stored document or an LLM response (16.11.3). */
export function JsonPanel({ title, value, defaultExpandDepth = 2 }: JsonPanelProps) {
  const { t } = useTranslation();
  const parsed = parse(value);
  if (!parsed.ok) {
    return (
      <Stack gap={4}>
        <Text size="sm" c="dimmed">
          {t('json.notValid')}
        </Text>
        <Code block>{parsed.raw}</Code>
      </Stack>
    );
  }
  return (
    <JsonViewer
      value={parsed.data}
      rootName={title}
      defaultExpandDepth={defaultExpandDepth}
      collapseStringsAfterLength={160}
      withCopyButton
      fontSize="sm"
      classNames={jsonClassNames}
    />
  );
}
