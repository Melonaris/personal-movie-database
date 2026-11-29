/**
 * The shorts rule (step 30, plan.md → Feature 22 "Links"): a YouTube video link in any form the trailer accepts, or a
 * bare YouTube key, becomes the bare 11-character key; anything else (Dailymotion and, since step 30.10, Instagram
 * included) is rejected. Follows the backend's `ShortLinks`; the shared cases in `short-link.spec.ts` and the
 * backend's `ShortLinksTest` keep them in step. Every URL the app builds for a short (the player's frame)
 * is made here from a key this rule accepted.
 */

import { YOUTUBE_EMBED_ORIGIN } from './embed-origins';
import { trailerKey, trailerSite } from './trailer-link';

/** At most this many shorts per entry (D8), so also per add. */
export const MAX_SHORTS = 20;

/** The add field's messages (plan.md → Feature 22 "The list"); the first two are the client's own checks. */
export const SHORT_MESSAGES = {
  empty: 'Paste a link first',
  invalid: 'Not a YouTube Short link',
  duplicate: 'That short is already added',
  tooMany: '20 shorts at most. Remove one to add another.',
} as const;

/** The stored key of `raw` (trimmed like a trailer link), or null when it is no accepted link or key. */
export function shortKey(raw: string | null | undefined): string | null {
  const key = trailerKey(raw);
  return isShortKey(key) ? key : null;
}

/** Whether `key` is exactly a stored short key (the bare YouTube key; no trimming). */
export function isShortKey(key: unknown): key is string {
  return trailerSite(key) === 'YOUTUBE';
}

/** The links in a pasted text: separated by spaces or line breaks (several add at once). */
export function splitLinks(text: string): string[] {
  return text.split(/[\x00-\x20]+/).filter((part) => part !== '');
}

/**
 * The add field's own check (the server checks again): the pasted links, or the first problem. `existing` are the
 * entry's stored keys. Empty text, a link that is no accepted one, one the entry has or that is pasted twice, and
 * more than {@link MAX_SHORTS} on the entry each have their message.
 */
export function newShortLinks(text: string, existing: readonly string[]): { links: string[] } | { error: string } {
  const links = splitLinks(text);
  if (links.length === 0) {
    return { error: SHORT_MESSAGES.empty };
  }
  const taken = new Set(existing);
  for (const link of links) {
    const key = shortKey(link);
    if (key === null) {
      return { error: SHORT_MESSAGES.invalid };
    }
    if (taken.has(key)) {
      return { error: SHORT_MESSAGES.duplicate };
    }
    taken.add(key);
  }
  if (existing.length + links.length > MAX_SHORTS) {
    return { error: SHORT_MESSAGES.tooMany };
  }
  return { links };
}

/**
 * The optional shorts field of a new entry (the add dialog): empty is fine (no links), else the same check as the add
 * field of an entry without shorts.
 */
export function optionalShortLinks(text: string): { links: string[] } | { error: string } {
  return splitLinks(text).length === 0 ? { links: [] } : newShortLinks(text, []);
}

/**
 * The player's frame URL, always under the no-cookie origin (`EMBED_ORIGINS`) and built only from an accepted key (the
 * frame is one of the two places that bypass Angular's resource-URL sanitizing): YouTube's player controlled through
 * `postMessage` (`enablejsapi=1`, the app's `origin`), as plain as YouTube's documented parameters make it (step
 * 30.11): no controls (`controls=0`: no volume, captions, time bar or fullscreen button; the dialog has its own
 * buttons and bar), no fullscreen button (`fs=0`), no annotations (`iv_load_policy=3`), related videos from the same
 * channel only (`rel=0`), inline on phones (`playsinline=1`). Captions are left to the viewer's settings. Throws for a
 * non-key.
 */
export function shortEmbedUrl(key: string, appOrigin: string): string {
  return (
    `${YOUTUBE_EMBED_ORIGIN}/embed/${checked(key)}?autoplay=1&controls=0&enablejsapi=1&fs=0&iv_load_policy=3` +
    `&playsinline=1&rel=0&origin=${encodeURIComponent(appOrigin)}`
  );
}

/** The text a row shows: YouTube's title, else "YouTube short". */
export function shortLabel(short: { video: string; title?: string }): string {
  return short.title || 'YouTube short';
}

function checked(key: string): string {
  if (!isShortKey(key)) {
    throw new Error('not a short key');
  }
  return key;
}
