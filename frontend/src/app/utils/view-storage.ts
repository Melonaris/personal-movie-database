import { LibraryView } from './library-query';

/**
 * Where the browser remembers a page's list / card choice (plan.md → Feature 9 and 13; the URL's `view` wins). Each
 * page keeps its own storage key; the storage may be unreadable or unwritable (private mode, blocked, full).
 */

/** The stored list / card choice; null when there is none or the storage cannot be read. */
export function readView(key: string): LibraryView | null {
  try {
    const v = localStorage.getItem(key);
    return v === 'cards' || v === 'list' ? v : null;
  } catch {
    return null;
  }
}

/** Remembers the list / card choice; a storage that cannot be written is ignored (the URL still carries the view). */
export function writeView(key: string, view: LibraryView): void {
  try {
    localStorage.setItem(key, view);
  } catch {
    // nothing remembered
  }
}
