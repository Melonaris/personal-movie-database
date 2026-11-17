import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { Entry, EntryWrite, Label, ListQuery, Page } from './entry.model';

/** Entries, trash, tags and genres. */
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
    if (query.hiddenOnly) params = params.set('hidden', 'true');
    return this.http.get<Page<Entry>>('/api/entries', { params });
  }

  get(id: string): Observable<Entry> {
    return this.http.get<Entry>(`/api/entries/${encodeURIComponent(id)}`);
  }

  create(body: EntryWrite): Observable<Entry> {
    return this.http.post<Entry>('/api/entries', body);
  }

  update(id: string, body: EntryWrite): Observable<Entry> {
    return this.http.patch<Entry>(`/api/entries/${encodeURIComponent(id)}`, body);
  }

  /** Moves the entry to the trash. */
  delete(id: string): Observable<void> {
    return this.http.delete<void>(`/api/entries/${encodeURIComponent(id)}`);
  }

  trash(page = 0, size = 50): Observable<Page<Entry>> {
    return this.http.get<Page<Entry>>('/api/trash', { params: { page, size } });
  }

  restore(id: string): Observable<Entry> {
    return this.http.post<Entry>(`/api/trash/${encodeURIComponent(id)}/restore`, null);
  }

  deletePermanently(id: string): Observable<void> {
    return this.http.delete<void>(`/api/trash/${encodeURIComponent(id)}`);
  }

  emptyTrash(): Observable<void> {
    return this.http.delete<void>('/api/trash');
  }

  /** Tag or genre suggestions for autocomplete. */
  labels(kind: 'tag' | 'genre', q: string): Observable<Label[]> {
    const url = kind === 'tag' ? '/api/tags' : '/api/genres';
    return this.http.get<Label[]>(url, { params: { q, limit: 20 } });
  }

  /** Full mode only: hides or shows a tag or genre label. */
  setLabelHidden(kind: 'tag' | 'genre', id: string, hidden: boolean): Observable<Label> {
    const url = kind === 'tag' ? '/api/tags' : '/api/genres';
    return this.http.patch<Label>(`${url}/${encodeURIComponent(id)}`, { hidden });
  }
}
