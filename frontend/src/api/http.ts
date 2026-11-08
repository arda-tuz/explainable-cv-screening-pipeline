import type { FieldError, ProblemDetail } from '@/api/generated/client/model';
import { readToken } from '@/app/authToken';
import { handleUnauthorized } from '@/app/unauthorized';

// RFC 9457 body: generated schemas `ProblemDetail` and `FieldError` of section 15 (15.3.1, 15.9); all eight members
// (type, title, status, detail, instance, errorCode, fieldErrors, requestId) are always present (rule 3 of 16.3: no
// hand-written DTO interfaces). `problem` is null only when the body is not application/problem+json.
export type { FieldError, ProblemDetail };

export class ApiError extends Error {
  constructor(
    readonly status: number,
    readonly problem: ProblemDetail | null,
    message: string,
  ) {
    super(message);
    this.name = 'ApiError';
  }
  get errorCode(): string | null {
    return this.problem?.errorCode ?? null;
  }
  get fieldErrors(): FieldError[] {
    return this.problem?.fieldErrors ?? [];
  }
  /** Value of the X-Request-Id response header as echoed in the body (17.3.5); null without a problem body. */
  get requestId(): string | null {
    return this.problem?.requestId ?? null;
  }
}
export type ErrorType<_E> = ApiError; // Orval error type hook
export type BodyType<B> = B;

export const httpFetch = async <T>(url: string, init: RequestInit = {}): Promise<T> => {
  const headers = new Headers(init.headers);
  headers.set('Accept', 'application/json, application/problem+json, text/markdown');
  const token = readToken();
  if (token !== null) headers.set('Authorization', `Bearer ${token}`);
  // FormData: never set Content-Type, the browser adds the multipart boundary.
  if (init.body instanceof FormData) headers.delete('Content-Type');

  let res: Response;
  try {
    res = await fetch(url, { ...init, headers });
  } catch (e) {
    if (e instanceof DOMException && e.name === 'AbortError') throw e; // query cancelled
    throw new ApiError(
      0,
      null,
      'Cannot reach the ECSP server. Check that it is running, then try again.',
    );
  }
  if (res.status === 204 || res.status === 205) return undefined as T;
  const type = res.headers.get('content-type') ?? '';
  const body: unknown = type.includes('json')
    ? await res.json().catch(() => null)
    : await res.text();
  if (!res.ok) {
    const problem = type.includes('application/problem+json') ? (body as ProblemDetail) : null;
    if (res.status === 401) handleUnauthorized();
    throw new ApiError(
      res.status,
      problem,
      problem?.detail ?? `Request failed (HTTP ${res.status}).`,
    );
  }
  return body as T;
};
