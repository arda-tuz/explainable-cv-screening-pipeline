import { Anchor, Badge, Breadcrumbs, Group, Skeleton, Stack, Text, Title } from '@mantine/core';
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
      <ul className="ecsp-sections">
        {SECTIONS.map((section) => (
          <li key={section.to}>
            <NavLink to={section.to} className="ecsp-section-link" viewTransition>
              {t(section.labelKey)}
            </NavLink>
          </li>
        ))}
      </ul>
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
    <Stack gap="xl">
      <header className="ecsp-posting-head">
        <Breadcrumbs separator="/" aria-label={t('app.posting.breadcrumb')} component="nav">
          <Anchor component={Link} to="/postings" size="sm" viewTransition>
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
        <Group justify="space-between" align="flex-end" wrap="wrap" gap="md" mt="sm">
          {posting.data === undefined ? (
            <Skeleton width={420} height={52} />
          ) : (
            <Title order={1} className="ecsp-uncover" style={{ overflowWrap: 'anywhere' }}>
              {posting.data.title}
            </Title>
          )}
          {posting.data !== undefined && (
            <Group gap="xs" wrap="nowrap" pb={6}>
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
        {posting.data === undefined ? <Skeleton width={280} height={24} mt="lg" /> : <SectionNav />}
      </header>
      <Outlet />
    </Stack>
  );
}
