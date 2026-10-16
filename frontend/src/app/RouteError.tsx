import { Container } from '@mantine/core';
import { isRouteErrorResponse, useRouteError } from 'react-router';
import { ErrorState } from '@/components/ErrorState';
import { NotFoundView } from './NotFoundPage';

/** Router errorElement: 404 responses render the Not-found view, anything else an inline error (16.3). */
export function RouteError() {
  const error = useRouteError();
  return (
    <Container size="xl" px={{ base: 'lg', xs: 'xl' }} py="xl">
      {isRouteErrorResponse(error) && error.status === 404 ? (
        <NotFoundView />
      ) : (
        <ErrorState error={error} onRetry={() => window.location.reload()} />
      )}
    </Container>
  );
}
