import { useEffect, useRef } from 'react';
import { useLocation } from 'react-router';

const HEADING_WAIT_MS = 3000;

/**
 * Sets `document.title` for the page (table 16.7). Pages whose title depends on server data pass `null` until the data
 * is there, so the previous title stays instead of a placeholder.
 */
export function useDocumentTitle(title: string | null): void {
  useEffect(() => {
    if (title !== null) document.title = title;
  }, [title]);
}

function focusTarget(): boolean {
  const heading = document.querySelector<HTMLElement>('[data-route-heading]');
  if (heading === null) return false;
  heading.focus({ preventScroll: false });
  return true;
}

/**
 * After a pathname change (not a search change) moves focus to the element marked `data-route-heading` (the h1 of the
 * page, or the child page's h2 under PostingLayout), waiting for lazy pages and data; falls back to `#main` (16.10.4).
 * The first render keeps the browser's focus.
 */
export function RouteFocus() {
  const { pathname } = useLocation();
  const first = useRef(true);

  // biome-ignore lint/correctness/useExhaustiveDependencies: the pathname change alone triggers the focus move
  useEffect(() => {
    if (first.current) {
      first.current = false;
      return undefined;
    }
    // Defer one frame so the new route has rendered before we look for its heading.
    let observer: MutationObserver | null = null;
    let timer: number | undefined;
    const frame = requestAnimationFrame(() => {
      if (focusTarget()) return;
      observer = new MutationObserver(() => {
        if (focusTarget()) stop();
      });
      observer.observe(document.body, { childList: true, subtree: true });
      timer = window.setTimeout(() => {
        stop();
        document.getElementById('main')?.focus();
      }, HEADING_WAIT_MS);
    });
    function stop() {
      observer?.disconnect();
      observer = null;
      if (timer !== undefined) window.clearTimeout(timer);
    }
    return () => {
      cancelAnimationFrame(frame);
      stop();
    };
  }, [pathname]);

  return null;
}
