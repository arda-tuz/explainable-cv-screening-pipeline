import {
  ActionIcon,
  Alert,
  Anchor,
  AppShell,
  Box,
  Burger,
  Button,
  Drawer,
  Group,
  Menu,
  Stack,
  Text,
} from '@mantine/core';
import { useDisclosure } from '@mantine/hooks';
import { IconAlertTriangle, IconCheck, IconPalette } from '@tabler/icons-react';
import { useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { Link, Outlet, useLocation, useNavigate } from 'react-router';
import { piiDetectorLabel } from '@/components/DetectorChip';
import { HelpPopover } from '@/components/HelpPopover';
import { RouteFocus } from '@/components/RouteFocus';
import { SkipLink } from '@/components/SkipLink';
import { SystemInfoBar, SystemInfoButton, useSystemInfo } from '@/components/SystemInfoBar';
import { useThemeChoice } from '@/theme/ThemeChoice';
import { THEME_NAMES } from '@/theme/themes';
import { clearToken } from './authToken';

/** The viewer picks one of the looks of 16.13; the choice lasts for the browser tab (ThemeChoice). */
function ThemeSwitch() {
  const { t } = useTranslation();
  const { name, choose } = useThemeChoice();
  return (
    <Menu position="bottom-end" withinPortal>
      <Menu.Target>
        <ActionIcon aria-label={t('app.theme.label')}>
          <IconPalette size={18} aria-hidden="true" />
        </ActionIcon>
      </Menu.Target>
      <Menu.Dropdown>
        <Menu.Label>{t('app.theme.label')}</Menu.Label>
        {THEME_NAMES.map((theme) => (
          <Menu.Item
            key={theme}
            // Mantine fixes the role of a menu item, so the chosen theme is named with aria-current
            aria-current={theme === name ? 'true' : undefined}
            data-theme-name={theme}
            leftSection={
              <IconCheck
                size={16}
                aria-hidden="true"
                style={{ visibility: theme === name ? 'visible' : 'hidden' }}
              />
            }
            onClick={() => choose(theme)}
          >
            {t(`app.theme.${theme}`)}
          </Menu.Item>
        ))}
      </Menu.Dropdown>
    </Menu>
  );
}

function useSignOut() {
  const qc = useQueryClient();
  const navigate = useNavigate();
  return () => {
    clearToken();
    qc.clear();
    void navigate('/login');
  };
}

/** Degraded anonymization banner under the header (16.10.2): only while `nerAvailable` is false; not dismissible. */
function DegradedBanner() {
  const { t } = useTranslation();
  const { data } = useSystemInfo();
  if (data === undefined || data.nerAvailable) return null;
  const detectors = data.unavailableDetectors.map((id) => piiDetectorLabel(t, id)).join(', ');
  return (
    <Alert
      color="orange"
      variant="light"
      role="alert"
      radius={0}
      icon={<IconAlertTriangle aria-hidden="true" />}
      title={t('header.nerBannerTitle')}
    >
      {t('header.nerBannerText')}
      {detectors !== '' && ` ${t('header.nerBannerDetectors', { detectors })}`}
    </Alert>
  );
}

/** AppShell with header, skip link, route focus and the page outlet (16.10). */
export function AppLayout() {
  const { t } = useTranslation();
  const { pathname } = useLocation();
  const [menuOpened, menu] = useDisclosure(false);
  const signOut = useSignOut();
  const onPostings = pathname.startsWith('/postings') || pathname.startsWith('/applications/');

  return (
    <AppShell header={{ height: 56 }} padding={0}>
      <AppShell.Header className="ecsp-band" withBorder={false}>
        <SkipLink />
        <Group
          className="ecsp-band-inner"
          h="100%"
          px="var(--ecsp-gutter)"
          justify="space-between"
          wrap="nowrap"
        >
          <Group gap="xl" wrap="nowrap">
            <Anchor
              component={Link}
              to="/postings"
              viewTransition
              aria-label={t('app.homeLabel')}
              underline="never"
              c="inherit"
            >
              <Group gap="sm" wrap="nowrap">
                <span className="ecsp-glyph" aria-hidden="true" />
                <Text className="ecsp-brand" lh={1}>
                  {t('app.name')}
                </Text>
                <Text size="sm" c="dimmed" visibleFrom="md">
                  {t('app.tagline')}
                </Text>
              </Group>
            </Anchor>
            <nav aria-label={t('nav.main')}>
              <Anchor
                component={Link}
                to="/postings"
                viewTransition
                aria-current={onPostings ? 'page' : undefined}
                fw={onPostings ? 600 : 400}
                size="sm"
              >
                {t('nav.postings')}
              </Anchor>
            </nav>
          </Group>
          <Group gap="sm" wrap="nowrap" visibleFrom="sm">
            <SystemInfoBar />
            <SystemInfoButton />
            <HelpPopover />
            <ThemeSwitch />
            <Button
              variant="subtle"
              onClick={signOut}
              // its label ends on the right edge of the page, like everything under the band
              style={{ marginInlineEnd: 'calc(var(--button-padding-x) * -1)' }}
            >
              {t('app.signOut')}
            </Button>
          </Group>
          <Burger
            hiddenFrom="sm"
            opened={menuOpened}
            onClick={menu.toggle}
            aria-label={t('app.openMenu')}
            size="sm"
          />
        </Group>
      </AppShell.Header>
      <Drawer
        opened={menuOpened}
        onClose={menu.close}
        position="right"
        size="xs"
        title={t('app.menuTitle')}
        hiddenFrom="sm"
      >
        <Stack gap="md" align="flex-start">
          <SystemInfoBar />
          <Group gap="sm">
            <SystemInfoButton />
            <HelpPopover />
            <ThemeSwitch />
          </Group>
          <Button variant="subtle" onClick={signOut}>
            {t('app.signOut')}
          </Button>
        </Stack>
      </Drawer>
      <AppShell.Main id="main" tabIndex={-1} style={{ outline: 'none' }}>
        <DegradedBanner />
        {/* Full width (16.10.1): pages place their own regions; reading text keeps ~68ch (.ecsp-reading). */}
        <Box className="ecsp-page">
          <Outlet />
        </Box>
      </AppShell.Main>
      <RouteFocus />
    </AppShell>
  );
}
