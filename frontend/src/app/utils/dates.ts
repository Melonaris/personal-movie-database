/**
 * Calendar days in the user's zone (the browser's local time), as `YYYY-MM-DD`. The backend runs in UTC in Docker, so
 * every date the user sees or sends as "today" is made here (review R37).
 */

/** The local calendar day of `d` (default: now), as a date input and the API want it. */
export function localDate(d: Date = new Date()): string {
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

/** The local calendar day of an ISO instant (`2026-01-01T23:30:00Z`), or '' without one. */
export function localDay(iso: string | undefined): string {
  return iso ? localDate(new Date(iso)) : '';
}
