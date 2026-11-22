/**
 * The trailer rule (step 16, plan.md → Feature 7 "The field"): a YouTube link in one of the usual forms, or a bare
 * video key, becomes the key; anything else is rejected. Follows the backend's `TrailerLinks` step by step (plain
 * patterns, no URL parser, so both sides read a link the same way); the shared cases in `trailer-link.spec.ts` and
 * the backend's `TrailerLinksTest` keep them in step.
 */

export const TRAILER_MAX_LENGTH = 2000;

/** The form's message for text that is no accepted link. */
export const TRAILER_LINK_ERROR = 'Not a YouTube video link';

/** YouTube's no-cookie embed origin: the only origin the app frames (the backend's CSP `frame-src`). */
export const TRAILER_EMBED_ORIGIN = 'https://www.youtube-nocookie.com';

const KEY = '[A-Za-z0-9_-]{11}';
const BARE_KEY = new RegExp(`^${KEY}$`);
/** Optional http(s) scheme, the authority (exactly a host), path, query, fragment. */
const LINK = /^(?:[hH][tT][tT][pP][sS]?:\/\/)?([^/?#]*)([^?#]*)(?:\?([^#]*))?(?:#.*)?$/;
const WATCH_PATH = /^\/watch\/?$/;
const VIDEO_PATH = new RegExp(`^/(?:embed|shorts|live)/(${KEY})/?$`);
const EMBED_PATH = new RegExp(`^/embed/(${KEY})/?$`);
const SHORT_PATH = new RegExp(`^/(${KEY})/?$`);
const YOUTUBE = new Set(['youtube.com', 'www.youtube.com', 'm.youtube.com', 'music.youtube.com']);
const NOCOOKIE = new Set(['youtube-nocookie.com', 'www.youtube-nocookie.com']);

/**
 * `raw` without leading and trailing characters up to U+0020, exactly like Java's `String.trim` in the backend's
 * `TrailerLinks` (`String.prototype.trim` would also remove other whitespace, such as a non-breaking space).
 */
export function trimLink(raw: string): string {
  return raw.replace(/^[\x00-\x20]+|[\x00-\x20]+$/g, '');
}

/** The key of `raw` (see {@link trimLink}), or null when it is no accepted link or key. */
export function trailerKey(raw: string | null | undefined): string | null {
  if (raw === null || raw === undefined) {
    return null;
  }
  const s = trimLink(raw);
  if (s === '' || s.length > TRAILER_MAX_LENGTH || !/^[\x21-\x7e]+$/.test(s)) {
    return null;
  }
  if (BARE_KEY.test(s)) {
    return s;
  }
  const link = LINK.exec(s);
  if (!link) {
    return null;
  }
  const host = link[1].toLowerCase();
  const path = link[2];
  if (host === 'youtu.be') {
    return group(SHORT_PATH, path);
  }
  if (NOCOOKIE.has(host)) {
    return group(EMBED_PATH, path);
  }
  if (!YOUTUBE.has(host)) {
    return null;
  }
  if (WATCH_PATH.test(path)) {
    return watchKey(link[3]);
  }
  return group(VIDEO_PATH, path);
}

/** Whether `s` is exactly a YouTube video key (no trimming). */
export function isTrailerKey(s: unknown): s is string {
  return typeof s === 'string' && BARE_KEY.test(s);
}

/** The link the form shows for a stored key. */
export function watchUrl(key: string): string {
  return `https://www.youtube.com/watch?v=${key}`;
}

/**
 * The overlay's player URL for a key; throws for anything that isn't one, so nothing but a key ever reaches the
 * iframe (the one place that bypasses Angular's resource-URL sanitizing, `components/trailer-dialog`).
 */
export function embedUrl(key: string): string {
  if (!isTrailerKey(key)) {
    throw new Error('not a YouTube video key');
  }
  return `${TRAILER_EMBED_ORIGIN}/embed/${key}?autoplay=1&rel=0`;
}

/** The first `v` parameter of a watch link's query, if it is a key. */
function watchKey(query: string | undefined): string | null {
  if (query === undefined) {
    return null;
  }
  for (const param of query.split('&')) {
    if (param.startsWith('v=')) {
      const v = param.substring(2);
      return BARE_KEY.test(v) ? v : null;
    }
  }
  return null;
}

function group(pattern: RegExp, path: string): string | null {
  const m = pattern.exec(path);
  return m ? m[1] : null;
}
