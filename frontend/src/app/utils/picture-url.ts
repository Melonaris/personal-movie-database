/**
 * The rule for an actor's picture URL, the same as the backend's `PictureUrls` (plan.md → Feature 5 "Pictures by URL"):
 * http or https (ignoring case), absolute with a host, no user info, no whitespace or control characters, at most 2000
 * characters; surrounding whitespace is trimmed. For instant feedback only: the backend checks again.
 */
export const PICTURE_URL_MESSAGE = 'Must be an http or https URL of at most 2000 characters.';

export const MAX_PICTURE_URL = 2000;

/** The URL trimmed, or null when it breaks the rule. */
export function checkedPictureUrl(raw: string | null | undefined): string | null {
  const url = (raw ?? '').trim();
  if (!url || url.length > MAX_PICTURE_URL || /[\s\p{Cc}\p{Z}]/u.test(url)) {
    return null;
  }
  const m = /^(https?):\/\/([^/?#]*)/i.exec(url);
  if (!m || !m[2] || m[2].includes('@')) {
    return null;
  }
  return url;
}

export function isPictureUrl(raw: string | null | undefined): boolean {
  return checkedPictureUrl(raw) !== null;
}

/** TMDB's profile photo of an actor (decision D3): the image CDN's w185 size, the picture it would become. */
export function tmdbProfileUrl(path: string | null | undefined): string | null {
  return path && /^\/\S+$/.test(path) ? `https://image.tmdb.org/t/p/w185${path}` : null;
}
