/**
 * The trailer rule (step 16, plan.md → Feature 7 "The field"; Dailymotion since step 29, Feature 21): a YouTube link
 * in one of the usual forms, or a bare YouTube video key, becomes the stored key (the bare 11-character YouTube
 * key); a Dailymotion link in one of its forms, or the stored form itself, becomes `dailymotion:<id>`; anything else
 * is rejected. "Key" means the stored value of either site. Follows the backend's `TrailerLinks` step by step (plain
 * patterns, no URL parser, so both sides read a link the same way); the shared cases in `trailer-link.spec.ts` and
 * the backend's `TrailerLinksTest` keep them in step.
 */

export const TRAILER_MAX_LENGTH = 2000;

/** The form's message for text that is no accepted link. */
export const TRAILER_LINK_ERROR = 'Not a YouTube or Dailymotion video link';

/**
 * The only origins the app frames, in the order of the backend's CSP `frame-src`: YouTube's no-cookie embed and
 * Dailymotion's player.
 */
export const TRAILER_EMBED_ORIGINS = [
  'https://www.youtube-nocookie.com',
  'https://geo.dailymotion.com',
] as const;

export type TrailerSite = 'YOUTUBE' | 'DAILYMOTION';

const KEY = '[A-Za-z0-9_-]{11}';
const BARE_KEY = new RegExp(`^${KEY}$`);
/** A Dailymotion video id: public ones start with x, private ones with k; 4 to 20 characters. */
const DM_ID = '[xk][A-Za-z0-9]{3,19}';
const DM_PREFIX = 'dailymotion:';
/** The stored Dailymotion form (prefix lowercase, exactly). */
const STORED_DAILYMOTION = new RegExp(`^${DM_PREFIX}(${DM_ID})$`);
/** `/video/<id>` with an optional old-style slug (`_<anything without />`), or `/embed/video/<id>`. */
const DM_VIDEO_PATH = new RegExp(`^/(?:video/(${DM_ID})(?:_[^/]*)?|embed/video/(${DM_ID}))/?$`);
const DM_SHORT_PATH = new RegExp(`^/(${DM_ID})/?$`);
const DM_PLAYER_PATH = /^\/player(?:\/[A-Za-z0-9]+)?\.html$/;
const DM_ID_ONLY = new RegExp(`^${DM_ID}$`);
/** Optional http(s) scheme, the authority (exactly a host), path, query, fragment. */
const LINK = /^(?:[hH][tT][tT][pP][sS]?:\/\/)?([^/?#]*)([^?#]*)(?:\?([^#]*))?(?:#.*)?$/;
const WATCH_PATH = /^\/watch\/?$/;
const VIDEO_PATH = new RegExp(`^/(?:embed|shorts|live)/(${KEY})/?$`);
const EMBED_PATH = new RegExp(`^/embed/(${KEY})/?$`);
const SHORT_PATH = new RegExp(`^/(${KEY})/?$`);
const YOUTUBE = new Set(['youtube.com', 'www.youtube.com', 'm.youtube.com', 'music.youtube.com']);
const NOCOOKIE = new Set(['youtube-nocookie.com', 'www.youtube-nocookie.com']);
const DAILYMOTION = new Set(['dailymotion.com', 'www.dailymotion.com', 'm.dailymotion.com']);

/**
 * `raw` without leading and trailing characters up to U+0020, exactly like Java's `String.trim` in the backend's
 * `TrailerLinks` (`String.prototype.trim` would also remove other whitespace, such as a non-breaking space).
 */
export function trimLink(raw: string): string {
  return raw.replace(/^[\x00-\x20]+|[\x00-\x20]+$/g, '');
}

/** The stored key of `raw` (see {@link trimLink}), or null when it is no accepted link or key. */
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
  // before LINK, which would read "dailymotion:x..." as a host
  if (STORED_DAILYMOTION.test(s)) {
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
  if (DAILYMOTION.has(host)) {
    const m = DM_VIDEO_PATH.exec(path);
    return m ? DM_PREFIX + (m[1] ?? m[2]) : null;
  }
  if (host === 'dai.ly') {
    const id = group(DM_SHORT_PATH, path);
    return id === null ? null : DM_PREFIX + id;
  }
  if (host === 'geo.dailymotion.com') {
    if (!DM_PLAYER_PATH.test(path)) {
      return null;
    }
    const id = videoParam(link[3]);
    return id === null ? null : DM_PREFIX + id;
  }
  if (!YOUTUBE.has(host)) {
    return null;
  }
  if (WATCH_PATH.test(path)) {
    return watchKey(link[3]);
  }
  return group(VIDEO_PATH, path);
}

/** Whether `s` is exactly a stored trailer key of either site (no trimming). */
export function isTrailerKey(s: unknown): s is string {
  return typeof s === 'string' && (BARE_KEY.test(s) || STORED_DAILYMOTION.test(s));
}

/** The site of a stored key, or null when `key` is no stored form. */
export function trailerSite(key: unknown): TrailerSite | null {
  if (typeof key !== 'string') {
    return null;
  }
  if (BARE_KEY.test(key)) {
    return 'YOUTUBE';
  }
  return STORED_DAILYMOTION.test(key) ? 'DAILYMOTION' : null;
}

/** The link the form shows for a stored key; it reads back to the same key. */
export function watchUrl(key: string): string {
  const dailymotion = STORED_DAILYMOTION.exec(key);
  if (dailymotion) {
    return `https://www.dailymotion.com/video/${dailymotion[1]}`;
  }
  return `https://www.youtube.com/watch?v=${key}`;
}

/**
 * The overlay's player URL for a stored key; throws for anything that isn't one, so nothing but a key ever reaches
 * the iframe (the one place that bypasses Angular's resource-URL sanitizing, `components/trailer-dialog`). Always
 * under one of {@link TRAILER_EMBED_ORIGINS}.
 */
export function embedUrl(key: string): string {
  const dailymotion = typeof key === 'string' ? STORED_DAILYMOTION.exec(key) : null;
  if (dailymotion) {
    return `${TRAILER_EMBED_ORIGINS[1]}/player.html?video=${dailymotion[1]}`;
  }
  if (!isTrailerKey(key)) {
    throw new Error('not a YouTube or Dailymotion trailer key');
  }
  return `${TRAILER_EMBED_ORIGINS[0]}/embed/${key}?autoplay=1&rel=0`;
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

/** The first `video` parameter of a Dailymotion player link's query, if it is an id. */
function videoParam(query: string | undefined): string | null {
  if (query === undefined) {
    return null;
  }
  for (const param of query.split('&')) {
    if (param.startsWith('video=')) {
      const v = param.substring(6);
      return DM_ID_ONLY.test(v) ? v : null;
    }
  }
  return null;
}

function group(pattern: RegExp, path: string): string | null {
  const m = pattern.exec(path);
  return m ? m[1] : null;
}
