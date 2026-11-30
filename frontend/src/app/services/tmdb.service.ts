import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { EntryType } from '../models/field.model';
import { SimilarMedia, TmdbDiff, TmdbSearchResult, TmdbValues } from '../models/tmdb.model';

/**
 * TMDB through the backend proxy (the key never reaches the browser). Nothing here saves anything; values are taken
 * over with a normal entry create or update. Without a configured key the backend answers 503 with
 * `{errors: {tmdb: message}}` (see `tmdbErrorOf`).
 */
@Injectable({ providedIn: 'root' })
export class TmdbService {
  private readonly http = inject(HttpClient);

  search(query: string, type: EntryType): Observable<TmdbSearchResult[]> {
    return this.http.get<TmdbSearchResult[]>('/api/tmdb/search', { params: { query, type } });
  }

  /** TMDB's values mapped to the entry's fields (the preview of the add flow). */
  preview(tmdbId: number, type: EntryType): Observable<TmdbValues> {
    return this.http.get<TmdbValues>('/api/tmdb/preview', { params: { tmdbId, type } });
  }

  /** The comparison screen of an entry with a TMDB id: only the differing fields. */
  diff(entryId: string): Observable<TmdbDiff> {
    return this.http.get<TmdbDiff>(`/api/entries/${encodeURIComponent(entryId)}/tmdb-diff`);
  }

  /** The titles TMDB recommends for an entry's TMDB title, with their library entries (the Similar tab, step 33). */
  similarMedia(entryId: string): Observable<SimilarMedia[]> {
    return this.http.get<SimilarMedia[]>(`/api/entries/${encodeURIComponent(entryId)}/similar-media`);
  }
}
