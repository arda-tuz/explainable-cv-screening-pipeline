import './app/zodConfig'; // before any Zod schema is created (CSP: no eval)
import '@fontsource-variable/instrument-sans/wdth.css'; // weight and width axes (16.13.4)
import '@fontsource-variable/jetbrains-mono';
import '@fontsource-variable/source-serif-4/opsz.css'; // weight and optical size axes
import '@mantine/core/styles.css'; // must be the first Mantine style sheet
import '@mantine/charts/styles.css';
import '@mantine/code-highlight/styles.css';
import '@mantine/dropzone/styles.css';
import '@mantine/notifications/styles.css';
import './theme/tokens.css'; // app tokens after all Mantine styles
import './theme/global.css';
import './theme/motion.css'; // all motion in one sheet, off under reduced motion
import './theme/lumen.css'; // the look (16.13), after the structure
import './i18n'; // i18next initialised before the first render

import { MantineProvider } from '@mantine/core';
import { Notifications } from '@mantine/notifications';
import { QueryClientProvider } from '@tanstack/react-query';
import { lazy, Suspense } from 'react';
import { createRoot } from 'react-dom/client';
import { RouterProvider } from 'react-router/dom';
import { queryClient } from './app/queryClient';
import { router } from './app/router';
import { registerUnauthorizedHandler } from './app/unauthorized';
import { cssVariablesResolver } from './theme/cssVariables';
import { theme } from './theme/theme';

// Mounted only in development (16.8.1); the production bundle never loads it.
const QueryDevtools = import.meta.env.DEV
  ? lazy(() =>
      import('@tanstack/react-query-devtools').then((m) => ({ default: m.ReactQueryDevtools })),
    )
  : null;

registerUnauthorizedHandler(() => {
  queryClient.clear();
  const next = encodeURIComponent(window.location.pathname + window.location.search);
  void router.navigate(`/login?next=${next}`, { replace: true });
});

createRoot(document.getElementById('root') as HTMLElement).render(
  // one look and one colour scheme: the app is light whatever the operating system says (16.13)
  <MantineProvider
    theme={theme}
    cssVariablesResolver={cssVariablesResolver}
    forceColorScheme="light"
  >
    <Notifications position="top-right" limit={3} />
    <QueryClientProvider client={queryClient}>
      <RouterProvider router={router} />
      {QueryDevtools !== null && (
        <Suspense fallback={null}>
          <QueryDevtools />
        </Suspense>
      )}
    </QueryClientProvider>
  </MantineProvider>,
);
