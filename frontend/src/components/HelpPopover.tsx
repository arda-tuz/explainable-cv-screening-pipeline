import { ActionIcon, List, Popover, Stack, Text } from '@mantine/core';
import { IconHelp } from '@tabler/icons-react';
import { useTranslation } from 'react-i18next';

/** Help in the same header position on every screen (WCAG 3.2.6, 16.10.2). */
export function HelpPopover() {
  const { t } = useTranslation();
  return (
    <Popover position="bottom-end" shadow="md" withArrow width={320}>
      <Popover.Target>
        <ActionIcon aria-label={t('help.label')}>
          <IconHelp size={18} aria-hidden="true" />
        </ActionIcon>
      </Popover.Target>
      <Popover.Dropdown>
        <Stack gap="sm">
          <Text fw={600}>{t('help.title')}</Text>
          <List type="ordered" size="sm" spacing="xs">
            <List.Item>{t('help.step1')}</List.Item>
            <List.Item>{t('help.step2')}</List.Item>
            <List.Item>{t('help.step3')}</List.Item>
            <List.Item>{t('help.step4')}</List.Item>
          </List>
          <Text size="sm" c="dimmed">
            {t('help.privacy')}
          </Text>
        </Stack>
      </Popover.Dropdown>
    </Popover>
  );
}
