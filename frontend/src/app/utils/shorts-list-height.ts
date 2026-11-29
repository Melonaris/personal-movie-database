/**
 * The shorts list's height (step 30, plan.md → Feature 22 "The list"): the first open covers half the player, later
 * opens use the last height, remembered in the browser (one value for all entries; a storage that can't be read or
 * written is ignored, like `view-storage`), always clamped to the dialog as it is now.
 */

export const SHORTS_LIST_HEIGHT_KEY = 'pmdb.shortsListHeight';

/** The first open: about half the player. */
export const LIST_FIRST_HEIGHT = 300;
/** The smallest open height. */
export const LIST_MIN_HEIGHT = 240;
/** Dragged under this, the list closes (and keeps the height it had). */
export const LIST_CLOSE_BELOW = 190;
/** One key press on the handle. */
export const LIST_KEY_STEP = 40;

/** The remembered height, or null when there is none or the storage can't be read. */
export function readListHeight(): number | null {
  try {
    const raw = localStorage.getItem(SHORTS_LIST_HEIGHT_KEY);
    const value = raw === null ? NaN : Number(raw);
    return Number.isFinite(value) && value > 0 ? Math.round(value) : null;
  } catch {
    return null;
  }
}

/** Remembers the height; a storage that can't be written is ignored. */
export function writeListHeight(height: number): void {
  try {
    localStorage.setItem(SHORTS_LIST_HEIGHT_KEY, String(Math.round(height)));
  } catch {
    // nothing remembered
  }
}

/** `height` within the open list's limits: at least 240, at most `max` (just below the dialog's head). */
export function clampListHeight(height: number, max: number): number {
  return Math.round(Math.max(LIST_MIN_HEIGHT, Math.min(height, Math.max(LIST_MIN_HEIGHT, max))));
}
