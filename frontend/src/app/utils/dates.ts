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

const MONTHS = [
  'January',
  'February',
  'March',
  'April',
  'May',
  'June',
  'July',
  'August',
  'September',
  'October',
  'November',
  'December',
];

/**
 * A calendar day (`YYYY-MM-DD`) in full, "15 December 1995" (step 18.9: the add flow's release date). The day is the
 * one written, not moved by a time zone; anything that is no such day is returned as it is.
 */
export function fullDate(day: string): string {
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(day);
  const month = m ? MONTHS[Number(m[2]) - 1] : undefined;
  return m && month && Number(m[3]) >= 1 ? `${Number(m[3])} ${month} ${m[1]}` : day;
}
