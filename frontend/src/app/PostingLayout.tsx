import {
  Anchor,
  Badge,
  Box,
  Breadcrumbs,
  Group,
  Skeleton,
  Stack,
  Text,
  Title,
} from '@mantine/core';
import { useTranslation } from 'react-i18next';
import { Link, NavLink, Outlet, useParams } from 'react-router';
import { useGetPosting } from '@/api/generated/client/ecsp';
import { ApiError } from '@/api/http';
import { ErrorState } from '@/components/ErrorState';
import { NotFoundView } from './NotFoundPage';
import { parseRouteId } from './routeIds';

const SECTIONS = [
  { to: 'upload', labelKey: 'app.posting.upload' },
  { to: 'ranking', labelKey: 'app.posting.ranking' },
  { to: 'settings', labelKey: 'app.posting.settings' },
] as const;

function SectionNav() {
  const { t } = useTranslation();
  return (
    <nav aria-label={t('app.posting.sections')}>
      <Group component="ul" gap="lg" m={0} p={0} style={{ listStyle: 'none' }} wrap="wrap">
        {SECTIONS.map((section) => (
          <li key={section.to}>
            <NavLink to={section.to} style={{ textDecoration: 'none' }}>
              {({ isActive }) => (
                <Text
                  component="span"
                  fw={isActive ? 600 : 400}
                  c={isActive ? 'var(--mantine-color-anchor)' : 'var(--ecsp-text-secondary)'}
                  pb={6}
                  style={{
                    display: 'inline-block',
                    borderBottom: isActive
                      ? '2px solid var(--mantine-primary-color-filled)'
                      : '2px solid transparent',
                  }}
                >
                  {t(section.labelKey)}
                </Text>
              )}
            </NavLink>
          </li>
        ))}
      </Group>
    </nav>
  );
}

/** Header of `/postings/:postingId/*`: breadcrumbs, h1, strategy badge, section nav, child page (16.10.3). */
export function PostingLayout() {
  const { t } = useTranslation();
  const postingId = parseRouteId(useParams().postingId);
  const posting = useGetPosting(postingId ?? 0, { query: { enabled: postingId !== null } });

  if (postingId === null) return <NotFoundView />;
  if (posting.isError) {
    if (posting.error instanceof ApiError && posting.error.status === 404) {
      return <NotFoundView text={t('app.notFound.posting', { id: postingId })} />;
    }
    return <ErrorState error={posting.error} onRetry={() => void posting.refetch()} />;
  }

  return (
    <Stack gap="lg">
      <Stack gap="sm">
        <Breadcrumbs separator="/" aria-label={t('app.posting.breadcrumb')} component="nav">
          <Anchor component={Link} to="/postings" size="sm">
            {t('nav.postings')}
          </Anchor>
          {posting.data === undefined ? (
            <Skeleton width={160} height={16} />
          ) : (
            <Text size="sm" aria-current="page">
              {posting.data.title}
            </Text>
          )}
        </Breadcrumbs>
        <Group justify="space-between" align="center" wrap="wrap" gap="md">
          {posting.data === undefined ? (
            <Skeleton width={320} height={32} />
          ) : (
            <Title order={1} style={{ overflowWrap: 'anywhere' }}>
              {posting.data.title}
            </Title>
          )}
          {posting.data !== undefined && (
            <Group gap="xs" wrap="nowrap">
              <Text size="sm" c="dimmed">
                {t('app.posting.strategy')}
              </Text>
              <Badge
                component={Link}
                to="settings"
                variant="light"
                style={{ cursor: 'pointer' }}
                tt="none"
              >
                {posting.data.strategyLabel}
              </Badge>
            </Group>
          )}
        </Group>
        {posting.data === undefined ? <Skeleton width={280} height={24} /> : <SectionNav />}
      </Stack>
      <Box style={{ borderTop: '1px solid var(--ecsp-border-subtle)' }} pt="lg">
        <Outlet />
      </Box>
    </Stack>
  );
}
