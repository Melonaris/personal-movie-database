import { localDate } from './dates';

/**
 * The day of the last visit (step 23.8): the first time the app is loaded on a day (local time) it asks for the
 * ranking's rounds (ranking-spec 14.1). Kept in this browser; it names nothing but a date. The storage may be unreadable
 * or unwritable (private mode, blocked): then no visit counts as the first, so the rounds never open on every load.
 */
export const LAST_VISIT_KEY = 'pmdb.last-visit';

/** Whether this is the day's first visit; it is noted, so the next call says no. */
export function takeFirstVisitToday(today = localDate()): boolean {
  try {
    if (localStorage.getItem(LAST_VISIT_KEY) === today) return false;
    localStorage.setItem(LAST_VISIT_KEY, today);
    return true;
  } catch {
    return false;
  }
}
