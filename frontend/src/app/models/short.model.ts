/** One short of an entry (step 30, `GET /api/entries/{id}/shorts`): `video` is the stored key, `title` YouTube's. */
export interface EntryShort {
  id: string;
  /** The bare YouTube key (`utils/short-link`). */
  video: string;
  title?: string;
}

/** `POST /api/entries/{id}/shorts`: 1 to 20 links, appended in order, all or none. */
export interface AddShortsRequest {
  links: string[];
}

/** `PUT /api/entries/{id}/shorts/order`: every short of the entry, each once. */
export interface OrderShortsRequest {
  ids: string[];
}

/** `GET /api/shorts/title?link=`: what a link stands for before it is on an entry; no `title` when none was read. */
export interface ShortLookup {
  video: string;
  title?: string;
}

/** What the add dialog knows about a short's title: asked for, found, or not to be had. */
export type ShortTitle = { state: 'loading' } | { state: 'found'; title: string } | { state: 'missing' };

/** A short to play on its own: its key and, when known, its title. */
export interface ShortPreviewRequest {
  video: string;
  title?: string;
}
