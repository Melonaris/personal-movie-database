/**
 * The mark that this tab has just logged in (step 23.8): a login loads the app again (`AuthService`), and the new page
 * asks for the login rounds of the ranking (ranking-spec 14.1) only when the mark is there. It lives in the tab's
 * session storage, so a reload, another tab or a later visit asks nothing; it names nothing about the session. The
 * storage may be unreadable or unwritable (private mode, blocked): then there are no login rounds.
 */

export const LOGIN_MARK_KEY = 'pmdb.just-logged-in';

/** Marks the login, just before the app is loaded again. */
export function markLogin(): void {
  try {
    sessionStorage.setItem(LOGIN_MARK_KEY, '1');
  } catch {
    // no login rounds
  }
}

/** Whether this page load follows a login in this tab; the mark is used up. */
export function takeLoginMark(): boolean {
  try {
    const marked = sessionStorage.getItem(LOGIN_MARK_KEY) === '1';
    sessionStorage.removeItem(LOGIN_MARK_KEY);
    return marked;
  } catch {
    return false;
  }
}
