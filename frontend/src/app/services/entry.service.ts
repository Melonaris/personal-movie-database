import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { Entry, EntryRequest } from '../models/entry.model';
import { EntryType } from '../models/field.model';
import { SimilarEntry } from '../models/tmdb.model';

/** Entries: get, create, update, move to the trash, and the duplicate check. */
@Injectable({ providedIn: 'root' })
export class EntryService {
  private readonly http = inject(HttpClient);

  /**
   * The duplicate check of the add flow: entries with a similar title and/or the same TMDB id (`tmdbId` needs a
   * `type`). Only entries the session may see.
   */
  similar(query: { title?: string; type?: EntryType; tmdbId?: number }): Observable<SimilarEntry[]> {
    let params = new HttpParams();
    if (query.title) params = params.set('title', query.title);
    if (query.type) params = params.set('type', query.type);
    if (query.tmdbId !== undefined) params = params.set('tmdbId', query.tmdbId);
    return this.http.get<SimilarEntry[]>('/api/entries/similar', { params });
  }

  get(id: string): Observable<Entry> {
    return this.http.get<Entry>(`/api/entries/${encodeURIComponent(id)}`);
  }

  create(body: EntryRequest): Observable<Entry> {
    return this.http.post<Entry>('/api/entries', body);
  }

  /**
   * Changes only the properties present in `body`. `query` are extra query parameters (what a refused change asks to
   * be sent again with, `utils/entry-conflict`).
   */
  update(id: string, body: EntryRequest, query: Record<string, string> = {}): Observable<Entry> {
    return this.http.patch<Entry>(`/api/entries/${encodeURIComponent(id)}`, body, { params: query });
  }

  /** Moves the entry to the trash. */
  delete(id: string): Observable<void> {
    return this.http.delete<void>(`/api/entries/${encodeURIComponent(id)}`);
  }
}
