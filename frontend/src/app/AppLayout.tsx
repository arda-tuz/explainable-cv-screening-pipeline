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
  Stack,
  Text,
  useComputedColorScheme,
  useMantineColorScheme,
} from '@mantine/core';
import { useDisclosure } from '@mantine/hooks';
import { IconAlertTriangle, IconMoon, IconSun } from '@tabler/icons-react';
import { useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { Link, Outlet, useLocation, useNavigate } from 'react-router';
import { piiDetectorLabel } from '@/components/DetectorChip';
import { HelpPopover } from '@/components/HelpPopover';
import { RouteFocus } from '@/components/RouteFocus';
import { SkipLink } from '@/components/SkipLink';
import { SystemInfoBar, SystemInfoButton, useSystemInfo } from '@/components/SystemInfoBar';
import { clearToken } from './authToken';

function ColorSchemeToggle() {
  const { t } = useTranslation();
  const { setColorScheme } = useMantineColorScheme();
  const scheme = useComputedColorScheme('light', { getInitialValueInEffect: true });
  const dark = scheme === 'dark';
  return (
    <ActionIcon
      aria-label={dark ? t('app.switchToLight') : t('app.switchToDark')}
      onClick={() => setColorScheme(dark ? 'light' : 'dark')}
    >
      {dark ? <IconSun size={18} aria-hidden="true" /> : <IconMoon size={18} aria-hidden="true" />}
    </ActionIcon>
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
      <AppShell.Header>
        <SkipLink />
        <Group h="100%" px={{ base: 'lg', xs: 'xl' }} justify="space-between" wrap="nowrap">
          <Group gap="xl" wrap="nowrap">
            <Anchor
              component={Link}
              to="/postings"
              aria-label={t('app.homeLabel')}
              underline="never"
              c="inherit"
            >
              <Group gap="sm" wrap="nowrap">
                <Text fw={700} size="lg">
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
            <ColorSchemeToggle />
            <Button variant="subtle" onClick={signOut}>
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
            <ColorSchemeToggle />
          </Group>
          <Button variant="subtle" onClick={signOut}>
            {t('app.signOut')}
          </Button>
        </Stack>
      </Drawer>
      <AppShell.Main id="main" tabIndex={-1} style={{ outline: 'none' }}>
        <DegradedBanner />
        {/* Full width (16.10.1): pages place their own regions; reading text keeps ~68ch (.ecsp-reading). */}
        <Box px={{ base: 'lg', sm: 'xl', lg: '2.5rem' }} py="xl">
          <Outlet />
        </Box>
      </AppShell.Main>
      <RouteFocus />
    </AppShell>
  );
}
