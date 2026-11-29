/** One short of an entry (step 30, `GET /api/entries/{id}/shorts`): `video` is the stored key, `title` YouTube's. */
export interface EntryShort {
  id: string;
  /** The bare YouTube key or `instagram:<code>` (`utils/short-link`). */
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
