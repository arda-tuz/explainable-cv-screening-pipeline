const ROUTE_ID = /^[1-9][0-9]{0,17}$/;

/**
 * Route parameter rule of 16.7: `postingId` and `applicationId` must be numeric ids >= 1, otherwise the page renders
 * the Not-found view without calling the API. Returns the id or null.
 */
export function parseRouteId(raw: string | undefined): number | null {
  return raw !== undefined && ROUTE_ID.test(raw) ? Number(raw) : null;
}
