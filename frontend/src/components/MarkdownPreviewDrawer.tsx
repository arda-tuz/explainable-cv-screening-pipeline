import { Box, Button, Drawer, Group } from '@mantine/core';
import { useTranslation } from 'react-i18next';
import Markdown from 'react-markdown';
import remarkGfm from 'remark-gfm';
import { LoadingState } from './LoadingState';

export interface MarkdownPreviewDrawerProps {
  opened: boolean;
  title: string;
  markdown: string | null;
  loading: boolean;
  onClose(): void;
  onDownload(): void;
}

/** Preview of a backend-produced Markdown export (16.11.3): no raw HTML is rendered (R-FE-7). */
export function MarkdownPreviewDrawer({
  opened,
  title,
  markdown,
  loading,
  onClose,
  onDownload,
}: MarkdownPreviewDrawerProps) {
  const { t } = useTranslation();
  return (
    <Drawer
      opened={opened}
      onClose={onClose}
      position="right"
      size="xl"
      title={title}
      closeButtonProps={{ 'aria-label': t('app.close') }}
    >
      <Group justify="flex-end" mb="md">
        <Button onClick={onDownload} disabled={markdown === null}>
          {t('export.download')}
        </Button>
      </Group>
      {loading || markdown === null ? (
        <LoadingState variant="text" rows={8} />
      ) : (
        <Box className="ecsp-reading ecsp-markdown" style={{ maxWidth: 'none' }}>
          <Markdown remarkPlugins={[remarkGfm]} skipHtml>
            {markdown}
          </Markdown>
        </Box>
      )}
    </Drawer>
  );
}
