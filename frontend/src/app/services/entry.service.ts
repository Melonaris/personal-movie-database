import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { Entry, EntryRequest, ListQuery, Page } from '../models/entry.model';
import { EntryType } from '../models/field.model';
import { SimilarEntry } from '../models/tmdb.model';

/** Entries: list, get, create, update, move to the trash, and the duplicate check. */
@Injectable({ providedIn: 'root' })
export class EntryService {
  private readonly http = inject(HttpClient);

  list(query: ListQuery = {}): Observable<Page<Entry>> {
    let params = new HttpParams();
    if (query.filter && query.filter !== 'ALL') params = params.set('filter', query.filter);
    if (query.type) params = params.set('type', query.type);
    if (query.sort) params = params.set('sort', query.sort);
    if (query.page !== undefined) params = params.set('page', query.page);
    if (query.size !== undefined) params = params.set('size', query.size);
    for (const [name, value] of Object.entries(query.options ?? {})) params = params.set(name, value);
    return this.http.get<Page<Entry>>('/api/entries', { params });
  }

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

  /** Changes only the properties present in `body`. */
  update(id: string, body: EntryRequest): Observable<Entry> {
    return this.http.patch<Entry>(`/api/entries/${encodeURIComponent(id)}`, body);
  }

  /** Moves the entry to the trash. */
  delete(id: string): Observable<void> {
    return this.http.delete<void>(`/api/entries/${encodeURIComponent(id)}`);
  }
}
