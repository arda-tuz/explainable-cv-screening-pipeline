import { clearToken } from './authToken';

let handler: (() => void) | null = null;

export function registerUnauthorizedHandler(h: () => void): void {
  handler = h;
}

export function handleUnauthorized(): void {
  clearToken();
  if (window.location.pathname !== '/login') handler?.();
}
