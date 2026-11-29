/**
 * The shorts rule (step 30, plan.md → Feature 22 "Links"): a YouTube video link in any form the trailer accepts, or a
 * bare YouTube key, becomes the bare 11-character key; an Instagram Reel or post link, or the stored form itself,
 * becomes `instagram:<code>`; anything else (Dailymotion included) is rejected. Follows the backend's `ShortLinks`
 * step by step (plain patterns, no URL parser); the shared cases in `short-link.spec.ts` and the backend's
 * `ShortLinksTest` keep them in step. Every URL the app builds for a short (the players and the source page) is made
 * here from a key this rule accepted.
 */

import { INSTAGRAM_EMBED_ORIGIN, YOUTUBE_EMBED_ORIGIN } from './embed-origins';
import { TRAILER_MAX_LENGTH, trailerKey, trailerSite, trimLink } from './trailer-link';

export const SHORT_MAX_LENGTH = TRAILER_MAX_LENGTH;

/** At most this many shorts per entry (D8), so also per add. */
export const MAX_SHORTS = 20;

/** The add field's messages (plan.md → Feature 22 "The list"); the first two are the client's own checks. */
export const SHORT_MESSAGES = {
  empty: 'Paste a link first',
  invalid: 'Not a YouTube Short or Instagram Reel link',
  duplicate: 'That short is already added',
  tooMany: '20 shorts at most. Remove one to add another.',
} as const;

export type ShortSite = 'YOUTUBE' | 'INSTAGRAM';

/** An Instagram post code: 5 to 64 characters of `A-Z a-z 0-9 _ -` (the V16 CHECK). */
const CODE = '[A-Za-z0-9_-]{5,64}';
const IG_PREFIX = 'instagram:';
const STORED_INSTAGRAM = new RegExp(`^${IG_PREFIX}(${CODE})$`);
/** Optional http(s) scheme, the authority (exactly a host), path, query, fragment (as the trailer's). */
const LINK = /^(?:[hH][tT][tT][pP][sS]?:\/\/)?([^/?#]*)([^?#]*)(?:\?([^#]*))?(?:#.*)?$/;
/** `/reel/<code>`, `/reels/<code>`, `/p/<code>` or `/tv/<code>`, optionally after one `/<user name>`. */
const IG_PATH = new RegExp(`^(?:/([A-Za-z0-9._]{1,30}))?/(?:reel|reels|p|tv)/(${CODE})/?$`);
const INSTAGRAM = new Set(['instagram.com', 'www.instagram.com']);

/** The stored key of `raw` (trimmed like a trailer link), or null when it is no accepted link or key. */
export function shortKey(raw: string | null | undefined): string | null {
  if (raw === null || raw === undefined) {
    return null;
  }
  const s = trimLink(raw);
  if (s === '' || s.length > SHORT_MAX_LENGTH || !/^[\x21-\x7e]+$/.test(s)) {
    return null;
  }
  if (STORED_INSTAGRAM.test(s)) {
    return s;
  }
  const link = LINK.exec(s);
  if (link && INSTAGRAM.has(link[1].toLowerCase())) {
    return instagram(link[2]);
  }
  const key = trailerKey(s);
  return trailerSite(key) === 'YOUTUBE' ? key : null;
}

/** The site of a stored short key, or null when `key` is no stored form. */
export function shortSite(key: unknown): ShortSite | null {
  if (typeof key !== 'string') {
    return null;
  }
  if (trailerSite(key) === 'YOUTUBE') {
    return 'YOUTUBE';
  }
  return STORED_INSTAGRAM.test(key) ? 'INSTAGRAM' : null;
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

/** The video at its source, for the source button (opened in a new tab). Throws for a non-key. */
export function sourceUrl(key: string): string {
  switch (shortSite(key)) {
    case 'YOUTUBE':
      return `https://www.youtube.com/shorts/${key}`;
    case 'INSTAGRAM':
      return `https://www.instagram.com/p/${code(key)}/`;
    default:
      throw new Error('not a short key');
  }
}

/**
 * The player's frame URL, always under an `EMBED_ORIGINS` origin and built only from an accepted key (the frame is one
 * of the two places that bypass Angular's resource-URL sanitizing). YouTube: the no-cookie player controlled through
 * `postMessage` (`enablejsapi=1`, the app's `origin`); Instagram: the post's plain embed page. Throws for a non-key.
 */
export function shortEmbedUrl(key: string, appOrigin: string): string {
  switch (shortSite(key)) {
    case 'YOUTUBE':
      return (
        `${YOUTUBE_EMBED_ORIGIN}/embed/${key}?autoplay=1&enablejsapi=1&playsinline=1&rel=0` +
        `&origin=${encodeURIComponent(appOrigin)}`
      );
    case 'INSTAGRAM':
      return `${INSTAGRAM_EMBED_ORIGIN}/p/${code(key)}/embed/`;
    default:
      throw new Error('not a short key');
  }
}

/** The frame origin a short's player runs on (where its messages come from). Throws for a non-key. */
export function shortEmbedOrigin(key: string): string {
  switch (shortSite(key)) {
    case 'YOUTUBE':
      return YOUTUBE_EMBED_ORIGIN;
    case 'INSTAGRAM':
      return INSTAGRAM_EMBED_ORIGIN;
    default:
      throw new Error('not a short key');
  }
}

/** The text a row shows: YouTube's title, else "YouTube short" / "Instagram reel". */
export function shortLabel(short: { video: string; title?: string }): string {
  if (short.title) {
    return short.title;
  }
  return shortSite(short.video) === 'INSTAGRAM' ? 'Instagram reel' : 'YouTube short';
}

function instagram(path: string): string | null {
  const m = IG_PATH.exec(path);
  if (!m) {
    return null;
  }
  // share links only resolve through Instagram; "audio" is a page of a sound, not a Reel
  if ((m[1] !== undefined && m[1].toLowerCase() === 'share') || m[2] === 'audio') {
    return null;
  }
  return IG_PREFIX + m[2];
}

function code(key: string): string {
  return key.substring(IG_PREFIX.length);
}
