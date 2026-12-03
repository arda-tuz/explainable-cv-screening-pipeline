import { type RefObject, useEffect, useLayoutEffect, useRef, useState } from 'react';

const MOVE_MS = 380;
const EASE = 'cubic-bezier(0.2, 0.7, 0.2, 1)';

function motionAllowed(): boolean {
  return (
    typeof window.matchMedia === 'function' &&
    !window.matchMedia('(prefers-reduced-motion: reduce)').matches
  );
}

/** True from the first paint on: lets CSS tell a value that changed from one that was there at first (16.13.5). */
export function useLive(): boolean {
  const [live, setLive] = useState(false);
  useEffect(() => {
    const frame = requestAnimationFrame(() => setLive(true));
    return () => cancelAnimationFrame(frame);
  }, []);
  return live;
}

/**
 * Rows that changed place move there instead of jumping (16.13.5): the top of every child marked `data-move-key` is
 * remembered, and after a render that moved one it is played from its old place to the new one. The order itself is
 * the server's (R-FE-2); nothing is sorted or measured for any other purpose.
 */
export function useMoveToNewPlace(container: RefObject<HTMLElement | null>, order: string): void {
  const tops = useRef(new Map<string, number>());
  // biome-ignore lint/correctness/useExhaustiveDependencies: runs when the order of the rows changes
  useLayoutEffect(() => {
    const root = container.current;
    if (root === null) return;
    const rows = root.querySelectorAll<HTMLElement>('[data-move-key]');
    const next = new Map<string, number>();
    for (const row of rows) {
      const key = row.dataset.moveKey ?? '';
      const top = row.getBoundingClientRect().top;
      next.set(key, top);
      const before = tops.current.get(key);
      if (before !== undefined && Math.abs(before - top) > 1 && motionAllowed()) {
        row.animate(
          [{ transform: `translateY(${before - top}px)` }, { transform: 'translateY(0)' }],
          { duration: MOVE_MS, easing: EASE },
        );
      }
    }
    tops.current = next;
  }, [order]);
}

type ViewTransitionDocument = Document & {
  startViewTransition?: (update: () => void) => unknown;
};

/** Runs a state change inside a view transition where the browser has one and motion is allowed. */
export function withViewTransition(update: () => void): void {
  const doc = document as ViewTransitionDocument;
  if (typeof doc.startViewTransition === 'function' && motionAllowed()) {
    doc.startViewTransition(update);
  } else {
    update();
  }
}
