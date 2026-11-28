import { createBrowserRouter, Navigate } from 'react-router';
import { AppLayout } from './AppLayout';
import { Component as NotFoundPage } from './NotFoundPage';
import { PostingLayout } from './PostingLayout';
import { RouteError } from './RouteError';

/** Nothing to show while the first lazy route module loads (no server rendering, so nothing to hydrate). */
function HydrateFallback() {
  return null;
}

export const router = createBrowserRouter([
  {
    path: '/login',
    lazy: () => import('@/pages/login/LoginPage'),
    errorElement: <RouteError />,
    HydrateFallback,
  },
  {
    path: '/',
    Component: AppLayout,
    errorElement: <RouteError />,
    HydrateFallback,
    children: [
      { index: true, element: <Navigate to="/postings" replace /> },
      { path: 'postings', lazy: () => import('@/pages/postings/PostingsPage') },
      {
        path: 'postings/:postingId',
        Component: PostingLayout,
        children: [
          { index: true, element: <Navigate to="ranking" replace /> },
          { path: 'upload', lazy: () => import('@/pages/upload/UploadPage') },
          { path: 'ranking', lazy: () => import('@/pages/ranking/RankingPage') },
          { path: 'settings', lazy: () => import('@/pages/settings/SettingsPage') },
        ],
      },
      {
        path: 'applications/:applicationId',
        lazy: () => import('@/pages/explanation/ExplanationPage'),
      },
      { path: '*', Component: NotFoundPage }, // in the main chunk already (RouteError, PostingLayout)
    ],
  },
]);
