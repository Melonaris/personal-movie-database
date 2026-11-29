/**
 * The only origins the app frames, the frontend's copy of the backend's CSP `frame-src`
 * (`SecurityConfig.EMBED_FRAME_ORIGINS`, same order): YouTube's no-cookie player (the trailer overlay, step 16, and
 * the shorts player, step 30) and Instagram's embed (the shorts player, plan.md → Feature 22). Dailymotion is never
 * framed: its trailers open Dailymotion's own page in a new tab (step 29.7). Specs check every embed URL against it.
 */
export const EMBED_ORIGINS = ['https://www.youtube-nocookie.com', 'https://www.instagram.com'] as const;

export const YOUTUBE_EMBED_ORIGIN = EMBED_ORIGINS[0];

export const INSTAGRAM_EMBED_ORIGIN = EMBED_ORIGINS[1];
